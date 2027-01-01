package com.elcomp.medicationorganizer.features.intake.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.core.demo.DoseStatus
import com.elcomp.medicationorganizer.core.demo.IntakeStatus
import com.elcomp.medicationorganizer.core.ui.AppActionButton
import com.elcomp.medicationorganizer.core.ui.AppTextField
import com.elcomp.medicationorganizer.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun DoseIntakeForm(
    state: DoseIntakeState,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dose = state.occurrence
    val phase = state.phase
    Column(
        modifier = modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
            .padding(24.dp).testTag("intake-form"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(Res.string.intake_title),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
        )
        Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(dose.medicationName, style = MaterialTheme.typography.titleLarge)
            if (dose.doseAmountSnapshot != null && dose.doseUnitSnapshot != null) {
                Text(stringResource(Res.string.intake_amount, dose.doseAmountSnapshot.content, dose.doseUnitSnapshot))
            } else {
                Text(stringResource(Res.string.plan_quantity_unspecified))
            }
            Text(stringResource(Res.string.intake_planned, dose.scheduledDate, dose.scheduledTime))
        }

        when (phase) {
            IntakePhase.EDITING, IntakePhase.INVALID_TIME, IntakePhase.SAVING, IntakePhase.SAVE_FAILED ->
                IntakeFields(state)
            else -> IntakeResult(state)
        }
        OutlinedButton(
            onClick = onClose,
            enabled = state.canClose,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("intake-close"),
        ) {
            Text(stringResource(Res.string.intake_close))
        }
    }
}

@Composable
private fun IntakeFields(state: DoseIntakeState) {
    var selected by rememberSaveable(state.occurrence.id) { mutableStateOf<IntakeStatus?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val phase = state.phase

    Text(stringResource(Res.string.intake_choice), style = MaterialTheme.typography.titleMedium)
    Column(modifier = Modifier.fillMaxWidth().selectableGroup()) {
        for (status in IntakeStatus.entries) {
            val taken = status == IntakeStatus.TAKEN
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .selectable(
                        selected = selected == status,
                        enabled = state.editable,
                        role = Role.RadioButton,
                        onClick = { selected = status },
                    )
                    .testTag(if (taken) "intake-taken" else "intake-skipped")
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(selected = selected == status, onClick = null, enabled = state.editable)
                Text(stringResource(if (taken) Res.string.intake_taken else Res.string.intake_skipped))
            }
        }
    }
    val keyboardOptions = KeyboardOptions(
        keyboardType = KeyboardType.Ascii,
        autoCorrectEnabled = false,
        imeAction = ImeAction.Next,
    )
    AppTextField(
        value = state.date,
        onValueChange = state::editDate,
        label = stringResource(Res.string.intake_date),
        enabled = state.editable,
        keyboardOptions = keyboardOptions,
        modifier = Modifier.testTag("intake-date"),
    )
    AppTextField(
        value = state.time,
        onValueChange = state::editTime,
        label = stringResource(Res.string.intake_time),
        errorMessage = if (phase == IntakePhase.INVALID_TIME) stringResource(Res.string.intake_invalid_time) else null,
        enabled = state.editable,
        keyboardOptions = keyboardOptions,
        modifier = Modifier.testTag("intake-time"),
    )
    AppTextField(
        value = state.note,
        onValueChange = state::editNote,
        label = stringResource(Res.string.intake_note),
        enabled = state.editable,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        modifier = Modifier.testTag("intake-note"),
    )
    if (phase == IntakePhase.SAVE_FAILED) {
        Text(
            stringResource(Res.string.intake_save_failed),
            modifier = Modifier.testTag("intake-result").semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.error,
        )
    }
    AppActionButton(
        text = stringResource(
            when (phase) {
                IntakePhase.SAVING -> Res.string.component_saving
                IntakePhase.SAVE_FAILED -> Res.string.intake_resubmit
                else -> Res.string.intake_submit
            },
        ),
        onClick = {
            selected?.let {
                keyboard?.hide()
                state.submit(it)
            }
        },
        enabled = state.editable && selected != null,
        modifier = Modifier.fillMaxWidth().testTag("intake-submit").semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun IntakeResult(state: DoseIntakeState) {
    val label = when (state.phase) {
        IntakePhase.REFRESHING -> Res.string.intake_refreshing
        IntakePhase.REFRESH_FAILED -> Res.string.intake_refresh_failed
        IntakePhase.RECORDED -> Res.string.intake_saved
        IntakePhase.CONFLICT -> Res.string.intake_conflict
        IntakePhase.UNAVAILABLE -> Res.string.intake_unavailable
        IntakePhase.ALREADY_RECORDED -> Res.string.intake_closed
        else -> return
    }
    Column(
        modifier = Modifier.testTag("intake-result").semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
        state.resolvedStatus?.let { status ->
            val statusLabel = when (status) {
                DoseStatus.PENDING -> Res.string.schedule_dose_pending
                DoseStatus.TAKEN -> Res.string.schedule_dose_taken
                DoseStatus.SKIPPED -> Res.string.schedule_dose_skipped
                DoseStatus.MISSED -> Res.string.schedule_dose_missed
            }
            Text(stringResource(statusLabel))
        }
    }
    if (state.phase == IntakePhase.REFRESH_FAILED) {
        AppActionButton(
            stringResource(Res.string.intake_retry_refresh),
            onClick = state::retryRefresh,
            modifier = Modifier.fillMaxWidth().testTag("intake-retry"),
        )
    }
}
