package com.elcomp.medicationorganizer.features.medications.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.core.demo.CreateMedication
import com.elcomp.medicationorganizer.core.ui.AppActionButton
import com.elcomp.medicationorganizer.core.ui.LoadContent
import com.elcomp.medicationorganizer.features.medications.data.DoseUnit
import com.elcomp.medicationorganizer.features.organizers.data.OrganizerLayoutRepository
import com.elcomp.medicationorganizer.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun LiveMedicationForm(
    layouts: OrganizerLayoutRepository,
    preferredId: Long?,
    busy: Boolean,
    onSave: suspend (CreateMedication) -> Unit,
    onOrganizer: () -> Unit,
    onBack: () -> Unit,
) {
    LoadContent(layouts, load = { layouts.assignedOrganizers().filter { it.active } }) { choices ->
        if (choices.isEmpty()) {
            Text(stringResource(Res.string.live_need_organizer))
            AppActionButton(stringResource(Res.string.navigation_organizer), onOrganizer)
            AppActionButton(stringResource(Res.string.medication_back), onBack)
            return@LoadContent
        }
        var selected by rememberSaveable {
            mutableStateOf(choices.firstOrNull { it.id == preferredId }?.id
                ?: choices.singleOrNull { it.isDefault }?.id ?: choices.singleOrNull()?.id)
        }
        val assignment = choices.firstOrNull { it.id == selected }
        Text(stringResource(Res.string.live_pick_organizer))
        choices.forEach { item ->
            val label = item.displayName?.takeIf { it.isNotBlank() }?.let {
                stringResource(Res.string.layout_assignment_with_id, it, item.id)
            } ?: stringResource(Res.string.layout_assignment_number, item.id)
            FilterChip(
                selected = item == assignment, enabled = !busy, onClick = { selected = item.id },
                label = { Text(label) },
                modifier = Modifier.heightIn(min = 48.dp).testTag("medication-assignment-${item.id}"),
            )
        }
        AddMedicationContent(
            live = true, isSaving = busy, canSave = assignment != null,
            onSave = { onSave(it.copy(userOrganizerId = assignment?.id)) },
            onSaved = onBack, onBack = onBack,
        )
    }
}

@Composable
internal fun DoseUnitSelector(selected: String, enabled: Boolean, onSelect: (String) -> Unit) {
    Text(stringResource(Res.string.medication_dose_unit))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DoseUnit.entries.forEach { unit ->
            FilterChip(
                selected = selected == unit.name, enabled = enabled, onClick = { onSelect(unit.name) },
                label = { Text(doseUnitLabel(unit.name)) },
                modifier = Modifier.heightIn(min = 48.dp).testTag("medication-unit-${unit.name}"),
            )
        }
    }
}

@Composable
internal fun doseUnitLabel(unit: String) = when (unit) {
    "TABLET" -> stringResource(Res.string.live_tablet)
    "CAPSULE" -> stringResource(Res.string.live_capsule)
    "DROP" -> stringResource(Res.string.live_drop)
    "PUFF" -> stringResource(Res.string.live_puff)
    "UNIT" -> stringResource(Res.string.live_unit)
    "ML" -> "ml"
    "MG" -> "mg"
    "MCG" -> "µg"
    else -> unit
}
