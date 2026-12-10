package com.elcomp.medicationorganizer

import androidx.activity.compose.setContent
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.elcomp.medicationorganizer.app.App
import com.elcomp.medicationorganizer.core.demo.DemoRepository
import com.elcomp.medicationorganizer.core.demo.DoseOccurrence
import com.elcomp.medicationorganizer.core.demo.IntakeStatus
import com.elcomp.medicationorganizer.core.demo.ReplaceSchedule
import com.elcomp.medicationorganizer.core.demo.ScheduleTime
import com.elcomp.medicationorganizer.core.demo.TimeOfDay
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.core.network.MockScenario
import com.elcomp.medicationorganizer.core.time.currentLocalDate
import com.elcomp.medicationorganizer.features.auth.data.dto.LoginRequest
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "pl-rPL-w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TodayIntakeHistoryTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun reportingFromTodayUpdatesOnlyTheSelectedDoseInThePlanAndDefaultHistory() = withEmptyApp { demo, today ->
        val (first, second) = seedMorningDoses(demo, today, listOf("Lek testowy A", "Lek testowy B"))
        assertNotNull(first.compartmentDefinitionId)
        assertEquals(first.compartmentDefinitionId, second.compartmentDefinitionId)

        composeRule.onNodeWithTag("tab-today").performClick()
        waitFor(hasTestTag("simplified-dose") and includes(first.medicationName))
        click("today-report-dose")
        waitFor(hasTestTag("intake-form") and includes(first.medicationName))
        click("intake-taken")
        val note = "Zgłoszenie pierwszego leku"
        composeRule.onNodeWithTag("intake-note").performScrollTo().performTextReplacement(note)
        click("intake-submit")
        waitFor(hasTestTag("intake-result") and includes("Zgłoszono przyjęcie"))
        click("intake-close")

        waitFor(hasTestTag("simplified-dose") and includes(second.medicationName))
        click("today-open-plan")
        waitFor(hasTestTag("plan-dose-${first.id}") and includes("Zgłoszono przyjęcie"))
        composeRule.onNodeWithTag("plan-dose-${second.id}").assert(includes("Oczekuje"))
        click("plan-report-${second.id}")
        waitFor(hasTestTag("intake-form") and includes(second.medicationName))
        click("intake-close")
        waitFor(hasTestTag("plan-dose-${second.id}") and includes("Oczekuje"))

        composeRule.onNodeWithTag("tab-history").performClick()
        assertHistoryWeekEnding(today)
        waitFor(hasTestTag("history-status-${first.id}") and hasText("Zgłoszono przyjęcie", substring = true))
        composeRule.onAllNodes(hasTestTag("history-recorded-${first.id}")).assertCountEquals(1)
        composeRule.onNodeWithTag("history-dose-${first.id}").assert(includes(note))
        composeRule.onNodeWithTag("history-status-${second.id}").assert(includes("Oczekuje"))
        composeRule.onNodeWithTag("history-no-report-${second.id}").assertExists()
        composeRule.onNodeWithTag("history-recorded-${second.id}").assertDoesNotExist()
        val record = runBlocking { demo.intakeHistory(today.toString()).single() }
        assertEquals(first.id, record.doseOccurrenceId)
        assertEquals(IntakeStatus.TAKEN, record.status)
        assertEquals(note, record.note)
    }

    @Test
    fun reportingFromLastWeeksPlanKeepsThePlanOpenAndFocusesHistoryOnThatDoseOnce() = withEmptyApp { demo, today ->
        val scheduled = today.minusWeeks(1)
        val monday = scheduled.minusDays(scheduled.dayOfWeek.value.toLong() - 1)
        val dose = seedMorningDoses(demo, scheduled, listOf("Lek testowy z poprzedniego tygodnia")).single()

        composeRule.onNodeWithTag("tab-today").performClick()
        click("today-open-plan")
        click("plan-week-mode")
        click("plan-previous")
        waitFor(hasTestTag("plan-report-${dose.id}"))
        click("plan-report-${dose.id}")
        waitFor(hasTestTag("intake-form") and includes(scheduled.toString()))
        click("intake-skipped")
        click("intake-submit")
        waitFor(hasTestTag("intake-result") and includes("Zgłoszono pominięcie"))
        click("intake-close")
        waitFor(hasTestTag("plan-range") and includes(monday.toString()) and includes(monday.plusDays(6).toString()))
        waitFor(hasTestTag("plan-dose-${dose.id}") and includes("Zgłoszono pominięcie"))

        composeRule.onNodeWithTag("tab-history").performClick()
        assertHistoryWeekEnding(scheduled)
        waitFor(hasTestTag("history-status-${dose.id}") and includes("Zgłoszono pominięcie"))

        composeRule.onNodeWithTag("tab-today").performClick()
        waitFor(hasTestTag("screen-today"))
        composeRule.onNodeWithTag("tab-history").performClick()
        assertHistoryWeekEnding(today)
        waitFor(hasTestTag("history-empty"))
        composeRule.onNodeWithTag("history-dose-${dose.id}").assertDoesNotExist()
    }

    private fun withEmptyApp(test: (DemoRepository, LocalDate) -> Unit) {
        val services = AppServices.create(ApiSettings.Mock(MockScenario.EMPTY))
        try {
            runBlocking { services.signIn(LoginRequest("alex@example.com", "example-password")) }
            composeRule.activityRule.scenario.onActivity { it.setContent { App(services, false) } }
            waitFor(hasTestTag("screen-today"))
            test(requireNotNull(services.demo), LocalDate.parse(currentLocalDate()))
        } finally {
            composeRule.activityRule.scenario.onActivity { it.setContent {} }
            services.close()
        }
    }

    private fun assertHistoryWeekEnding(end: LocalDate) {
        waitFor(hasTestTag("history-range") and includes(end.minusDays(6).toString()) and includes(end.toString()))
    }

    private fun seedMorningDoses(demo: DemoRepository, scheduled: LocalDate, names: List<String>): List<DoseOccurrence> {
        val date = scheduled.toString()
        composeRule.onNodeWithTag("tab-medications").performClick()
        for (name in names) {
            waitFor(hasTestTag("medications-add"))
            click("medications-add")
            for ((tag, value) in listOf(
                "medication-name" to name, "medication-dose-amount" to "1",
                "medication-dose-unit" to "ml", "medication-start-date" to date,
            )) {
                composeRule.onNodeWithTag(tag).performScrollTo().performTextReplacement(value)
            }
            click("medication-save")
            waitFor(hasTestTag("medications-list") and includes(name))
        }
        val schedule = ReplaceSchedule(
            validFrom = date, validUntil = date, days = setOf(scheduled.dayOfWeek.value),
            times = listOf(ScheduleTime("08:00", TimeOfDay.MORNING)),
        )
        return runBlocking {
            for (medication in demo.medications()) demo.replaceSchedule(medication.id, schedule)
            demo.dailyPlan(date).also { doses -> assertEquals(names, doses.map { it.medicationName }) }
        }
    }

    private fun click(tag: String) = composeRule.onNodeWithTag(tag).performScrollTo().performClick()

    private fun includes(value: String): SemanticsMatcher {
        val text = hasText(value, substring = true)
        return text or hasAnyDescendant(text)
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }
}
