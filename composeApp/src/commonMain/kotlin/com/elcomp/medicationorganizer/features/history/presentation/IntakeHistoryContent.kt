package com.elcomp.medicationorganizer.features.history.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.core.demo.DEMO_DATE
import com.elcomp.medicationorganizer.core.demo.DOSE_HISTORY_MAX_DAYS
import com.elcomp.medicationorganizer.core.demo.DemoRepository
import androidx.compose.runtime.remember
import com.elcomp.medicationorganizer.features.intake.data.DemoIntakeRepository
import com.elcomp.medicationorganizer.core.demo.DoseHistoryEntry
import com.elcomp.medicationorganizer.features.intake.data.IntakeRepository
import com.elcomp.medicationorganizer.core.demo.DoseStatus
import com.elcomp.medicationorganizer.core.demo.IntakeStatus
import com.elcomp.medicationorganizer.core.time.currentLocalDate
import com.elcomp.medicationorganizer.core.time.shiftDate
import com.elcomp.medicationorganizer.core.ui.AppActionButton
import com.elcomp.medicationorganizer.core.ui.AppEmptyState
import com.elcomp.medicationorganizer.core.ui.AppTextField
import com.elcomp.medicationorganizer.core.ui.LoadContent
import com.elcomp.medicationorganizer.resources.*
import kotlin.time.Instant
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private const val HISTORY_PAGE_SIZE = 24

@Composable
fun IntakeHistoryContent(demo: DemoRepository, revision: Long, initialEndDate: String? = null) {
    IntakeHistoryContent(remember(demo) { DemoIntakeRepository(demo) }, revision, initialEndDate)
}

@Composable
internal fun IntakeHistoryContent(repository: IntakeRepository, revision: Long, initialEndDate: String? = null) {
    var to by rememberSaveable { mutableStateOf(initialEndDate ?: currentLocalDate()) }
    var from by rememberSaveable { mutableStateOf(shiftDate(to, -6)) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var visibleCount by rememberSaveable(from, to) { mutableIntStateOf(HISTORY_PAGE_SIZE) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (editing) {
            HistoryRangeEditor(from, to, onCancel = { editing = false }) { start, end ->
                from = start
                to = end
                editing = false
            }
        } else {
            Text(
                stringResource(Res.string.history_range, from, to),
                Modifier.testTag("history-range").semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            if (repository.reportsOnly) {
                Text(stringResource(Res.string.history_reports_only))
            } else {
                val context = if (to >= DEMO_DATE) Res.string.history_after_demo_day else Res.string.history_demo_day
                Text(stringResource(context, DEMO_DATE), style = MaterialTheme.typography.bodyMedium)
            }
            OutlinedButton(
                onClick = { editing = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("history-edit-range"),
            ) { Text(stringResource(Res.string.history_change_range)) }

            key(repository, from, to, revision) {
                LoadContent(load = { repository.history(from, to) }) { entries ->
                    if (entries.isEmpty()) {
                        AppEmptyState(
                            stringResource(if (repository.reportsOnly) Res.string.history_no_records else Res.string.history_no_doses),
                            stringResource(Res.string.history_try_range),
                            Modifier.testTag("history-empty"),
                        )
                    }
                    for (entry in entries.take(visibleCount)) {
                        key(entry.occurrence.id, entry.record?.id) { HistoryDoseCard(entry) }
                    }
                    if (visibleCount < entries.size) {
                        OutlinedButton(
                            onClick = { visibleCount += HISTORY_PAGE_SIZE },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("history-show-more"),
                        ) { Text(stringResource(Res.string.history_show_more)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryRangeEditor(
    from: String,
    to: String,
    onCancel: () -> Unit,
    onApply: (String, String) -> Unit,
) {
    var start by rememberSaveable { mutableStateOf(from) }
    var end by rememberSaveable { mutableStateOf(to) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    val error = if (submitted) rangeError(start.trim(), end.trim()) else null
    val focus = LocalFocusManager.current

    Text(stringResource(Res.string.history_choose_range), style = MaterialTheme.typography.titleMedium)
    TextButton(
        onClick = {
            val today = currentLocalDate()
            focus.clearFocus()
            onApply(shiftDate(today, -6), today)
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("history-recent"),
    ) { Text(stringResource(Res.string.history_recent)) }
    AppTextField(start, { start = it }, stringResource(Res.string.history_from), Modifier.testTag("history-from"))
    AppTextField(end, { end = it }, stringResource(Res.string.history_to), Modifier.testTag("history-to"))
    if (error != null) {
        Text(
            stringResource(error, DOSE_HISTORY_MAX_DAYS),
            Modifier.testTag("history-range-error").semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.error,
        )
    }
    AppActionButton(
        stringResource(Res.string.history_apply),
        onClick = {
            val first = start.trim()
            val last = end.trim()
            submitted = true
            if (rangeError(first, last) == null) {
                focus.clearFocus()
                onApply(first, last)
            }
        },
        modifier = Modifier.fillMaxWidth().testTag("history-apply"),
    )
    TextButton(
        onClick = {
            focus.clearFocus()
            onCancel()
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) { Text(stringResource(Res.string.schedule_cancel)) }
}

private fun rangeError(from: String, to: String): StringResource? {
    val start = from.midnightUtc() ?: return Res.string.history_invalid_from
    val end = to.midnightUtc() ?: return Res.string.history_invalid_to
    return when {
        end < start -> Res.string.medication_end_before_start
        (end - start).inWholeDays >= DOSE_HISTORY_MAX_DAYS -> Res.string.history_range_too_long
        else -> null
    }
}

private val isoDay = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")

private fun String.midnightUtc(): Instant? {
    if (!isoDay.matches(this)) return null
    return try {
        Instant.parse("${this}T00:00:00Z")
    } catch (_: IllegalArgumentException) {
        null
    }
}

@Composable
private fun HistoryDoseCard(entry: DoseHistoryEntry) {
    val dose = entry.occurrence
    val record = entry.record
    val id = dose.id
    val status = when (record?.status) {
        IntakeStatus.TAKEN -> Res.string.schedule_dose_taken
        IntakeStatus.SKIPPED -> Res.string.schedule_dose_skipped
        null -> when (dose.status) {
            DoseStatus.PENDING -> Res.string.schedule_dose_pending
            DoseStatus.MISSED -> Res.string.history_missed
            DoseStatus.TAKEN -> Res.string.history_plan_taken
            DoseStatus.SKIPPED -> Res.string.history_plan_skipped
        }
    }
    Card(modifier = Modifier.fillMaxWidth().testTag("history-dose-$id")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(dose.medicationName, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(Res.string.history_planned, dose.scheduledDate, dose.scheduledTime))
            if (dose.doseAmountSnapshot != null && dose.doseUnitSnapshot != null) {
                Text(stringResource(Res.string.history_amount, dose.doseAmountSnapshot.content, dose.doseUnitSnapshot))
            }
            Text(stringResource(status), Modifier.testTag("history-status-$id"), style = MaterialTheme.typography.labelLarge)
            if (record == null) {
                Text(stringResource(Res.string.history_no_report), Modifier.testTag("history-no-report-$id"))
            } else {
                record.occurredAt?.let { occurred ->
                    Text(stringResource(Res.string.history_occurred, occurred.utcTime()), Modifier.testTag("history-occurred-$id"))
                }
                Text(stringResource(Res.string.history_recorded, record.recordedAt.utcTime()), Modifier.testTag("history-recorded-$id"))
                record.note?.takeIf { it.isNotBlank() }?.let { Text(stringResource(Res.string.history_note, it)) }
            }
        }
    }
}

private fun Instant.utcTime(): String =
    toString().removeSuffix("Z").substringBefore('.').replace('T', ' ') + " UTC"
