package com.elcomp.medicationorganizer

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.elcomp.medicationorganizer.app.App
import com.elcomp.medicationorganizer.core.demo.PreparationStatus
import com.elcomp.medicationorganizer.core.demo.StartPreparation
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.core.network.MockScenario
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "pl-rPL-w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreparationStartTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val today = LocalDate.now().toString()
    private val weekEnd = LocalDate.now().plusDays(6).toString()

    @Test
    fun startingForTheSelectedOrganizerCoversItsModelPeriodAndShowsTheProgress() = withApp { services ->
        openPreparation()
        waitFor("preparation-start")
        composeRule.onNodeWithTag("preparation-period").performScrollTo()
            .assertTextEquals("Okres: $today – $weekEnd")

        composeRule.onNodeWithTag("preparation-start").performScrollTo().performClick()

        // A confirmed start continues straight into the compartment wizard (FE-17).
        waitFor("wizard-progress")
        composeRule.onNodeWithTag("wizard-progress").assertTextEquals("Sprawdzono 0 z 14 przegródek")
        composeRule.onNodeWithTag("preparation-start").assertDoesNotExist()
        val session = runBlocking { requireNotNull(services.demo).currentPreparation(1) }
        assertEquals(1L, session.userOrganizerId)
        assertEquals(today to weekEnd, session.periodStart to session.periodEnd)
        assertEquals(PreparationStatus.IN_PROGRESS, session.status)
    }

    @Test
    fun aSessionInProgressIsOfferedForResumingInsteadOfANewStart() = withApp { services ->
        runBlocking { requireNotNull(services.demo).startPreparation(StartPreparation(today, weekEnd), 1) }

        openPreparation()

        waitFor("preparation-in-progress")
        composeRule.onNodeWithTag("preparation-start").assertDoesNotExist()
    }

    @Test
    fun aSessionStartedWhileTheFormIsOpenReplacesTheFormWithoutASecondSession() = withApp { services ->
        openPreparation()
        waitFor("preparation-start")

        // The MOCK publishes a data revision after the write, so the open screen re-reads the account.
        val other = runBlocking { requireNotNull(services.demo).startPreparation(StartPreparation(today, weekEnd), 1) }

        waitFor("preparation-in-progress")
        composeRule.onNodeWithTag("preparation-start").assertDoesNotExist()
        assertEquals(other.id, runBlocking { requireNotNull(services.demo).currentPreparation(1) }.id)
    }

    @Test
    fun aPeriodWithoutPlannedDosesExplainsWhyItCannotStart() = withApp(MockScenario.EMPTY) {
        openPreparation()

        waitFor("preparation-no-doses")
        composeRule.onNodeWithText("Brak dawek w tym okresie").assertExists()
        composeRule.onNodeWithTag("preparation-start").assertDoesNotExist()
    }

    @Test
    fun aStartDateInThePastIsRejectedBeforeAnyRequest() = withApp {
        openPreparation()
        waitFor("preparation-start")

        composeRule.onNodeWithTag("preparation-start-date").performScrollTo()
            .performTextReplacement(LocalDate.now().minusDays(1).toString())

        composeRule.onNodeWithText("Przygotowanie może zacząć się najwcześniej dziś.").assertExists()
        composeRule.onNodeWithTag("preparation-start").assertDoesNotExist()
        composeRule.onNodeWithTag("preparation-start-tomorrow").performScrollTo().performClick()
        waitFor("preparation-start")
    }

    private fun withApp(scenario: MockScenario = MockScenario.NORMAL, test: (AppServices) -> Unit) {
        val services = AppServices.create(ApiSettings.Mock(scenario))
        try {
            composeRule.activityRule.scenario.onActivity { it.setContent { App(services, false) } }
            waitFor("welcome-start")
            composeRule.onNodeWithTag("welcome-start").performScrollTo().performClick()
            waitFor("tab-organizer")
            test(services)
        } finally {
            composeRule.activityRule.scenario.onActivity { it.setContent {} }
            services.close()
        }
    }

    private fun openPreparation() {
        composeRule.onNodeWithTag("tab-organizer").performClick()
        waitFor("organizer-open-preparation")
        composeRule.onNodeWithTag("organizer-open-preparation").performScrollTo().performClick()
        waitFor("preparation-assignment-1")
    }

    private fun waitFor(tag: String) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }
}
