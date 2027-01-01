package com.elcomp.medicationorganizer

import androidx.activity.compose.setContent
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.elcomp.medicationorganizer.app.App
import com.elcomp.medicationorganizer.core.demo.CompartmentStatus
import com.elcomp.medicationorganizer.core.demo.CreateMedication
import com.elcomp.medicationorganizer.core.demo.PreparationStatus
import com.elcomp.medicationorganizer.core.demo.ReplaceSchedule
import com.elcomp.medicationorganizer.core.demo.ScheduleTime
import com.elcomp.medicationorganizer.core.demo.StartPreparation
import com.elcomp.medicationorganizer.core.demo.TimeOfDay
import com.elcomp.medicationorganizer.core.demo.UpdateCompartment
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "pl-rPL-w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreparationWizardTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val today = LocalDate.now().toString()
    private val weekEnd = LocalDate.now().plusDays(6).toString()

    @Test
    fun everyCompartmentIsCheckedInOrderAndTheOrganizerBecomesReadyWithoutRecordingIntake() = withApp { services ->
        openPreparation()
        startAndCheckAllCompartments()
        waitFor("wizard-summary-title")
        clickWhenEnabled("wizard-complete")

        waitFor("wizard-done")
        waitFor("wizard-completed-at")
        val demo = requireNotNull(services.demo)
        val session = runBlocking { demo.currentPreparation(1) }
        assertEquals(PreparationStatus.READY, session.status)
        assertNotNull(session.completedAt)
        assertEquals(1, session.compartments.count { it.status == CompartmentStatus.PREPARED })
        assertTrue("Preparation must not record intake", runBlocking { demo.intakeHistory(today, weekEnd) }.isEmpty())

        composeRule.onNodeWithTag("wizard-close").performScrollTo().performClick()
        waitFor("preparation-ready")
        waitFor("preparation-start")
    }

    @Test
    fun resumeOpensFirstUncheckedCompartmentAndThenSummaryWhenAllAreChecked() = withApp {
        openPreparation()
        click("preparation-start")
        click("wizard-mark")
        waitFor("wizard-step-2")
        click("wizard-next")
        click("wizard-mark")
        waitFor("wizard-step-4")
        click("wizard-close")
        click("preparation-resume")
        waitFor("wizard-step-2")
        click("wizard-mark")
        waitFor("wizard-step-3")
        click("wizard-next")
        for (index in 4..14) {
            waitFor("wizard-step-$index")
            click("wizard-mark")
        }
        waitFor("wizard-summary-title")
        click("wizard-close")
        click("preparation-resume")
        waitFor("wizard-summary-title")
        composeRule.onNodeWithTag("wizard-progress").assertTextEquals("Sprawdzono 14 z 14 przegródek")
    }

    private fun click(tag: String) {
        waitFor(tag)
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()
    }

    @Test
    fun resumingRestoresTheSavedChecksAndCompletionStaysBlockedWhileAnyIsUnchecked() = withApp { services ->
        val demo = requireNotNull(services.demo)
        runBlocking {
            val session = demo.startPreparation(StartPreparation(today, weekEnd), 1)
            // Compartment definitions 2 and 4 are Monday and Tuesday evening: empty in the demo plan.
            demo.markCompartment(session.id, 2, UpdateCompartment(CompartmentStatus.INTENTIONALLY_EMPTY))
            demo.markCompartment(session.id, 4, UpdateCompartment(CompartmentStatus.INTENTIONALLY_EMPTY))
        }

        openPreparation()
        waitFor("preparation-resume")
        composeRule.onNodeWithTag("preparation-resume").performScrollTo().performClick()

        waitFor("wizard-progress")
        composeRule.onNodeWithTag("wizard-progress").assertTextEquals("Sprawdzono 2 z 14 przegródek")
        composeRule.onNodeWithTag("wizard-summary").performScrollTo().performClick()
        waitFor("wizard-missing")
        composeRule.onNodeWithTag("wizard-missing").assertTextEquals("Do sprawdzenia zostało przegródek: 12.")
        composeRule.onNodeWithTag("wizard-complete").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("wizard-summary-2").assertTextEquals("Pon. wieczór: celowo pusta")
    }

    @Test
    fun aPlanChangeAfterTheChecksIsRejectedByTheServerAndTheSessionStaysInProgress() = withApp { services ->
        openPreparation()
        startAndCheckAllCompartments()
        waitFor("wizard-complete")

        // Another device adds an evening dose, so a compartment confirmed empty now has planned contents.
        val demo = requireNotNull(services.demo)
        runBlocking {
            val added = demo.createMedication(CreateMedication("Lek wieczorny", JsonPrimitive(1), "TABLET", startDate = today))
            demo.replaceSchedule(
                added.id,
                ReplaceSchedule(today, (1..7).toSet(), listOf(ScheduleTime("20:00", TimeOfDay.EVENING))),
            )
        }
        clickWhenEnabled("wizard-complete")

        waitFor("wizard-notice")
        composeRule.onNodeWithTag("wizard-notice")
            .assertTextEquals("Nie wszystkie przegródki zgadzają się z aktualnym planem. Sprawdź oznaczone jako niesprawdzone.")
        assertEquals(PreparationStatus.IN_PROGRESS, runBlocking { demo.currentPreparation(1) }.status)
    }

    private fun withApp(test: (AppServices) -> Unit) {
        val services = AppServices.create(ApiSettings.Mock())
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
        // The action exists while the selected assignment is still loading.
        clickWhenEnabled("organizer-open-preparation")
        waitFor("preparation-assignment-1")
    }

    private fun startAndCheckAllCompartments() {
        clickWhenEnabled("preparation-start")
        // A confirmed start must open the wizard directly, even when the session refreshes first.
        waitForNode(hasTestTag("wizard-step-1") or hasTestTag("preparation-resume"))
        composeRule.onNodeWithTag("preparation-resume").assertDoesNotExist()
        // The demo model has stable physical IDs 1..14. Progress can update before the next step opens.
        for (checked in 1..14) {
            waitFor("wizard-step-$checked")
            clickWhenEnabled("wizard-mark")
            waitForNode(hasTestTag("wizard-progress") and hasText("Sprawdzono $checked z 14 przegródek"))
        }
    }

    private fun clickWhenEnabled(tag: String) {
        val action = hasTestTag(tag) and isEnabled()
        waitForNode(action)
        composeRule.onNode(action).performScrollTo().assertIsDisplayed().performClick()
    }

    private fun waitFor(tag: String) = waitForNode(hasTestTag(tag))

    private fun waitForNode(matcher: SemanticsMatcher) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }
}
