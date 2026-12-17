package com.elcomp.medicationorganizer.features.organizers.presentation

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.core.demo.DemoRepository
import com.elcomp.medicationorganizer.core.ui.AppActionButton
import com.elcomp.medicationorganizer.core.ui.LoadContent
import com.elcomp.medicationorganizer.features.organizers.data.OrganizerLayoutRepository
import com.elcomp.medicationorganizer.features.organizers.data.UserOrganizer
import com.elcomp.medicationorganizer.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun LiveOrganizerPicker(
    repository: OrganizerLayoutRepository,
    selectedId: Long?,
    onSelect: (Long) -> Unit,
    onOpen: (Long) -> Unit,
) {
    LoadContent(repository, load = { repository.assignedOrganizers().filter { it.active } }) { active ->
        val selected = active.firstOrNull { it.id == selectedId } ?: active.firstOrNull { it.isDefault } ?: active.firstOrNull()
        if (selected == null) {
            Text(stringResource(Res.string.layout_no_active_assignment))
        } else {
            val labels = active.map { item ->
                item.displayName?.takeIf { it.isNotBlank() }
                    ?: stringResource(Res.string.layout_assignment_number, item.id)
            }
            val counts = labels.groupingBy { it }.eachCount()
            active.forEachIndexed { index, item ->
                val name = labels[index]
                val label = if (counts.getValue(name) > 1) {
                    stringResource(Res.string.layout_assignment_with_id, name, item.id)
                } else name
                FilterChip(
                    selected = item.id == selected.id,
                    onClick = { onSelect(item.id) },
                    label = { Text(label) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("live-assignment-${item.id}"),
                )
            }
            AppActionButton(
                text = stringResource(Res.string.organizer_open_layout),
                onClick = { onOpen(selected.id) },
                modifier = Modifier.fillMaxWidth().testTag("organizer-open-layout"),
            )
        }
    }
}

@Composable
internal fun LiveAssignedLayout(repository: OrganizerLayoutRepository, assignmentId: Long?) {
    LoadContent(repository, assignmentId, load = {
        repository.assignedOrganizers().firstOrNull { it.id == assignmentId && it.active }
    }) { selected ->
        if (selected == null) Text(stringResource(Res.string.layout_assignment_unavailable))
        else AssignedOrganizerLayout(repository, null, selected, 0L)
    }
}

@Composable
internal fun AssignedOrganizerLayout(
    repository: OrganizerLayoutRepository,
    demo: DemoRepository?,
    assignment: UserOrganizer,
    revision: Long,
) {
    key(repository, assignment.id, assignment.organizerModelId) {
        LoadContent(load = { repository.model(assignment.organizerModelId) }) { model ->
            DigitalOrganizerContent(demo, model, assignment, revision)
        }
    }
}
