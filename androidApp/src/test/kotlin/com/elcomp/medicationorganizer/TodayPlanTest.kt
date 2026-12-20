package com.elcomp.medicationorganizer

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import androidx.lifecycle.Lifecycle
import com.elcomp.medicationorganizer.app.App
import com.elcomp.medicationorganizer.core.demo.IntakeStatus
import com.elcomp.medicationorganizer.core.demo.RecordIntake
import com.elcomp.medicationorganizer.core.demo.ReplaceSchedule
import com.elcomp.medicationorganizer.core.demo.ScheduleTime
import com.elcomp.medicationorganizer.core.demo.TimeOfDay
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.core.network.MockScenario
import com.elcomp.medicationorganizer.core.time.currentLocalDate
import com.elcomp.medicationorganizer.features.auth.data.dto.LoginRequest
import com.elcomp.medicationorganizer.features.organizers.data.AssignOrganizerRequest
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "pl-rPL-w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TodayPlanTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun emptyPlanOpensOnTheLocalDayAndLetsYouMoveByDayAndCalendarWeek() = withEmptyDemo { services ->
        showApp(services)
        val today = LocalDate.parse(currentLocalDate())
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        click("today-open-plan")
        assertRange(today)
        waitFor(hasTestTag("plan-empty"))

        click("plan-previous")
        assertRange(today.minusDays(1))
        click("plan-next")
        assertRange(today)
        click("plan-week-mode")
        assertRange(monday, monday.plusDays(6))
        click("plan-previous")
        assertRange(monday.minusWeeks(1), monday.minusDays(1))
        click("plan-next")
        assertRange(monday, monday.plusDays(6))

        waitFor(hasTestTag("plan-date-$monday"))
        for (offset in 0L..6L) {
            composeRule.onNodeWithTag("plan-date-${monday.plusDays(offset)}").assertExists()
        }
        click("plan-date-${monday.plusDays(3)}")
        assertRange(monday.plusDays(3))
        click("plan-next")
        assertRange(monday.plusDays(4))
        click("plan-today")
        assertRange(today)
        waitFor(hasTestTag("plan-empty"))
        composeRule.onAllNodes(doseCard).assertCountEquals(0)
    }

    @Test
    fun todayFollowsLocalDayChangesWhileAnExplicitDateStaysSelected() = withEmptyDemo { services ->
        val original = TimeZone.getDefault()
        val west = TimeZone.getTimeZone("GMT-12:00")
        val east = TimeZone.getTimeZone("GMT+14:00")
        val scenario = composeRule.activityRule.scenario
        try {
            TimeZone.setDefault(east)
            val easternDay = LocalDate.parse(currentLocalDate())
            TimeZone.setDefault(west)
            val westernDay = LocalDate.parse(currentLocalDate())
            assertNotEquals(westernDay, easternDay)
            showApp(services)
            val medicationName = "Dawka tylko na dzień w nowej strefie"
            addMedication(medicationName, easternDay)
            runBlocking {
                val demo = requireNotNull(services.demo)
                val medication = demo.medications().single { it.name == medicationName }
                val date = easternDay.toString()
                demo.replaceSchedule(
                    medication.id,
                    ReplaceSchedule(date, setOf(easternDay.dayOfWeek.value), listOf(ScheduleTime("09:00")), date),
                )
            }
            composeRule.onNodeWithTag("tab-today").performClick()
            click("today-open-plan")
            click("plan-previous")
            assertRange(westernDay.minusDays(1))

            TimeZone.setDefault(east)
            scenario.onActivity { it.sendBroadcast(Intent(Intent.ACTION_TIMEZONE_CHANGED)) }
            composeRule.waitForIdle()
            assertRange(westernDay.minusDays(1))

            click("plan-today")
            assertRange(easternDay)
            waitFor(doseCard and containsText(medicationName))
            scenario.moveToState(Lifecycle.State.STARTED)
            TimeZone.setDefault(west)
            scenario.moveToState(Lifecycle.State.RESUMED)
            assertRange(westernDay)
            waitFor(hasTestTag("plan-empty"))

            TimeZone.setDefault(east)
            scenario.onActivity { it.sendBroadcast(Intent(Intent.ACTION_DATE_CHANGED)) }
            assertRange(easternDay)
            waitFor(doseCard and containsText(medicationName))

            composeRule.onNodeWithTag("tab-today").performClick()
            val summary = hasTestTag("simplified-dose")
            waitFor(summary and containsText(medicationName))
            TimeZone.setDefault(west)
            scenario.onActivity { it.sendBroadcast(Intent(Intent.ACTION_TIMEZONE_CHANGED)) }
            waitFor(summary and containsText("Brak oczekujących dawek"))
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun simplifiedTodayAndBothPlanViewsShowDosesOnlyForTheSelectedOrganizer() = withEmptyDemo { services ->
        val organizer = runBlocking {
            val profile = requireNotNull(services.profile)
            profile.savePreferences(profile.preferences().copy(simplifiedMode = true))
            val assignments = requireNotNull(services.assignments)
            val default = assignments.list().single { it.isDefault }
            assignments.assign(AssignOrganizerRequest(default.organizerModelId, "Kasetka do testu planu"))
        }
        showApp(services)
        val today = LocalDate.parse(currentLocalDate())
        val name = "Lek do testu planu"
        addMedication(name, today)
        val (morning, evening, morningCompartment) = runBlocking {
            val demo = requireNotNull(services.demo)
            val medication = demo.medications().single { it.name == name }
            demo.replaceSchedule(
                medication.id,
                ReplaceSchedule(
                    validFrom = today.toString(),
                    validUntil = today.toString(),
                    days = setOf(today.dayOfWeek.value),
                    times = listOf(ScheduleTime("19:20"), ScheduleTime("06:15", TimeOfDay.MORNING)),
                    userOrganizerId = organizer.id,
                ),
            )
            val doses = demo.dailyPlan(today.toString(), organizer.id)
            val morning = doses.single { it.scheduledTime == "06:15" }
            demo.recordIntake(morning.id, RecordIntake(IntakeStatus.TAKEN))
            val compartment = demo.organizerModel(organizer.organizerModelId).compartments
                .single { it.id == morning.compartmentDefinitionId }
            Triple(morning.id, doses.single { it.scheduledTime == "19:20" }.id, compartment.label)
        }

        composeRule.onNodeWithTag("tab-today").performClick()
        waitFor(hasTestTag("simplified-dose") and containsText("Brak oczekujących dawek"))
        click("today-open-plan")
        waitFor(hasTestTag("plan-empty"))
        composeRule.onAllNodes(doseCard).assertCountEquals(0)

        click("plan-organizer")
        composeRule.onNodeWithTag("plan-organizer-${organizer.id}").performClick()
        val tags = listOf("plan-dose-$morning", "plan-dose-$evening")
        waitFor(hasTestTag(tags.last()))
        val cards = composeRule.onAllNodes(doseCard).fetchSemanticsNodes()
        assertEquals(tags, cards.map { it.config[SemanticsProperties.TestTag] })
        for (label in listOf(name, "06:15", "0.25 ml", "Zgłoszono przyjęcie")) {
            composeRule.onNodeWithTag(tags.first()).assert(containsText(label))
        }
        waitFor(hasTestTag(tags.first()) and containsText(morningCompartment))
        composeRule.onNodeWithTag(tags.last()).assert(
            containsText("19:20") and containsText("Oczekuje") and containsText("Brak przypisanej przegródki"),
        )

        click("plan-week-mode")
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        assertRange(monday, monday.plusDays(6))
        waitFor(hasTestTag("plan-date-$today") and containsText(today.toString()))
        waitFor(hasTestTag(tags.last()))
        val expectedWeek = buildList {
            for (offset in 0L..6L) {
                val date = monday.plusDays(offset)
                add("plan-date-$date")
                if (date == today) addAll(tags)
            }
        }
        val weekItems = composeRule.onAllNodes(tagStartingWith("plan-date-") or doseCard).fetchSemanticsNodes()
        assertEquals(expectedWeek, weekItems.map { it.config[SemanticsProperties.TestTag] })
        click("plan-day-mode")
        assertRange(today)
        waitFor(hasTestTag(tags.last()))

        composeRule.onNodeWithTag("tab-today").performClick()
        waitFor(hasTestTag("simplified-dose") and containsText("19:20"))
    }

    private val doseCard = tagStartingWith("plan-dose-")

    private fun tagStartingWith(prefix: String) = SemanticsMatcher("test tag starts with $prefix") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
    }

    private fun containsText(value: String): SemanticsMatcher {
        val text = hasText(value, substring = true)
        return text or hasAnyDescendant(text)
    }

    private fun assertRange(vararg dates: LocalDate) {
        for (date in dates) waitFor(hasTestTag("plan-range") and containsText(date.toString()))
    }

    private fun withEmptyDemo(test: (AppServices) -> Unit) {
        val services = AppServices.create(ApiSettings.Mock(MockScenario.EMPTY))
        try {
            runBlocking { services.signIn(LoginRequest("alex@example.com", "example-password")) }
            test(services)
        } finally {
            composeRule.activityRule.scenario.onActivity { it.setContent {} }
            services.close()
        }
    }

    private fun addMedication(name: String, startDate: LocalDate) {
        composeRule.onNodeWithTag("tab-medications").performClick()
        click("medications-add")
        for ((tag, value) in listOf(
            "medication-name" to name, "medication-dose-amount" to "0,25",
            "medication-dose-unit" to "ml", "medication-start-date" to startDate.toString(),
        )) {
            composeRule.onNodeWithTag(tag).performScrollTo().performTextReplacement(value)
        }
        click("medication-save")
        waitFor(hasTestTag("medications-list"))
    }

    private fun showApp(services: AppServices) {
        composeRule.activityRule.scenario.onActivity { it.setContent { App(services, false) } }
        waitFor(hasTestTag("screen-today"))
    }

    private fun click(tag: String) {
        waitFor(hasTestTag(tag))
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }
}
