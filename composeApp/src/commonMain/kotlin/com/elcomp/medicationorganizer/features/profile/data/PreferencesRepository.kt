package com.elcomp.medicationorganizer.features.profile.data

import com.elcomp.medicationorganizer.core.network.ApiClient
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import kotlinx.serialization.Serializable

interface PreferencesRepository {
    suspend fun preferences(): AccessibilityPreferences
    suspend fun savePreferences(
        previous: AccessibilityPreferences,
        desired: AccessibilityPreferences,
    ): AccessibilityPreferences
}

internal class LivePreferencesRepository(private val api: ApiClient) : PreferencesRepository {
    override suspend fun preferences(): AccessibilityPreferences = api.forCurrentSession().loadOrCreate()

    override suspend fun savePreferences(
        previous: AccessibilityPreferences,
        desired: AccessibilityPreferences,
    ): AccessibilityPreferences {
        if (desired.textScale !in AccessibilityPreferences.LiveTextScales) throw ApiException(ApiError.INVALID_REQUEST)
        val account = api.forCurrentSession()
        val current = account.loadOrCreate()
        val target = current.applyingEdits(previous, desired)
        if (target == current) return current

        if (current.simplifiedMode != target.simplifiedMode) {
            account.setSwitch("simplified-mode", target.simplifiedMode)
        }
        if (current.textScale != target.textScale) {
            account.patch<UpdateTextScale, Unit>("$myPreferences/text-scale", UpdateTextScale(target.textScale))
        }
        if (current.highContrast != target.highContrast) {
            account.setSwitch("high-contrast", target.highContrast)
        }
        val saved = account.readPreferences()
        if (!saved.reflectsEdits(previous, desired)) throw ApiException(ApiError.CONFLICT)
        return saved
    }

    private suspend fun ApiClient.loadOrCreate(): AccessibilityPreferences {
        try {
            return readPreferences()
        } catch (error: ApiException) {
            if (error.statusCode != 404) throw error
        }

        return try {
            post<AccessibilityPreferences>("/api/preferences").checkedResponse()
        } catch (error: ApiException) {
            // A second client can create the row between our GET and POST. Spring
            // reports an existing row as 400; a competing insert can fail in the database.
            if (error.statusCode !in setOf(400, 409, 500)) throw error
            try {
                readPreferences()
            } catch (readError: ApiException) {
                if (readError.statusCode == 404) throw error
                throw readError
            }
        }
    }

    private suspend fun ApiClient.readPreferences(): AccessibilityPreferences =
        get<AccessibilityPreferences>(myPreferences).checkedResponse()

    private suspend fun ApiClient.setSwitch(name: String, enabled: Boolean) {
        if (enabled) patch("$myPreferences/$name") else delete("$myPreferences/$name")
    }

    private fun AccessibilityPreferences.checkedResponse(): AccessibilityPreferences {
        if (textScale !in AccessibilityPreferences.LiveTextScales) throw ApiException(ApiError.INVALID_RESPONSE)
        return this
    }
}

internal fun AccessibilityPreferences.reflectsEdits(
    original: AccessibilityPreferences,
    draft: AccessibilityPreferences,
): Boolean = this == applyingEdits(original, draft)

// A field the user did not edit keeps its latest value, including edits made on another device.
private fun AccessibilityPreferences.applyingEdits(
    original: AccessibilityPreferences,
    draft: AccessibilityPreferences,
) = AccessibilityPreferences(
    simplifiedMode = if (original.simplifiedMode != draft.simplifiedMode) draft.simplifiedMode else simplifiedMode,
    textScale = if (original.textScale != draft.textScale) draft.textScale else textScale,
    highContrast = if (original.highContrast != draft.highContrast) draft.highContrast else highContrast,
)

private const val myPreferences = "/api/preferences/me"

@Serializable
private data class UpdateTextScale(val textScale: Int)
