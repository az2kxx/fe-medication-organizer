package com.elcomp.medicationorganizer.features.organizers.presentation

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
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
import com.elcomp.medicationorganizer.features.organizers.data.dto.OrganizerModelSummary
import com.elcomp.medicationorganizer.features.organizers.data.dto.toSummary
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

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun LiveAssignmentForm(
    repository: OrganizerLayoutRepository,
    busy: Boolean,
    onCancel: () -> Unit,
    onSubmit: suspend (Long, String?) -> Unit,
) {
    var modelId by rememberSaveable { mutableStateOf<Long?>(null) }
    var summary by remember { mutableStateOf<OrganizerModelSummary?>(null) }
    var scanning by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }

    fun select(model: OrganizerModelSummary) {
        summary = model
        modelId = model.id
        scanning = false
    }

    fun backToList() {
        summary = null
        modelId = null
        scanning = false
    }

    val id = modelId
    BackHandler(enabled = scanning || id != null, onBack = ::backToList)
    when {
        id != null -> {
            // Restore by ID after recreation without saving the QR payload.
            LoadContent(repository, id, load = { summary ?: repository.model(id).toSummary() }) { model ->
                Text(
                    model.name,
                    modifier = Modifier.revealOnEnter().semantics { heading() }.testTag("live-selected-model"),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(stringResource(Res.string.organizer_product_code, model.productCode))
                LayoutSummary(model.daysCovered, model.compartmentsPerDay)
                if (model.active) {
                    val tooLong = name.trim().count { !it.isLowSurrogate() } > 255
                    AppTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = stringResource(Res.string.assignment_name_optional),
                        errorMessage = if (tooLong) stringResource(Res.string.live_name_too_long) else null,
                        enabled = !busy,
                        modifier = Modifier.testTag("live-assignment-name"),
                    )
                    AppSubmitButton(
                        text = stringResource(Res.string.live_assign_model),
                        enabled = !tooLong,
                        isSaving = busy,
                        onSubmit = { onSubmit(model.id, name) },
                        modifier = Modifier.fillMaxWidth().testTag("live-assignment-create"),
                    )
                } else {
                    Text(stringResource(Res.string.organizer_inactive), Modifier.testTag("live-model-inactive"))
                }
            }
            SecondaryButton(Res.string.organizer_change_model, "live-change-model", !busy, ::backToList)
        }
        scanning -> ScanStep(
            lookup = { repository.findByQrCode(it)?.toSummary() },
            onFound = ::select,
            onManual = ::backToList,
        )
        else -> {
            AppActionButton(
                text = stringResource(Res.string.organizer_scan_start),
                onClick = { scanning = true },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag("live-scan-qr"),
            )
            CatalogStep(
                load = { code ->
                    if (code == null) repository.catalog().filter { it.active }.map { it.toSummary() }
                    else listOfNotNull(repository.findByProductCode(code)?.toSummary())
                },
                query = query,
                onSearch = { query = it },
                onOpen = ::select,
            )
        }
    }
    SecondaryButton(Res.string.assignment_cancel, "live-assignment-cancel", onClick = onCancel)
}
