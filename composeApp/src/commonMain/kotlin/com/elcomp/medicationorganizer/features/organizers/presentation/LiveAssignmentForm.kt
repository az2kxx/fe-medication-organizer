package com.elcomp.medicationorganizer.features.organizers.presentation

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.elcomp.medicationorganizer.app.MutationRunner
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.ui.AppActionButton
import com.elcomp.medicationorganizer.core.ui.AppSubmitButton
import com.elcomp.medicationorganizer.core.ui.AppTextField
import com.elcomp.medicationorganizer.core.ui.LoadContent
import com.elcomp.medicationorganizer.features.organizers.data.OrganizerLayoutRepository
import com.elcomp.medicationorganizer.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Owned by the signed-in screen so leaving the picker cannot cancel a dispatched write. */
internal class LiveAssignmentChanges(private val mutations: MutationRunner) {
    var revision by mutableIntStateOf(0)
        private set
    var notice by mutableStateOf<StringResource?>(null)
        private set
    val busy: Boolean get() = mutations.busy

    fun clearNotice() {
        notice = null
    }

    suspend fun write(action: suspend () -> Unit) {
        if (busy) return
        mutations.run {
            notice = null
            try {
                action()
            } catch (failure: ApiException) {
                notice = when (failure.error) {
                    ApiError.NOT_FOUND, ApiError.INVALID_REQUEST, ApiError.CONFLICT -> Res.string.assignment_conflict
                    else -> Res.string.live_write_unconfirmed
                }
            } finally {
                // A lost response can follow a successful POST. Re-read before offering another write.
                revision++
            }
        }
    }
}

@Composable
internal fun LiveAssignmentNotice(message: StringResource) {
    Text(
        stringResource(message),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("live-assignment-notice"),
    )
}

@Composable
internal fun LiveAssignmentForm(
    repository: OrganizerLayoutRepository,
    busy: Boolean,
    onCancel: () -> Unit,
    onSubmit: suspend (Long, String?) -> Unit,
) {
    var modelId by rememberSaveable { mutableStateOf<Long?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    // The MySQL column has room for 255 Unicode characters; a supplementary character uses two Chars.
    val nameTooLong = name.trim().count { !it.isLowSurrogate() } > 255
    LoadContent(repository, load = { repository.catalog().filter { it.active } }) { models ->
        val selected = models.firstOrNull { it.id == modelId }
        if (models.isEmpty()) {
            Text(stringResource(Res.string.organizer_catalog_empty_message))
        } else if (selected == null) {
            Text(stringResource(Res.string.organizer_choose_model))
            models.forEach { model ->
                AppActionButton(
                    text = "${model.name} (${model.productCode})",
                    onClick = { modelId = model.id },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag("live-model-${model.id}"),
                )
            }
        } else {
            Text("${selected.name} (${selected.productCode})")
            AppTextField(
                value = name,
                onValueChange = { name = it },
                label = stringResource(Res.string.assignment_name_optional),
                errorMessage = if (nameTooLong) stringResource(Res.string.live_name_too_long) else null,
                enabled = !busy,
                modifier = Modifier.testTag("live-assignment-name"),
            )
            AppSubmitButton(
                text = stringResource(Res.string.live_assign_model),
                enabled = !nameTooLong,
                isSaving = busy,
                onSubmit = { onSubmit(selected.id, name) },
                modifier = Modifier.fillMaxWidth().testTag("live-assignment-create"),
            )
            AppActionButton(
                text = stringResource(Res.string.organizer_change_model),
                onClick = { modelId = null },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag("live-change-model"),
            )
        }
    }
    AppActionButton(
        text = stringResource(Res.string.assignment_cancel), onClick = onCancel,
        modifier = Modifier.fillMaxWidth().testTag("live-assignment-cancel"),
    )
}
