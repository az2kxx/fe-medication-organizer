package com.elcomp.medicationorganizer

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "pl-rPL-w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveLaunchTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun configuredLiveStartsAtLoginWithoutDemoAccess() {
        val intent = liveIntent().putExtra("api_base_url", "http://127.0.0.1:8080")
        ActivityScenario.launch<MainActivity>(intent).use {
            expectText("Tryb LIVE")
            compose.onNodeWithText("Wypróbuj demo").assertDoesNotExist()
            compose.onNodeWithTag("welcome-start").performScrollTo().performClick()
            compose.onNodeWithTag("auth-email").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("auth-password").performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun liveWithoutAnOriginDisplaysTheDemoFallbackWarning() {
        expectConfigurationWarning(liveIntent())
    }

    @Test
    fun liveWithAMockScenarioDisplaysTheDemoFallbackWarning() {
        val intent = liveIntent()
            .putExtra("api_base_url", "http://127.0.0.1:8080")
            .putExtra("mock_scenario", "OFFLINE")
        expectConfigurationWarning(intent)
    }

    private fun expectConfigurationWarning(intent: Intent) {
        ActivityScenario.launch<MainActivity>(intent).use {
            expectText("Nieprawidłowa konfiguracja. Uruchomiono tryb demo.")
            expectText("Tryb demo (MOCK)")
            compose.onNodeWithText("Tryb LIVE").assertDoesNotExist()
        }
    }

    private fun liveIntent(): Intent =
        Intent(ApplicationProvider.getApplicationContext<Context>(), MainActivity::class.java)
            .putExtra("api_mode", "LIVE")

    private fun expectText(text: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    }
}
