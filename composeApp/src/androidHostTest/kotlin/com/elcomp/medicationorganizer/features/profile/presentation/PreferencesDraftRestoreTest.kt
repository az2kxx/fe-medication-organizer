package com.elcomp.medicationorganizer.features.profile.presentation

import androidx.compose.runtime.saveable.SaverScope
import com.elcomp.medicationorganizer.features.profile.data.AccessibilityPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class PreferencesDraftRestoreTest {
    @Test
    fun restoredDraftCanOnlyReplaceTheServerValuesItWasEditedAgainst() {
        val original = AccessibilityPreferences.Default
        val draft = original.copy(highContrast = true)
        val saver = preferencesDraftSaver(original)
        val saved = assertNotNull(with(saver) { SaverScope { true }.save(draft) })

        assertEquals(draft, preferencesDraftSaver(original).restore(saved))

        val remote = original.copy(textScale = 250)
        assertEquals(remote, preferencesDraftSaver(remote).restore(saved))
        // Earlier builds saved only the three draft fields, with no baseline to verify.
        assertEquals(remote, preferencesDraftSaver(remote).restore(arrayListOf(false, 100, true)))
    }
}
