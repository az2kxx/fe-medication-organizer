package com.elcomp.medicationorganizer.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.features.organizers.data.UserOrganizer
import com.elcomp.medicationorganizer.features.organizers.presentation.OrganizerAssignmentList
import com.elcomp.medicationorganizer.features.organizers.presentation.assignmentName
import com.elcomp.medicationorganizer.resources.Res
import com.elcomp.medicationorganizer.resources.assignment_selected_for_plan
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PlanOrganizerPicker(
    selected: UserOrganizer,
    assignments: OrganizerAssignmentList.Ready,
    onSelect: (UserOrganizer) -> Unit,
) {
    val active = assignments.items.filter { it.active }
    val label = stringResource(
        Res.string.assignment_selected_for_plan,
        assignmentName(selected, assignments.models[selected.organizerModelId]?.name),
    )
    if (active.size < 2) {
        Text(label)
        return
    }
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("plan-organizer"),
        ) {
            Text(label)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            active.forEach { item ->
                DropdownMenuItem(
                    text = { Text(assignmentName(item, assignments.models[item.organizerModelId]?.name)) },
                    onClick = {
                        expanded = false
                        onSelect(item)
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("plan-organizer-${item.id}"),
                )
            }
        }
    }
}
