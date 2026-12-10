package com.elcomp.medicationorganizer.features.organizers.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.core.demo.CompartmentStatus
import com.elcomp.medicationorganizer.core.demo.DemoRepository
import com.elcomp.medicationorganizer.core.demo.DoseOccurrence
import com.elcomp.medicationorganizer.core.demo.DoseStatus
import com.elcomp.medicationorganizer.core.demo.PreparationStatus
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.time.currentLocalDate
import com.elcomp.medicationorganizer.core.time.mondayOfWeek
import com.elcomp.medicationorganizer.core.time.shiftDate
import com.elcomp.medicationorganizer.core.ui.AppErrorState
import com.elcomp.medicationorganizer.core.ui.AppLoadingState
import com.elcomp.medicationorganizer.core.ui.LoadContent
import com.elcomp.medicationorganizer.features.organizers.data.UserOrganizer
import com.elcomp.medicationorganizer.features.organizers.data.dto.CompartmentDefinitionResponse
import com.elcomp.medicationorganizer.features.organizers.data.dto.OrganizerModelDetails
import com.elcomp.medicationorganizer.features.organizers.domain.layoutRows
import com.elcomp.medicationorganizer.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun DigitalOrganizerContent(
    demo: DemoRepository?,
    model: OrganizerModelDetails,
    assignment: UserOrganizer,
    revision: Long,
) {
    var chosenDate by rememberSaveable(assignment.id) { mutableStateOf<String?>(null) }
    var full by rememberSaveable(assignment.id) { mutableStateOf(true) }
    var selectedId by rememberSaveable(assignment.id, model.id) { mutableStateOf<Long?>(null) }
    var detailsOpen by rememberSaveable(assignment.id, model.id) { mutableStateOf(false) }
    val today = currentLocalDate()
    val date = chosenDate ?: today
    val weekStart = mondayOfWeek(date)
    val week = remember(weekStart) { (0..6).map { shiftDate(weekStart, it) } }
    val weekday = week.indexOf(date) + 1
    val rows = remember(model) { model.layoutRows() }
    val slotIds = remember(model) { model.compartments.map { it.id }.toSet() }

    Text(assignmentName(assignment, model.name), style = MaterialTheme.typography.titleLarge)
    PeriodControls(full, date, week, onMode = { full = it }, onShift = { chosenDate = shiftDate(date, it) },
        onToday = { chosenDate = null })

    var retry by remember { mutableIntStateOf(0) }
    val plan by key(demo, assignment.id, weekStart, revision, retry) {
        produceState<OrganizerPlan>(if (demo == null) OrganizerPlan.Unavailable else OrganizerPlan.Loading) {
            if (demo != null) {
                value = try {
                    OrganizerPlan.Ready(demo.weeklyPlan(weekStart, assignment.id))
                } catch (_: ApiException) {
                    OrganizerPlan.Failed
                }
            }
        }
    }
    PlanFeedback(plan, inDialog = false, onRetry = { retry++ })
    val occurrences = (plan as? OrganizerPlan.Ready)?.doses.orEmpty()
    val doses = remember(occurrences, full, date) {
        occurrences.filter {
            it.userOrganizerId == assignment.id && it.scheduledDate in week.first()..week.last() &&
                (full || it.scheduledDate == date)
        }.sortedWith(compareBy(DoseOccurrence::scheduledDate, DoseOccurrence::scheduledTime, DoseOccurrence::id))
    }
    val bySlot = remember(doses) { doses.groupBy(DoseOccurrence::compartmentDefinitionId) }
    val visibleRows = rows.mapNotNull { row ->
        val slots = row.compartments.filter {
            full || it.dayOfWeek == null || it.dayOfWeek == weekday || it.id in bySlot
        }
        if (slots.isEmpty()) null else row.copy(compartments = slots)
    }
    if (visibleRows.isEmpty()) {
        Text(stringResource(if (rows.isEmpty()) Res.string.organizer_layout_empty else Res.string.digital_no_slots_day))
    }
    visibleRows.forEach { row ->
        row.dayOfWeek?.let { dayName(it) }?.let { label ->
            Text(label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            row.compartments.forEach { slot ->
                key(slot.id) {
                    SlotButton(slot, row.dayOfWeek != null, bySlot[slot.id].orEmpty(), selectedId == slot.id) {
                        selectedId = slot.id
                        detailsOpen = true
                    }
                }
            }
        }
    }
    val unassigned = doses.filter { it.compartmentDefinitionId !in slotIds }
    if (unassigned.isNotEmpty()) {
        Column(Modifier.testTag("digital-unassigned"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.digital_unassigned), Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium)
            unassigned.forEach { DoseLine(it) }
        }
    }

    val selected = model.compartments.firstOrNull { it.id == selectedId }
    if (detailsOpen && selected != null) {
        val slotDate = selected.dayOfWeek?.let { week.getOrNull(it - 1) }
        SlotDetails(demo, assignment.id, selected, bySlot[selected.id].orEmpty(),
            periodStart = if (full) slotDate ?: week.first() else date,
            periodEnd = if (full) slotDate ?: week.last() else date,
            plan = plan, revision = revision, onRetry = { retry++ }, onClose = { detailsOpen = false })
    }
}

private sealed interface OrganizerPlan {
    data object Unavailable : OrganizerPlan
    data object Loading : OrganizerPlan
    data object Failed : OrganizerPlan
    data class Ready(val doses: List<DoseOccurrence>) : OrganizerPlan
}

@Composable
private fun PlanFeedback(plan: OrganizerPlan, inDialog: Boolean, onRetry: () -> Unit) {
    when (plan) {
        OrganizerPlan.Unavailable -> Text(
            stringResource(if (inDialog) Res.string.digital_live_doses else Res.string.digital_live_availability),
            Modifier.testTag(if (inDialog) "digital-dose-unavailable" else "digital-live-availability"),
        )
        OrganizerPlan.Loading -> AppLoadingState()
        OrganizerPlan.Failed -> AppErrorState(
            stringResource(Res.string.digital_plan_failed),
            Modifier.testTag("digital-plan-error"),
            onRetry,
        )
        is OrganizerPlan.Ready -> Unit
    }
}

@Composable
private fun PeriodControls(
    full: Boolean,
    date: String,
    week: List<String>,
    onMode: (Boolean) -> Unit,
    onShift: (Int) -> Unit,
    onToday: () -> Unit,
) {
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(full, { onMode(true) }, label = { Text(stringResource(Res.string.digital_full)) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("digital-layout-full"))
        FilterChip(!full, { onMode(false) }, label = { Text(stringResource(Res.string.digital_day)) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("digital-layout-day"))
    }
    Text(if (full) stringResource(Res.string.digital_range, week.first(), week.last()) else date,
        Modifier.testTag("digital-date").semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    val step = if (full) 7 else 1
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ onShift(-step) }, modifier = Modifier.heightIn(min = 48.dp).testTag("digital-previous")) {
            Text(stringResource(if (full) Res.string.digital_previous_week else Res.string.digital_previous_day))
        }
        OutlinedButton({ onShift(step) }, modifier = Modifier.heightIn(min = 48.dp).testTag("digital-next")) {
            Text(stringResource(if (full) Res.string.digital_next_week else Res.string.digital_next_day))
        }
        TextButton(onToday, modifier = Modifier.heightIn(min = 48.dp).testTag("digital-today")) {
            Text(stringResource(Res.string.navigation_today))
        }
    }
}

@Composable
private fun slotText(slot: CompartmentDefinitionResponse, rowHasDay: Boolean): CompartmentText {
    val day = slot.dayOfWeek?.let { dayName(it) }
    val time = slot.timeOfDay?.let { timeName(it) }
    if (slot.label.isNotBlank()) return compartmentText(slot.label, day, time, rowHasDay)
    val number = stringResource(Res.string.digital_number, slot.positionIndex + 1)
    return compartmentText(number, day, time, rowHasDay)
}

@Composable
private fun timeWindow(slot: CompartmentDefinitionResponse): String? {
    val from = slot.timeFrom
    val to = slot.timeTo
    return when {
        from != null && to != null -> stringResource(Res.string.digital_window, from, to)
        from != null -> stringResource(Res.string.digital_from, from)
        to != null -> stringResource(Res.string.digital_to, to)
        else -> null
    }
}

@Composable
private fun SlotButton(
    slot: CompartmentDefinitionResponse,
    rowHasDay: Boolean,
    doses: List<DoseOccurrence>,
    selected: Boolean,
    onOpen: () -> Unit,
) {
    val text = slotText(slot, rowHasDay)
    val reports = doses.count { it.status == DoseStatus.TAKEN || it.status == DoseStatus.SKIPPED }
    val count = if (doses.isEmpty()) null else stringResource(Res.string.digital_reports, reports, doses.size)
    val hours = timeWindow(slot)
    val description = listOfNotNull(text.description, hours, count).joinToString(", ")
    FilterChip(
        selected = selected,
        onClick = onOpen,
        modifier = Modifier.heightIn(min = 56.dp).testTag("digital-cell-${slot.id}")
            .semantics { contentDescription = description },
        label = {
            Column(Modifier.padding(vertical = 6.dp).clearAndSetSemantics {}) {
                Text(text.label, style = MaterialTheme.typography.titleMedium)
                text.context?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                hours?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                count?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                if (selected) Text(stringResource(Res.string.digital_selected), style = MaterialTheme.typography.labelLarge)
            }
        },
    )
}

@Composable
private fun SlotDetails(
    demo: DemoRepository?,
    organizerId: Long,
    slot: CompartmentDefinitionResponse,
    doses: List<DoseOccurrence>,
    periodStart: String,
    periodEnd: String,
    plan: OrganizerPlan,
    revision: Long,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(onClose, modifier = Modifier.heightIn(min = 48.dp).testTag("digital-close")) {
                Text(stringResource(Res.string.digital_close))
            }
        },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).testTag("digital-details-${slot.id}"),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val text = slotText(slot, false)
                Text(text.description, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                timeWindow(slot)?.let { Text(it) }
                if (demo == null) {
                    Text(stringResource(Res.string.digital_live_preparation), Modifier.testTag("digital-preparation"))
                } else {
                    key(demo, organizerId, revision) {
                        PreparationLine(demo, organizerId, slot.id, periodStart, periodEnd)
                    }
                }
                Text(stringResource(Res.string.digital_doses), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium)
                PlanFeedback(plan, inDialog = true, onRetry = onRetry)
                if (plan is OrganizerPlan.Ready && doses.isEmpty()) {
                    Text(stringResource(Res.string.digital_no_doses), Modifier.testTag("digital-empty"))
                }
                doses.forEach { DoseLine(it) }
            }
        },
    )
}

@Composable
private fun PreparationLine(demo: DemoRepository, organizerId: Long, slotId: Long, start: String, end: String) {
    LoadContent(load = {
        try {
            demo.currentPreparation(organizerId)
        } catch (failure: ApiException) {
            if (failure.error != ApiError.NOT_FOUND) throw failure
            null
        }
    }) { session ->
        val relevant = session?.takeIf {
            it.userOrganizerId == organizerId && it.status != PreparationStatus.CANCELLED &&
                it.periodStart <= end && it.periodEnd >= start
        }
        val status = relevant?.compartments?.firstOrNull { it.compartmentDefinitionId == slotId }?.status
        val label = when (status) {
            CompartmentStatus.PREPARED -> Res.string.digital_prepared
            CompartmentStatus.UNCHECKED -> Res.string.digital_unchecked
            CompartmentStatus.INTENTIONALLY_EMPTY -> Res.string.digital_intentionally_empty
            null -> null
        }
        val text = if (relevant != null && label != null) {
            stringResource(Res.string.digital_preparation, maxOf(start, relevant.periodStart),
                minOf(end, relevant.periodEnd), stringResource(label))
        } else stringResource(Res.string.digital_no_preparation)
        Text(text, Modifier.testTag("digital-preparation"))
    }
}

@Composable
private fun DoseLine(dose: DoseOccurrence) {
    val label = when (dose.status) {
        DoseStatus.PENDING -> Res.string.schedule_dose_pending
        DoseStatus.TAKEN -> Res.string.schedule_dose_taken
        DoseStatus.SKIPPED -> Res.string.schedule_dose_skipped
        DoseStatus.MISSED -> Res.string.schedule_dose_missed
    }
    Column(Modifier.testTag("digital-dose-${dose.id}").semantics(mergeDescendants = true) {}) {
        Text(dose.medicationName, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(Res.string.digital_dose, dose.scheduledDate, dose.scheduledTime,
            dose.doseAmountSnapshot.content, dose.doseUnitSnapshot))
        Text(stringResource(label))
    }
}
