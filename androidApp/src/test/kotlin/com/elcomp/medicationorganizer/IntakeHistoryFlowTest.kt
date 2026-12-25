package com.elcomp.medicationorganizer

import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.app.App
import com.elcomp.medicationorganizer.core.demo.DEMO_DATE
import com.elcomp.medicationorganizer.core.demo.DemoRepository
import com.elcomp.medicationorganizer.core.demo.IntakeStatus
import com.elcomp.medicationorganizer.core.demo.RecordIntake
import com.elcomp.medicationorganizer.core.demo.ReplaceSchedule
import com.elcomp.medicationorganizer.core.demo.ScheduleTime
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.core.network.MockScenario
import com.elcomp.medicationorganizer.core.time.currentLocalDate
import com.elcomp.medicationorganizer.core.time.shiftDate
import com.elcomp.medicationorganizer.features.auth.data.dto.LoginRequest
import com.elcomp.medicationorganizer.features.history.presentation.IntakeHistoryContent
import kotlin.time.Instant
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
class IntakeHistoryFlowTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun historyDistinguishesUnreportedDosesAndRefreshesAnOpenRangeAfterAnIntakeWrite() = withDemo { demo ->
        val (morning, evening) = runBlocking {
            val medicationId = demo.dailyPlan().single().medicationId
            demo.replaceSchedule(
                medicationId,
                ReplaceSchedule(DEMO_DATE, setOf(1), listOf(ScheduleTime("08:00"), ScheduleTime("20:00"))),
            )
            val doses = demo.dailyPlan().sortedBy { it.scheduledTime }
            demo.recordIntake(doses.last().id, RecordIntake(IntakeStatus.SKIPPED, note = "Notatka demonstracyjna"))
            doses
        }

        openHistory()
        editRange(DEMO_DATE, DEMO_DATE)
        click("history-apply")
        waitFor(hasTestTag("history-status-${evening.id}") and hasText("Zgłoszono pominięcie", substring = true))
        waitFor(hasText("Notatka demonstracyjna", substring = true))
        node("history-occurred-${evening.id}").assertDoesNotExist()
        node("history-status-${morning.id}").assert(hasText("Oczekuje", substring = true))
        node("history-no-report-${morning.id}").assertExists()
        node("history-recorded-${morning.id}").assertDoesNotExist()
        assertEquals(1, runBlocking { demo.intakeHistory().size })

        val occurredAt = Instant.parse("${DEMO_DATE}T08:01:02Z")
        runBlocking { demo.recordIntake(morning.id, RecordIntake(IntakeStatus.TAKEN, occurredAt)) }

        waitFor(hasTestTag("history-status-${morning.id}") and hasText("Zgłoszono przyjęcie", substring = true))
        node("history-occurred-${morning.id}").assert(hasText("08:01:02 UTC", substring = true))
        node("history-recorded-${morning.id}").assertExists()
        node("history-no-report-${morning.id}").assertDoesNotExist()
        node("history-status-${evening.id}").assert(hasText("Zgłoszono pominięcie", substring = true))
    }

    @Test
    fun onlyAValidRangeReplacesTheAppliedPeriodAndItsRows() = withDemo { demo ->
        val dose = runBlocking { demo.dailyPlan().single() }
        openHistory()
        val today = currentLocalDate()
        node("history-range").assert(hasText(shiftDate(today, -6), substring = true) and hasText(today, substring = true))
        editRange(DEMO_DATE, DEMO_DATE)
        click("history-apply")
        waitFor(hasTestTag("history-dose-${dose.id}"))

        editRange("2026-02-30", "2026-03-01")
        click("history-apply")
        val announcement = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        waitFor(announcement and hasText("datę początkową", substring = true))

        replace("history-from", "2026-03-02")
        click("history-apply")
        waitFor(announcement and hasText("wcześniejsza", substring = true))
        composeRule.onNodeWithText("Anuluj").performScrollTo().performClick()
        waitFor(hasTestTag("history-dose-${dose.id}"))
        node("history-range").assert(hasText(DEMO_DATE, substring = true))

        editRange("2026-03-01", "2026-03-01")
        click("history-apply")
        waitFor(hasTestTag("history-empty"))
        node("history-range").assert(hasText("2026-03-01", substring = true))
        node("history-dose-${dose.id}").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "pl-rPL-w320dp-h470dp", fontScale = 2f)
    fun invalidDatesExposeOnlyTheRelevantFieldErrorAndAllowCorrectionAtLargeText() = withDemo {
        openHistory()
        composeRule.onNodeWithTag("tab-history")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .assert(hasText("Historia")).assertIsSelected().assertHasClickAction()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        node("history-range").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        editRange("2026-02-30", "2026-02-31")
        click("history-apply")
        val from = SemanticsMatcher.expectValue(
            SemanticsProperties.Error, "Wpisz istniejącą datę początkową w formacie RRRR-MM-DD.",
        )
        val to = SemanticsMatcher.expectValue(
            SemanticsProperties.Error, "Wpisz istniejącą datę końcową w formacie RRRR-MM-DD.",
        )
        val valid = SemanticsMatcher.keyNotDefined(SemanticsProperties.Error)
        composeRule.onNodeWithTag("history-from").performScrollTo().assertIsDisplayed().assert(from)
        replace("history-from", DEMO_DATE)
        composeRule.onNodeWithTag("history-from").assert(valid)
        composeRule.onNodeWithTag("history-to").performScrollTo().assertIsDisplayed().assert(to)
        replace("history-to", DEMO_DATE)
        composeRule.onNodeWithTag("history-to").assert(valid)
        composeRule.onNodeWithTag("history-apply").performScrollTo().assertIsDisplayed()
            .assert(hasText("Pokaż historię")).assertHeightIsAtLeast(48.dp).assertHasClickAction().performClick()
        waitFor(hasTestTag("history-range") and hasText(DEMO_DATE, substring = true))
    }

    @Test
    fun aLongRangeExpandsInBatchesAndOnlyChangingTheDateRangeResetsTheBatch() = withDemo { demo ->
        val doses = runBlocking {
            val medicationId = demo.dailyPlan().single().medicationId
            val times = (0 until 26).map { minute -> ScheduleTime("08:${minute.toString().padStart(2, '0')}") }
            demo.replaceSchedule(medicationId, ReplaceSchedule(DEMO_DATE, setOf(1), times))
            demo.dailyPlan().sortedByDescending { it.scheduledTime }
        }
        val earliest = doses.last()
        openHistory()
        editRange(shiftDate(DEMO_DATE, -6), DEMO_DATE)
        click("history-apply")
        waitFor(hasTestTag("history-show-more"))
        node("history-dose-${doses[23].id}").assertExists()
        node("history-dose-${doses[24].id}").assertDoesNotExist()
        click("history-show-more")
        waitFor(hasTestTag("history-dose-${earliest.id}"))
        node("history-show-more").assertDoesNotExist()

        runBlocking { demo.recordIntake(earliest.id, RecordIntake(IntakeStatus.TAKEN)) }
        waitFor(hasTestTag("history-status-${earliest.id}") and hasText("Zgłoszono przyjęcie", substring = true))

        editRange(DEMO_DATE, DEMO_DATE)
        click("history-apply")
        waitFor(hasTestTag("history-show-more"))
        node("history-dose-${earliest.id}").assertDoesNotExist()
    }

    @Test
    fun failedHistoryReadCanBeRetriedWhenTheRepositoryBecomesAvailable() {
        val services = AppServices.create(ApiSettings.Mock(MockScenario.EMPTY))
        try {
            composeRule.activityRule.scenario.onActivity { activity ->
                activity.setContent { IntakeHistoryContent(requireNotNull(services.demo), revision = 0L) }
            }
            waitFor(hasText("Spróbuj ponownie"))
            runBlocking { services.signIn(LoginRequest("alex@example.com", "example-password")) }

            composeRule.onNodeWithText("Spróbuj ponownie").performClick()

            waitFor(hasTestTag("history-empty"))
            composeRule.onNodeWithText("Spróbuj ponownie").assertDoesNotExist()
        } finally {
            composeRule.activityRule.scenario.onActivity { it.setContent {} }
            services.close()
        }
    }

    private fun withDemo(test: (DemoRepository) -> Unit) {
        val services = AppServices.create()
        try {
            composeRule.activityRule.scenario.onActivity { it.setContent { App(services, false) } }
            waitFor(hasTestTag("welcome-start"))
            click("welcome-start")
            waitFor(hasTestTag("screen-today"))
            test(requireNotNull(services.demo))
        } finally {
            composeRule.activityRule.scenario.onActivity { it.setContent {} }
            services.close()
        }
    }

    private fun openHistory() {
        composeRule.onNodeWithTag("tab-history").performClick()
        waitFor(hasTestTag("history-edit-range"))
    }

    private fun editRange(from: String, to: String) {
        click("history-edit-range")
        replace("history-from", from)
        replace("history-to", to)
    }

    private fun node(tag: String) = composeRule.onNodeWithTag(tag, useUnmergedTree = true)

    private fun click(tag: String) = node(tag).performScrollTo().performClick()

    private fun replace(tag: String, text: String) = node(tag).performScrollTo().performTextReplacement(text)

    private fun waitFor(matcher: SemanticsMatcher) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(matcher, useUnmergedTree = true)
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }
}
