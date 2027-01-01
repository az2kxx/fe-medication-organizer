package com.elcomp.medicationorganizer.features.preparation.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.core.demo.CompartmentStatus
import com.elcomp.medicationorganizer.core.demo.DemoRepository
import com.elcomp.medicationorganizer.core.demo.Preparation
import com.elcomp.medicationorganizer.core.demo.PreparationStatus
import com.elcomp.medicationorganizer.core.demo.StartPreparation
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.time.currentLocalDate
import com.elcomp.medicationorganizer.core.time.shiftDate
import com.elcomp.medicationorganizer.core.ui.AppActionButton
import com.elcomp.medicationorganizer.core.ui.AppEmptyState
import com.elcomp.medicationorganizer.core.ui.AppSubmitButton
import com.elcomp.medicationorganizer.core.ui.AppTextField
import com.elcomp.medicationorganizer.core.ui.LoadContent
import com.elcomp.medicationorganizer.features.organizers.data.UserOrganizer
import com.elcomp.medicationorganizer.features.organizers.data.dto.OrganizerModelDetails
import com.elcomp.medicationorganizer.features.organizers.presentation.assignmentName
import com.elcomp.medicationorganizer.resources.*
import kotlin.time.Instant
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Why the screen re-read the current session after a start request. */
internal enum class StartNotice { ALREADY_STARTED, NOT_CONFIRMED }

/**
 * Runs one start request. A 409 means a session already runs; any other API failure may have committed before
 * the reply was lost. Either way the caller re-reads the current session instead of posting again.
 */
internal suspend fun startOrExplain(start: suspend () -> Unit): StartNotice? = try {
    start()
    null
} catch (failure: ApiException) {
    if (failure.error == ApiError.CONFLICT) StartNotice.ALREADY_STARTED else StartNotice.NOT_CONFIRMED
}

/**
 * Starts a preparation cycle for the selected assignment or resumes the one in progress (FE-16).
 * The start is posted for the assignment ID, never the model ID, and runs through [mutate] so leaving the screen
 * does not cancel it. Any conflict or lost response is settled by reading the current session again.
 * A session in progress continues in [PreparationWizard] (FE-17), which also opens right after a confirmed start.
 */
@Composable
internal fun PreparationContent(
    demo: DemoRepository,
    assignment: UserOrganizer,
    modelName: String?,
    busy: Boolean,
    mutate: suspend (suspend () -> Unit) -> Unit,
    revision: Long,
) {
    var reads by remember(assignment.id) { mutableIntStateOf(0) }
    var notice by remember(assignment.id) { mutableStateOf<StartNotice?>(null) }
    var wizardOpen by rememberSaveable(assignment.id) { mutableStateOf(false) }

    Text(
        stringResource(Res.string.assignment_preparation_for, assignmentName(assignment, modelName)),
        modifier = Modifier.semantics { heading() }.testTag("preparation-assignment-${assignment.id}"),
        style = MaterialTheme.typography.titleLarge,
    )
    notice?.let {
        Text(
            stringResource(
                if (it == StartNotice.ALREADY_STARTED) Res.string.preparation_already_started
                else Res.string.preparation_not_confirmed,
            ),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("preparation-notice"),
        )
    }
    if (wizardOpen) {
        // Outside the revision key: the wizard's own writes publish revisions and must not restart it.
        PreparationWizard(demo, assignment.id, assignment.organizerModelId, busy, mutate) {
            wizardOpen = false
            reads++
        }
        return
    }
    // The start POST can publish its revision before the caller receives the response.
    // Keep the submitting form alive until it opens the wizard or re-reads the session.
    var startingRevision by remember(assignment.id) { mutableStateOf<Long?>(null) }
    key(demo, assignment.id, assignment.organizerModelId, startingRevision ?: revision, reads) {
        LoadContent(load = { demo.organizerModel(assignment.organizerModelId) to demo.currentPreparationOrNull(assignment.id) }) {
                (model, session) ->
            when (session?.status) {
                PreparationStatus.IN_PROGRESS -> InProgressSession(session) { wizardOpen = true }
                PreparationStatus.READY, PreparationStatus.CANCELLED, null -> {
                    if (session != null) PreviousSession(session)
                    StartForm(demo, assignment, model, busy) { request ->
                        notice = null
                        startingRevision = revision
                        try {
                            notice = startOrExplain { mutate { demo.startPreparation(request, assignment.id) } }
                            if (notice == null) wizardOpen = true
                        } finally {
                            // Settle the outcome from the account, never with a second POST.
                            startingRevision = null
                            reads++
                        }
                    }
                }
            }
        }
    }
}

private suspend fun DemoRepository.currentPreparationOrNull(organizerId: Long): Preparation? = try {
    currentPreparation(organizerId)
} catch (failure: ApiException) {
    if (failure.error == ApiError.NOT_FOUND) null else throw failure
}

@Composable
private fun InProgressSession(session: Preparation, onResume: () -> Unit) {
    val checked = session.compartments.count { it.status != CompartmentStatus.UNCHECKED }
    SessionCard(Modifier.testTag("preparation-in-progress")) {
        Text(
            stringResource(Res.string.assignment_preparation_in_progress),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        Text(stringResource(Res.string.preparation_period, session.periodStart, session.periodEnd))
        Text(
            stringResource(Res.string.preparation_progress, checked, session.compartments.size),
            modifier = Modifier.testTag("preparation-progress"),
        )
        AppActionButton(
            text = stringResource(Res.string.preparation_resume),
            onClick = onResume,
            modifier = Modifier.fillMaxWidth().testTag("preparation-resume"),
        )
    }
}

@Composable
private fun PreviousSession(session: Preparation) {
    val (text, tag) = if (session.status == PreparationStatus.READY) {
        stringResource(Res.string.preparation_ready_for, session.periodStart, session.periodEnd) to "preparation-ready"
    } else {
        stringResource(Res.string.preparation_cancelled) to "preparation-cancelled"
    }
    SessionCard(Modifier.testTag(tag)) { Text(text, style = MaterialTheme.typography.bodyLarge) }
}

@Composable
private fun StartForm(
    demo: DemoRepository,
    assignment: UserOrganizer,
    model: OrganizerModelDetails,
    busy: Boolean,
    onStart: suspend (StartPreparation) -> Unit,
) {
    val today = remember { currentLocalDate() }
    var start by rememberSaveable(assignment.id) { mutableStateOf(today) }
    val days = (model.daysCovered ?: 1).coerceAtLeast(1)
    val startError = startDateError(start.trim(), today)
    val period = if (startError == null) start.trim().let { it to shiftDate(it, days - 1) } else null

    Text(
        stringResource(Res.string.preparation_start_title),
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
    Text(stringResource(Res.string.preparation_start_hint, days))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Triple(Res.string.preparation_start_today, today, "preparation-start-today"),
            Triple(Res.string.preparation_start_tomorrow, shiftDate(today, 1), "preparation-start-tomorrow"),
        ).forEach { (label, date, tag) ->
            FilterChip(
                selected = start.trim() == date,
                onClick = { start = date },
                enabled = !busy,
                label = { Text(stringResource(label)) },
                modifier = Modifier.heightIn(min = 48.dp).testTag(tag),
            )
        }
    }
    AppTextField(
        value = start,
        onValueChange = { start = it },
        label = stringResource(Res.string.preparation_start_date),
        errorMessage = startError?.let { stringResource(it) },
        enabled = !busy,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
        modifier = Modifier.testTag("preparation-start-date"),
    )
    if (period == null) return
    val (first, last) = period
    Text(
        stringResource(Res.string.preparation_period, first, last),
        modifier = Modifier.testTag("preparation-period"),
        style = MaterialTheme.typography.titleMedium,
    )
    // The plan decides whether there is anything to put in the organizer for this period.
    key(demo, assignment.id, first, last) {
        LoadContent(load = { demo.weeklyPlan(first, assignment.id).count { it.scheduledDate in first..last } }) { doses ->
            if (doses == 0) {
                AppEmptyState(
                    title = stringResource(Res.string.preparation_no_doses_title),
                    message = stringResource(Res.string.preparation_no_doses_message),
                    modifier = Modifier.testTag("preparation-no-doses"),
                )
            } else {
                Text(stringResource(Res.string.preparation_doses_in_period, doses))
                AppSubmitButton(
                    text = stringResource(Res.string.preparation_start),
                    onSubmit = { onStart(StartPreparation(first, last)) },
                    enabled = !busy,
                    isSaving = busy,
                    modifier = Modifier.fillMaxWidth().testTag("preparation-start"),
                )
            }
        }
    }
}

@Composable
private fun SessionCard(modifier: Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

/** Only an existing calendar date from today onwards can start a cycle. */
internal fun startDateError(value: String, today: String): StringResource? {
    if (!IsoDate.matches(value)) return Res.string.preparation_invalid_date
    val parsed = Instant.parseOrNull("${value}T00:00:00Z") ?: return Res.string.preparation_invalid_date
    if (!parsed.toString().startsWith(value)) return Res.string.preparation_invalid_date
    return if (value < today) Res.string.preparation_start_in_past else null
}

private val IsoDate = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
