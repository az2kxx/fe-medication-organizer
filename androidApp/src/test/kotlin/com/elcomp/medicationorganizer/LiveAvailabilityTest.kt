package com.elcomp.medicationorganizer

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.elcomp.medicationorganizer.app.App
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.core.session.SessionTokenStore
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "pl-rPL-w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveAvailabilityTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun unavailableLiveFeaturesDoNotReportEmptyUserData() {
        val origin = "http://127.0.0.1:1"
        val store = object : SessionTokenStore {
            override suspend fun read() =
                """{"origin":"$origin","token":"fixture","expiresAt":"${Clock.System.now() + 1.hours}"}""".encodeToByteArray()
            override suspend fun write(bytes: ByteArray) = Unit
            override suspend fun clear() = Unit
        }
        val services = AppServices.create(ApiSettings.Live(origin), sessionStore = store)
        try {
            compose.activityRule.scenario.onActivity { it.setContent { App(services, false) } }
            compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("tab-medications")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("tab-medications").performClick()
            compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("medications-load-error")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("medications-load-error").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Brak leków na liście").assertDoesNotExist()

            compose.onNodeWithTag("tab-organizer").performClick()
            compose.onNodeWithTag("organizer-open-preparation").assertDoesNotExist()
            compose.onNodeWithText("Przygotowanie kasetki jest obecnie niedostępne w trybie LIVE.").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Brak rozpoczętego przygotowania").assertDoesNotExist()
        } finally {
            compose.activityRule.scenario.onActivity { it.setContent {} }
            services.close()
        }
    }
}
