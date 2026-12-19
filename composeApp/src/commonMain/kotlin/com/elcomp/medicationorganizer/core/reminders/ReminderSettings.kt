package com.elcomp.medicationorganizer.core.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.core.ui.AppSubmitButton
import com.elcomp.medicationorganizer.core.ui.AppTextField
import com.elcomp.medicationorganizer.resources.*
import org.jetbrains.compose.resources.stringResource

private val Weekdays = listOf(
    Res.string.day_1, Res.string.day_2, Res.string.day_3, Res.string.day_4,
    Res.string.day_5, Res.string.day_6, Res.string.day_7,
)
private val TimeFormat = Regex("([01][0-9]|2[0-3]):[0-5][0-9]")

/** Settings section: the permission state, the on/off switch and the local preparation reminder. */
@Composable
internal fun ReminderSettings(controller: ReminderController) {
    LaunchedEffect(controller, controller.version) { controller.refreshPermission() }

    Text(
        stringResource(Res.string.reminders_title),
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
    )
    val active = controller.enabled && controller.permission == ReminderPermission.GRANTED
    val state = when {
        controller.permission == ReminderPermission.DENIED -> Res.string.reminders_state_denied
        active -> Res.string.reminders_state_on
        else -> Res.string.reminders_state_off
    }
    Text(
        stringResource(state),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("reminders-state"),
    )
    if (active) {
        controller.scheduled?.let {
            Text(stringResource(Res.string.reminders_scheduled, it), modifier = Modifier.testTag("reminders-scheduled"))
        }
        if (!controller.platform.exactAlarmsAllowed()) {
            Text(stringResource(Res.string.reminders_inexact), modifier = Modifier.testTag("reminders-inexact"))
        }
        Text(stringResource(Res.string.reminders_horizon, REMINDER_HORIZON_DAYS), style = MaterialTheme.typography.bodyMedium)
        AppSubmitButton(
            text = stringResource(Res.string.reminders_disable),
            onSubmit = controller::disable,
            modifier = Modifier.fillMaxWidth().testTag("reminders-disable"),
        )
    } else if (controller.permission == ReminderPermission.DENIED) {
        OutlinedButton(
            onClick = controller.platform::openSystemSettings,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("reminders-system-settings"),
        ) { Text(stringResource(Res.string.reminders_open_system_settings)) }
    } else {
        AppSubmitButton(
            text = stringResource(Res.string.reminders_enable),
            onSubmit = controller::enable,
            modifier = Modifier.fillMaxWidth().testTag("reminders-enable"),
        )
    }
    PreparationReminderForm(controller)
}

@Composable
private fun PreparationReminderForm(controller: ReminderController) {
    val saved = controller.preparation
    var enabled by rememberSaveable(saved) { mutableStateOf(saved.enabled) }
    var weekday by rememberSaveable(saved) { mutableStateOf(saved.weekday) }
    var time by rememberSaveable(saved) { mutableStateOf(saved.time) }
    val timeValid = TimeFormat.matches(time.trim())
    val draft = PreparationReminderSettings(enabled, weekday, time.trim())

    Text(
        stringResource(Res.string.reminders_preparation_title),
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
    Text(stringResource(Res.string.reminders_preparation_hint), style = MaterialTheme.typography.bodyMedium)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Switch(
            checked = enabled,
            onCheckedChange = { enabled = it },
            modifier = Modifier.testTag("reminders-preparation-switch"),
        )
        Text(stringResource(Res.string.reminders_preparation_switch))
    }
    if (enabled) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Weekdays.forEachIndexed { index, label ->
                FilterChip(
                    selected = weekday == index + 1,
                    onClick = { weekday = index + 1 },
                    label = { Text(stringResource(label)) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("reminders-preparation-day-${index + 1}"),
                )
            }
        }
        AppTextField(
            value = time,
            onValueChange = { time = it },
            label = stringResource(Res.string.reminders_preparation_time),
            errorMessage = if (timeValid) null else stringResource(Res.string.reminders_invalid_time),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
            modifier = Modifier.testTag("reminders-preparation-time"),
        )
    }
    AppSubmitButton(
        text = stringResource(Res.string.reminders_preparation_save),
        enabled = (!enabled || timeValid) && draft != saved,
        onSubmit = { controller.savePreparation(draft) },
        modifier = Modifier.fillMaxWidth().testTag("reminders-preparation-save"),
    )
}
