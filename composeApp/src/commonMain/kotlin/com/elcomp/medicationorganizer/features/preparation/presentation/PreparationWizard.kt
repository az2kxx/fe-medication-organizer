package com.elcomp.medicationorganizer.features.preparation.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.core.demo.CompartmentProgress
import com.elcomp.medicationorganizer.core.demo.CompartmentStatus
import com.elcomp.medicationorganizer.core.demo.DemoRepository
import com.elcomp.medicationorganizer.core.demo.DoseOccurrence
import com.elcomp.medicationorganizer.core.demo.Preparation
import com.elcomp.medicationorganizer.core.demo.PreparationStatus
import com.elcomp.medicationorganizer.core.demo.UpdateCompartment
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.ui.AppActionButton
import com.elcomp.medicationorganizer.core.ui.AppErrorState
import com.elcomp.medicationorganizer.core.ui.AppSubmitButton
import com.elcomp.medicationorganizer.core.ui.LoadContent
import com.elcomp.medicationorganizer.features.organizers.data.dto.CompartmentDefinitionResponse
import com.elcomp.medicationorganizer.resources.*
import androidx.compose.ui.backhandler.BackHandler
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** One physical compartment of the session with the doses the plan puts into it for the period. */
internal data class WizardStep(
    val definition: CompartmentDefinitionResponse,
    val doses: List<DoseOccurrence>,
) {
    /** A compartment without planned doses must be confirmed as intentionally empty, never prepared. */
    val target: CompartmentStatus
        get() = if (doses.isEmpty()) CompartmentStatus.INTENTIONALLY_EMPTY else CompartmentStatus.PREPARED
}

internal data class WizardPlan(
    val steps: List<WizardStep>,
    /** Planned doses without a physical compartment. They are prepared separately and never block READY. */
    val outsideOrganizer: List<DoseOccurrence>,
)

/** Orders the session's compartments by their physical position and attaches the planned doses. */
internal fun wizardPlan(
    session: Preparation,
    compartments: List<CompartmentDefinitionResponse>,
    doses: List<DoseOccurrence>,
): WizardPlan {
    val inSession = session.compartments.map { it.compartmentDefinitionId }.toSet()
    val planned = doses.filter {
        it.userOrganizerId == session.userOrganizerId && it.scheduledDate in session.periodStart..session.periodEnd
    }.sortedWith(compareBy(DoseOccurrence::scheduledDate, DoseOccurrence::scheduledTime, DoseOccurrence::id))
    val byCompartment = planned.groupBy { it.compartmentDefinitionId }
    val steps = compartments.filter { it.id in inSession }.sortedBy { it.positionIndex }
        .map { WizardStep(it, byCompartment[it.id].orEmpty()) }
    return WizardPlan(steps, planned.filter { it.compartmentDefinitionId !in inSession })
}

/**
 * Guides the user through every compartment of an IN_PROGRESS session (FE-17). Each check is a PATCH on the
 * compartment definition ID; the server response replaces the local status. Completion is decided by the server:
 * a 409 re-reads the session and jumps to the first compartment still unchecked.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PreparationWizard(
    demo: DemoRepository,
    organizerId: Long,
    modelId: Long,
    busy: Boolean,
    mutate: suspend (suspend () -> Unit) -> Unit,
    onClose: () -> Unit,
) {
    var reads by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<StringResource?>(null) }
    var completed by remember { mutableStateOf<Preparation?>(null) }
    BackHandler(enabled = !busy) { onClose() }

    completed?.let { session ->
        CompletedSession(session, onClose)
        return
    }
    key(demo, organizerId, modelId, reads) {
        LoadContent(load = {
            val session = demo.currentPreparation(organizerId)
            val doses = demo.weeklyPlan(session.periodStart, organizerId)
            Triple(session, demo.organizerModel(modelId).compartments, doses)
        }) { (loaded, compartments, doses) ->
            if (loaded.status != PreparationStatus.IN_PROGRESS) {
                CompletedSession(loaded, onClose)
                return@LoadContent
            }
            val plan = remember(loaded, compartments, doses) { wizardPlan(loaded, compartments, doses) }
            var progress by remember(loaded) {
                mutableStateOf(loaded.compartments.associateBy(CompartmentProgress::compartmentDefinitionId))
            }
            val unchecked = plan.steps.indexOfFirst {
                (progress[it.definition.id]?.status ?: CompartmentStatus.UNCHECKED) == CompartmentStatus.UNCHECKED
            }
            val checked = plan.steps.count { progress[it.definition.id]?.status != CompartmentStatus.UNCHECKED }
            // Resume in physical order. Keep manual navigation stable as individual checks change.
            var step by rememberSaveable(loaded.id) {
                mutableIntStateOf(if (unchecked >= 0) unchecked else plan.steps.size)
            }
            val index = step.coerceIn(0, plan.steps.size)

            Text(
                stringResource(Res.string.preparation_period, loaded.periodStart, loaded.periodEnd),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                stringResource(Res.string.wizard_progress, checked, plan.steps.size),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("wizard-progress"),
                style = MaterialTheme.typography.titleMedium,
            )
            notice?.let {
                Text(
                    stringResource(it),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("wizard-notice"),
                )
            }

            suspend fun mark(target: WizardStep, status: CompartmentStatus) {
                notice = null
                try {
                    mutate {
                        val saved = demo.markCompartment(loaded.id, target.definition.id, UpdateCompartment(status))
                        progress = progress + (saved.compartmentDefinitionId to saved)
                    }
                    if (status != CompartmentStatus.UNCHECKED) step = index + 1
                } catch (failure: ApiException) {
                    notice = if (failure.error == ApiError.CONFLICT) Res.string.wizard_mark_conflict
                    else Res.string.wizard_save_failed
                    reads++
                }
            }

            if (index < plan.steps.size) {
                val current = plan.steps[index]
                CompartmentStep(
                    number = index + 1,
                    total = plan.steps.size,
                    step = current,
                    status = progress[current.definition.id]?.status ?: CompartmentStatus.UNCHECKED,
                    busy = busy,
                    onMark = { mark(current, it) },
                )
            } else {
                Summary(plan, progress)
                val missing = plan.steps.count { progress[it.definition.id]?.status == CompartmentStatus.UNCHECKED }
                if (missing > 0) {
                    Text(
                        stringResource(Res.string.wizard_missing, missing),
                        modifier = Modifier.testTag("wizard-missing"),
                    )
                }
                AppSubmitButton(
                    text = stringResource(Res.string.wizard_complete),
                    enabled = missing == 0 && !busy,
                    isSaving = busy,
                    onSubmit = {
                        notice = null
                        try {
                            mutate { completed = demo.completePreparation(loaded.id) }
                        } catch (failure: ApiException) {
                            // The server is authoritative: show what it still considers unchecked.
                            notice = if (failure.error == ApiError.CONFLICT) Res.string.wizard_complete_conflict
                            else Res.string.wizard_save_failed
                            reads++
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("wizard-complete"),
                )
            }
            StepNavigation(
                index = index,
                total = plan.steps.size,
                busy = busy,
                onPrevious = { step = index - 1 },
                onNext = { step = index + 1 },
                onSummary = { step = plan.steps.size },
                onFirstUnchecked = if (unchecked >= 0) ({ step = unchecked }) else null,
            )
            OutlinedButton(
                onClick = onClose,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("wizard-close"),
            ) { Text(stringResource(Res.string.wizard_pause)) }
        }
    }
}

@Composable
private fun CompartmentStep(
    number: Int,
    total: Int,
    step: WizardStep,
    status: CompartmentStatus,
    busy: Boolean,
    onMark: suspend (CompartmentStatus) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("wizard-step-${step.definition.id}"),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.wizard_step, number, total), style = MaterialTheme.typography.bodyMedium)
            Text(
                compartmentName(step.definition),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                stringResource(Res.string.wizard_status, stringResource(statusLabel(status))),
                modifier = Modifier.testTag("wizard-status"),
            )
            if (step.doses.isEmpty()) {
                Text(stringResource(Res.string.wizard_empty_compartment), style = MaterialTheme.typography.bodyLarge)
            } else {
                Text(stringResource(Res.string.wizard_put_in), style = MaterialTheme.typography.titleMedium)
                step.doses.forEach { DoseLine(it) }
            }
        }
    }
    if (status == CompartmentStatus.UNCHECKED) {
        AppSubmitButton(
            text = stringResource(
                if (step.target == CompartmentStatus.PREPARED) Res.string.wizard_mark_prepared
                else Res.string.wizard_mark_empty,
            ),
            enabled = !busy,
            isSaving = busy,
            onSubmit = { onMark(step.target) },
            modifier = Modifier.fillMaxWidth().testTag("wizard-mark"),
        )
    } else {
        AppSubmitButton(
            text = stringResource(Res.string.wizard_uncheck),
            enabled = !busy,
            isSaving = busy,
            onSubmit = { onMark(CompartmentStatus.UNCHECKED) },
            modifier = Modifier.fillMaxWidth().testTag("wizard-uncheck"),
        )
    }
}

@Composable
private fun StepNavigation(
    index: Int,
    total: Int,
    busy: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSummary: () -> Unit,
    onFirstUnchecked: (() -> Unit)?,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = onPrevious,
            enabled = !busy && index > 0,
            modifier = Modifier.heightIn(min = 48.dp).testTag("wizard-previous"),
        ) { Text(stringResource(Res.string.wizard_previous)) }
        if (index < total) {
            OutlinedButton(
                onClick = onNext,
                enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp).testTag("wizard-next"),
            ) { Text(stringResource(if (index == total - 1) Res.string.wizard_to_summary else Res.string.wizard_next)) }
            OutlinedButton(
                onClick = onSummary,
                enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp).testTag("wizard-summary"),
            ) { Text(stringResource(Res.string.wizard_summary)) }
        } else if (onFirstUnchecked != null) {
            OutlinedButton(
                onClick = onFirstUnchecked,
                enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp).testTag("wizard-first-unchecked"),
            ) { Text(stringResource(Res.string.wizard_first_unchecked)) }
        }
    }
}

@Composable
private fun Summary(plan: WizardPlan, progress: Map<Long, CompartmentProgress>) {
    Text(
        stringResource(Res.string.wizard_summary),
        modifier = Modifier.semantics { heading() }.testTag("wizard-summary-title"),
        style = MaterialTheme.typography.titleLarge,
    )
    plan.steps.forEach { step ->
        val status = progress[step.definition.id]?.status ?: CompartmentStatus.UNCHECKED
        Text(
            "${compartmentName(step.definition)}: ${stringResource(statusLabel(status))}",
            modifier = Modifier.testTag("wizard-summary-${step.definition.id}"),
        )
    }
    if (plan.outsideOrganizer.isNotEmpty()) {
        Column(Modifier.testTag("wizard-outside"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(Res.string.wizard_outside_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            Text(stringResource(Res.string.wizard_outside_message))
            plan.outsideOrganizer.forEach { DoseLine(it) }
        }
    }
}

@Composable
private fun CompletedSession(session: Preparation, onClose: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("wizard-done"),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (session.status == PreparationStatus.READY) {
                Text(
                    stringResource(Res.string.wizard_done_title),
                    modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(stringResource(Res.string.preparation_period, session.periodStart, session.periodEnd))
                session.completedAt?.let {
                    Text(
                        stringResource(Res.string.wizard_completed_at, it.toString().take(16).replace('T', ' ')),
                        modifier = Modifier.testTag("wizard-completed-at"),
                    )
                }
            } else {
                AppErrorState(stringResource(Res.string.wizard_session_closed))
            }
        }
    }
    AppActionButton(
        text = stringResource(Res.string.wizard_back_to_preparation),
        onClick = onClose,
        modifier = Modifier.fillMaxWidth().testTag("wizard-close"),
    )
}

@Composable
private fun DoseLine(dose: DoseOccurrence) {
    Text(
        stringResource(
            Res.string.wizard_dose,
            dose.medicationName,
            dose.doseAmountSnapshot.content,
            dose.doseUnitSnapshot,
            dose.scheduledDate,
            dose.scheduledTime,
        ),
        modifier = Modifier.testTag("wizard-dose-${dose.id}"),
    )
}

@Composable
private fun compartmentName(definition: CompartmentDefinitionResponse): String =
    definition.label.ifBlank { stringResource(Res.string.wizard_compartment_number, definition.positionIndex + 1) }

private fun statusLabel(status: CompartmentStatus) = when (status) {
    CompartmentStatus.UNCHECKED -> Res.string.wizard_status_unchecked
    CompartmentStatus.PREPARED -> Res.string.wizard_status_prepared
    CompartmentStatus.INTENTIONALLY_EMPTY -> Res.string.wizard_status_empty
}
