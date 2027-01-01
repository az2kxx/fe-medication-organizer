package com.elcomp.medicationorganizer.features.plan.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.features.plan.data.PlanRepository
import com.elcomp.medicationorganizer.core.demo.DoseOccurrence
import com.elcomp.medicationorganizer.core.demo.DoseStatus
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.time.rememberLocalDate
import com.elcomp.medicationorganizer.core.time.mondayOfWeek
import com.elcomp.medicationorganizer.core.time.shiftDate
import com.elcomp.medicationorganizer.core.ui.AppErrorState
import com.elcomp.medicationorganizer.core.ui.LoadContent
import com.elcomp.medicationorganizer.features.organizers.data.UserOrganizer
import com.elcomp.medicationorganizer.features.organizers.data.dto.CompartmentDefinitionResponse
import com.elcomp.medicationorganizer.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PlanContent(
    plans: PlanRepository,
    organizer: UserOrganizer,
    revision: Long,
    onReport: (DoseOccurrence) -> Unit,
) {
    var chosenDate by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedDate = chosenDate ?: rememberLocalDate()
    var weekly by rememberSaveable { mutableStateOf(false) }
    val firstDate = if (weekly) mondayOfWeek(selectedDate) else selectedDate
    val lastDate = if (weekly) shiftDate(firstDate, 6) else firstDate

    PlanControls(
        weekly = weekly,
        onMode = { weekly = it },
        range = if (weekly) stringResource(Res.string.plan_week_range, firstDate, lastDate) else selectedDate,
        onShift = { days -> chosenDate = shiftDate(selectedDate, days) },
        onToday = { chosenDate = null },
    )

    var layoutAttempt by remember(plans, organizer.organizerModelId) { mutableIntStateOf(0) }
    val layout by key(plans, organizer.organizerModelId, layoutAttempt) {
        produceState<Result<Map<Long, CompartmentDefinitionResponse>>?>(null) {
            value = try {
                val compartments = plans.organizerModel(organizer.organizerModelId).compartments
                Result.success(compartments.associateBy { it.id })
            } catch (error: ApiException) {
                Result.failure(error)
            }
        }
    }

    key(plans, organizer.id, weekly, firstDate, revision) {
        LoadContent(load = {
            val occurrences = if (weekly) {
                plans.weeklyPlan(firstDate, organizer.id)
            } else {
                plans.dailyPlan(firstDate, organizer.id)
            }
            occurrences.filter { it.userOrganizerId == organizer.id && it.scheduledDate in firstDate..lastDate }
                .sortedWith(compareBy(DoseOccurrence::scheduledTime, DoseOccurrence::id))
                .groupBy(DoseOccurrence::scheduledDate)
        }) { days ->
            if (layout?.isFailure == true && days.values.any { doses -> doses.any { it.compartmentDefinitionId != null } }) {
                AppErrorState(stringResource(Res.string.plan_layout_failed), onRetry = { layoutAttempt++ })
            }
            val labels = layout?.getOrNull().orEmpty()
            if (weekly) {
                Weekdays.forEachIndexed { index, weekday ->
                    val date = shiftDate(firstDate, index)
                    OutlinedButton(
                        onClick = {
                            chosenDate = date
                            weekly = false
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .testTag("plan-date-$date").semantics { heading() },
                    ) {
                        Text(stringResource(Res.string.plan_weekday_date, stringResource(weekday), date))
                    }
                    DayDoses(days[date].orEmpty(), labels, Modifier, onReport)
                }
            } else {
                DayDoses(days[firstDate].orEmpty(), labels, Modifier.testTag("plan-empty"), onReport)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlanControls(
    weekly: Boolean,
    onMode: (Boolean) -> Unit,
    range: String,
    onShift: (Int) -> Unit,
    onToday: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = !weekly,
            onClick = { onMode(false) },
            label = { Text(stringResource(Res.string.plan_day)) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("plan-day-mode"),
        )
        FilterChip(
            selected = weekly,
            onClick = { onMode(true) },
            label = { Text(stringResource(Res.string.plan_week)) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("plan-week-mode"),
        )
    }
    Text(
        range,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.testTag("plan-range").semantics { heading() },
    )
    val step = if (weekly) 7 else 1
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { onShift(-step) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("plan-previous"),
        ) {
            Text(stringResource(if (weekly) Res.string.plan_previous_week else Res.string.plan_previous_day))
        }
        OutlinedButton(
            onClick = { onShift(step) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("plan-next"),
        ) {
            Text(stringResource(if (weekly) Res.string.plan_next_week else Res.string.plan_next_day))
        }
        TextButton(onClick = onToday, modifier = Modifier.heightIn(min = 48.dp).testTag("plan-today")) {
            Text(stringResource(Res.string.navigation_today))
        }
    }
}

@Composable
private fun DayDoses(
    doses: List<DoseOccurrence>,
    labels: Map<Long, CompartmentDefinitionResponse>,
    emptyModifier: Modifier,
    onReport: (DoseOccurrence) -> Unit,
) {
    if (doses.isEmpty()) {
        Text(stringResource(Res.string.plan_no_doses), modifier = emptyModifier)
        return
    }
    doses.forEach { dose ->
        val status = when (dose.status) {
            DoseStatus.PENDING -> Res.string.schedule_dose_pending
            DoseStatus.TAKEN -> Res.string.schedule_dose_taken
            DoseStatus.SKIPPED -> Res.string.schedule_dose_skipped
            DoseStatus.MISSED -> Res.string.schedule_dose_missed
        }
        Card(modifier = Modifier.fillMaxWidth().testTag("plan-dose-${dose.id}")
            .semantics(mergeDescendants = true) {}) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(dose.scheduledTime, style = MaterialTheme.typography.titleLarge)
                Text(dose.medicationName, style = MaterialTheme.typography.titleMedium)
                if (dose.doseAmountSnapshot != null && dose.doseUnitSnapshot != null) {
                    Text(stringResource(Res.string.plan_quantity, dose.doseAmountSnapshot.content, dose.doseUnitSnapshot))
                } else {
                    Text(stringResource(Res.string.plan_quantity_unspecified))
                }
                Text(stringResource(status))
                val compartmentId = dose.compartmentDefinitionId
                Text(
                    if (compartmentId == null) stringResource(Res.string.schedule_no_compartment)
                    else labels[compartmentId]?.let { slot ->
                        slot.label.ifBlank { stringResource(Res.string.wizard_compartment_number, slot.positionIndex + 1) }
                    } ?: stringResource(Res.string.plan_compartment_assigned),
                )
                if (dose.status == DoseStatus.PENDING) {
                    val reportLabel = stringResource(
                        Res.string.intake_report_scheduled, dose.medicationName, dose.scheduledDate, dose.scheduledTime,
                    )
                    OutlinedButton(
                        onClick = { onReport(dose) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("plan-report-${dose.id}")
                            .semantics { contentDescription = reportLabel },
                    ) {
                        Text(stringResource(Res.string.intake_report, dose.medicationName))
                    }
                }
            }
        }
    }
}

private val Weekdays = listOf(
    Res.string.day_1, Res.string.day_2, Res.string.day_3, Res.string.day_4,
    Res.string.day_5, Res.string.day_6, Res.string.day_7,
)
