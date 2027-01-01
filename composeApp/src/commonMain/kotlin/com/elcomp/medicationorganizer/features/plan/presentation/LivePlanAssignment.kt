package com.elcomp.medicationorganizer.features.plan.presentation

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.core.ui.LoadContent
import com.elcomp.medicationorganizer.features.organizers.data.OrganizerLayoutRepository
import com.elcomp.medicationorganizer.features.organizers.data.UserOrganizer
import com.elcomp.medicationorganizer.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun LivePlanAssignment(
    layouts: OrganizerLayoutRepository,
    selectedId: Long?,
    select: (Long) -> Unit,
    content: @Composable (UserOrganizer) -> Unit,
) {
    LoadContent(load = { layouts.assignedOrganizers().filter { it.active } }) { items ->
        val selected = if (selectedId != null) items.singleOrNull { it.id == selectedId }
            else items.firstOrNull { it.isDefault } ?: items.firstOrNull()
        if (items.isEmpty()) {
            Text(stringResource(Res.string.layout_no_active_assignment), Modifier.testTag("live-plan-no-assignment"))
        } else {
            for (item in items) {
                val label = item.displayName?.takeIf { it.isNotBlank() }?.let {
                    stringResource(Res.string.layout_assignment_with_id, it, item.id)
                } ?: stringResource(Res.string.layout_assignment_number, item.id)
                FilterChip(
                    selected = item.id == selected?.id,
                    onClick = { select(item.id) },
                    label = { Text(label) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("plan-organizer-${item.id}"),
                )
            }
            if (selected == null) Text(stringResource(Res.string.layout_assignment_unavailable))
            else key(selected.id) { content(selected) }
        }
    }
}
