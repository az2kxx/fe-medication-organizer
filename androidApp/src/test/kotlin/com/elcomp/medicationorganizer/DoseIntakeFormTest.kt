package com.elcomp.medicationorganizer

import androidx.activity.compose.setContent
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.elcomp.medicationorganizer.core.demo.CompartmentStatus
import com.elcomp.medicationorganizer.core.demo.DEMO_DATE
import com.elcomp.medicationorganizer.core.demo.DemoRepository
import com.elcomp.medicationorganizer.core.demo.DoseOccurrence
import com.elcomp.medicationorganizer.core.demo.DoseStatus
import com.elcomp.medicationorganizer.core.demo.IntakeStatus
import com.elcomp.medicationorganizer.core.demo.RecordIntake
import com.elcomp.medicationorganizer.core.demo.ReplaceSchedule
import com.elcomp.medicationorganizer.core.demo.ScheduleTime
import com.elcomp.medicationorganizer.core.demo.StartPreparation
import com.elcomp.medicationorganizer.core.demo.TimeOfDay
import com.elcomp.medicationorganizer.core.demo.UpdateCompartment
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.features.auth.data.dto.LoginRequest
import com.elcomp.medicationorganizer.features.intake.presentation.DoseIntakeContent
import java.time.LocalDateTime
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
class DoseIntakeFormTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun skippingOneOfTwoDosesInTheSamePreparedCompartmentUpdatesOnlyThatDoseAndItsHistory() = withDemo { demo ->
        val (first, second) = runBlocking {
            val medication = demo.dailyPlan().single().medicationId
            demo.replaceSchedule(
                medication,
                ReplaceSchedule(
                    DEMO_DATE, setOf(1),
                    listOf(ScheduleTime("08:00", TimeOfDay.MORNING), ScheduleTime("09:15", TimeOfDay.MORNING)),
                ),
            )
            val doses = demo.dailyPlan()
            val first = doses.single { it.scheduledTime == "08:00" }
            val second = doses.single { it.scheduledTime == "09:15" }
            val compartmentId = requireNotNull(first.compartmentDefinitionId)
            assertEquals(compartmentId, second.compartmentDefinitionId)
            val preparation = demo.startPreparation(StartPreparation(DEMO_DATE, DEMO_DATE))
            demo.markCompartment(preparation.id, compartmentId, UpdateCompartment(CompartmentStatus.PREPARED))
            assertTrue(demo.intakeHistory().isEmpty())
            first to second
        }
        var closed = false
        mount(demo, second) { closed = true }
        composeRule.onNodeWithTag("intake-submit").assertIsNotEnabled()
        click("intake-skipped")
        composeRule.onNodeWithTag("intake-skipped").assertIsSelected()
        replace("intake-date", DEMO_DATE)
        replace("intake-time", "09:24")
        replace("intake-note", "Na prośbę pacjenta")
        click("intake-submit")
        waitFor(hasTestTag("intake-result") and hasText("Zgłoszono pominięcie"))
        composeRule.onNodeWithTag("intake-submit").assertDoesNotExist()

        runBlocking {
            val expected = mapOf(first.id to DoseStatus.PENDING, second.id to DoseStatus.SKIPPED)
            assertEquals(expected, demo.dailyPlan().associate { it.id to it.status })
            assertEquals(expected, demo.weeklyPlan().associate { it.id to it.status })
            val record = demo.intakeHistory().single()
            assertEquals(second.id, record.doseOccurrenceId)
            assertEquals(IntakeStatus.SKIPPED, record.status)
            assertEquals("Na prośbę pacjenta", record.note)
            val reported = LocalDateTime.parse("${DEMO_DATE}T09:24")
                .atZone(TimeZone.getDefault().toZoneId()).toInstant()
            assertEquals(reported.toString(), record.occurredAt.toString())
            val compartment = demo.currentPreparation().compartments
                .single { it.compartmentDefinitionId == second.compartmentDefinitionId }
            assertEquals(CompartmentStatus.PREPARED, compartment.status)
        }
        click("intake-close")
        composeRule.runOnIdle { assertTrue(closed) }
    }

    @Test
    fun stalePendingFormShowsTheServerStatusAfterAConflictAndKeepsTheOriginalRecord() = withDemo { demo ->
        val dose = runBlocking { demo.dailyPlan().single() }
        mount(demo, dose)
        click("intake-taken")
        val existing = runBlocking {
            demo.recordIntake(dose.id, RecordIntake(IntakeStatus.SKIPPED, note = "Wcześniejsze zgłoszenie"))
        }
        click("intake-submit")
        val conflictResult = hasText("aktualny status dawki", substring = true) and hasText("Zgłoszono pominięcie")
        waitFor(hasTestTag("intake-result") and conflictResult)
        composeRule.onNodeWithTag("intake-submit").assertDoesNotExist()
        composeRule.onNodeWithTag("intake-retry").assertDoesNotExist()
        runBlocking {
            assertEquals(listOf(existing), demo.intakeHistory())
            assertEquals(DoseStatus.SKIPPED, demo.dailyPlan().single().status)
        }
    }

    private fun withDemo(test: (DemoRepository) -> Unit) {
        val services = AppServices.create()
        try {
            runBlocking { services.signIn(LoginRequest("alex@example.com", "example-password")) }
            test(requireNotNull(services.demo))
        } finally {
            composeRule.activityRule.scenario.onActivity { it.setContent {} }
            services.close()
        }
    }

    private fun mount(demo: DemoRepository, dose: DoseOccurrence, onClose: () -> Unit = {}) {
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.setContent { DoseIntakeContent(demo, dose, onClose) }
        }
        waitFor(hasTestTag("intake-form"))
    }

    private fun click(tag: String) = composeRule.onNodeWithTag(tag).performScrollTo().performClick()

    private fun replace(tag: String, value: String) =
        composeRule.onNodeWithTag(tag).performScrollTo().performTextReplacement(value)

    private fun waitFor(matcher: SemanticsMatcher) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }
}
