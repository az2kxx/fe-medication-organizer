package com.elcomp.medicationorganizer.features.profile.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.core.ui.AppErrorState
import com.elcomp.medicationorganizer.core.ui.AppSubmitButton
import com.elcomp.medicationorganizer.features.profile.data.AccessibilityPreferences
import com.elcomp.medicationorganizer.features.profile.data.ProfileResponse
import com.elcomp.medicationorganizer.resources.*
import org.jetbrains.compose.resources.stringResource

internal sealed interface AccountUiState {
    val preferences: AccessibilityPreferences

    data class Loading(override val preferences: AccessibilityPreferences = AccessibilityPreferences.Default) : AccountUiState
    data class Failed(override val preferences: AccessibilityPreferences) : AccountUiState

    data class Ready(
        val profile: ProfileResponse?,
        override val preferences: AccessibilityPreferences,
        val preferencesSaveFailed: Boolean = false,
    ) : AccountUiState
}

internal fun preferencesDraftSaver(current: AccessibilityPreferences) =
    listSaver<AccessibilityPreferences, Any>(
        save = { draft ->
            listOf(
                current.simplifiedMode, current.textScale, current.highContrast,
                draft.simplifiedMode, draft.textScale, draft.highContrast,
            )
        },
        restore = { saved ->
            // rememberSaveable inputs are reset on recomposition, but not checked on restoration.
            if (saved.size == 6 && saved[0] == current.simplifiedMode &&
                saved[1] == current.textScale && saved[2] == current.highContrast
            ) {
                AccessibilityPreferences(saved[3] as Boolean, saved[4] as Int, saved[5] as Boolean)
            } else current
        },
    )

@Composable
internal fun AccessibilitySettings(
    current: AccessibilityPreferences,
    scaleRange: IntRange,
    isSaving: Boolean,
    saveFailed: Boolean,
    onSave: suspend (AccessibilityPreferences) -> Boolean,
) {
    val saver = remember(current) { preferencesDraftSaver(current) }
    var draft by rememberSaveable(current, stateSaver = saver) { mutableStateOf(current) }
    var saved by remember { mutableStateOf(false) }

    fun update(value: AccessibilityPreferences) {
        draft = value
        saved = false
    }

    Text(
        stringResource(Res.string.preferences_title),
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
    )
    PreferenceSwitch(
        label = stringResource(Res.string.preferences_simplified),
        checked = draft.simplifiedMode,
        enabled = !isSaving,
        tag = "preferences-simplified",
        onChange = { update(draft.copy(simplifiedMode = it)) },
    )
    PreferenceSwitch(
        label = stringResource(Res.string.preferences_high_contrast),
        checked = draft.highContrast,
        enabled = !isSaving,
        tag = "preferences-high-contrast",
        onChange = { update(draft.copy(highContrast = it)) },
    )

    Text(
        stringResource(Res.string.preferences_text_scale, draft.textScale),
        style = MaterialTheme.typography.titleMedium,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (percent in scaleRange step 25) {
            FilterChip(
                selected = draft.textScale == percent,
                onClick = { update(draft.copy(textScale = percent)) },
                label = { Text(stringResource(Res.string.preferences_percent, percent)) },
                modifier = Modifier.heightIn(min = 56.dp).testTag("preferences-text-$percent"),
                enabled = !isSaving,
            )
        }
    }

    if (saveFailed) {
        AppErrorState(message = stringResource(Res.string.preferences_save_failed))
    }
    if (saved) {
        Text(
            stringResource(Res.string.preferences_saved),
            modifier = Modifier.testTag("preferences-saved").semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    AppSubmitButton(
        text = stringResource(Res.string.preferences_save),
        enabled = draft != current && !isSaving,
        isSaving = isSaving,
        onSubmit = { saved = onSave(draft) },
        modifier = Modifier.fillMaxWidth().testTag("preferences-save"),
    )
}

@Composable
private fun PreferenceSwitch(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    tag: String,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .testTag(tag),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}
