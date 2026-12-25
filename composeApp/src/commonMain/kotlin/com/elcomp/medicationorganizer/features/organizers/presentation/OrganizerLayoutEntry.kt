package com.elcomp.medicationorganizer.features.organizers.presentation

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.core.demo.DemoRepository
import com.elcomp.medicationorganizer.features.plan.data.PlanRepository
import com.elcomp.medicationorganizer.core.ui.AppActionButton
import com.elcomp.medicationorganizer.core.ui.AppLoadingState
import com.elcomp.medicationorganizer.core.ui.AppSubmitButton
import com.elcomp.medicationorganizer.core.ui.LoadContent
import com.elcomp.medicationorganizer.features.organizers.data.OrganizerLayoutRepository
import com.elcomp.medicationorganizer.features.organizers.data.UserOrganizer
import com.elcomp.medicationorganizer.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
@OptIn(ExperimentalComposeUiApi::class)
internal fun LiveOrganizerPicker(
    repository: OrganizerLayoutRepository,
    changes: LiveAssignmentChanges,
    selectedId: Long?,
    onSelect: (Long) -> Unit,
    onOpen: (Long) -> Unit,
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = adding) { adding = false }
    changes.notice?.let { message -> LiveAssignmentNotice(message) }
    if (adding) {
        LiveAssignmentForm(
            repository = repository,
            busy = changes.busy,
            onCancel = { adding = false },
            onSubmit = { model, name ->
                adding = false
                changes.write {
                    val created = repository.assign(model, name)
                    onSelect(created.id)
                }
            },
        )
        return
    }
    if (changes.busy) {
        AppLoadingState(message = stringResource(Res.string.component_saving))
        return
    }
    key(repository, changes.revision) {
        LoadContent(load = { repository.assignedOrganizers().filter { it.active } }) { active ->
            LiveAssignmentList(
                active, selectedId, onSelect, onOpen,
                onAdd = {
                    changes.clearNotice()
                    adding = true
                },
                onChangeDefault = { item -> changes.write { repository.setDefault(item.id, !item.isDefault) } },
            )
        }
    }
}

@Composable
private fun LiveAssignmentList(
    active: List<UserOrganizer>,
    selectedId: Long?,
    onSelect: (Long) -> Unit,
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
    onChangeDefault: suspend (UserOrganizer) -> Unit,
) {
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
                label = { Text(if (item.isDefault) stringResource(Res.string.live_default_label, label) else label) },
                modifier = Modifier.heightIn(min = 48.dp).testTag("live-assignment-${item.id}"),
            )
        }
        AppActionButton(
            text = stringResource(Res.string.organizer_open_layout),
            onClick = { onOpen(selected.id) },
            modifier = Modifier.fillMaxWidth().testTag("organizer-open-layout"),
        )
        AppSubmitButton(
            text = stringResource(if (selected.isDefault) Res.string.live_clear_default else Res.string.assignment_make_default),
            onSubmit = { onChangeDefault(selected) },
            modifier = Modifier.fillMaxWidth().testTag("live-default-toggle"),
        )
    }
    AppActionButton(
        text = stringResource(Res.string.assignment_add),
        onClick = onAdd,
        modifier = Modifier.fillMaxWidth().testTag("live-assignment-add"),
    )
}

@Composable
internal fun LiveAssignedLayout(repository: OrganizerLayoutRepository, plans: PlanRepository, assignmentId: Long?) {
    LoadContent(repository, assignmentId, load = {
        repository.assignedOrganizers().firstOrNull { it.id == assignmentId && it.active }
    }) { selected ->
        if (selected == null) Text(stringResource(Res.string.layout_assignment_unavailable))
        else AssignedOrganizerLayout(repository, plans, null, selected, 0L)
    }
}

@Composable
internal fun AssignedOrganizerLayout(
    repository: OrganizerLayoutRepository,
    plans: PlanRepository,
    demo: DemoRepository?,
    assignment: UserOrganizer,
    revision: Long,
) {
    key(repository, assignment.id, assignment.organizerModelId) {
        LoadContent(load = { repository.model(assignment.organizerModelId) }) { model ->
            DigitalOrganizerContent(plans, demo, model, assignment, revision)
        }
    }
}
