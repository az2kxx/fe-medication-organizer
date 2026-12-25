package com.elcomp.medicationorganizer

import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.elcomp.medicationorganizer.app.App
import com.elcomp.medicationorganizer.core.demo.MedicationStatus
import com.elcomp.medicationorganizer.core.demo.TimeOfDay
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.features.auth.data.dto.LoginRequest
import com.elcomp.medicationorganizer.features.auth.data.dto.RegisterRequest
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "pl-rPL-w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveMedicationFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test
    fun medicationAndReplacementStayWithTheSelectedAssignmentAndAccount() {
        assumeTrue(System.getProperty("fe21LiveMedications") == "true")
        val services = AppServices.create(ApiSettings.Live("http://127.0.0.1:8080"))
        val tomorrow = LocalDate.now().plusDays(2).toString()
        try {
            val owner = runBlocking { register(services) }
            val assigned = runBlocking {
                val repo = services.organizerLayouts
                val model = checkNotNull(repo.catalog().firstOrNull { it.active }) {
                    "Seed the local test catalog with scripts/smoke_live_organizers.py first"
                }
                repo.assign(model.id, "Dom")
                repo.assign(model.id, "Wyjazd")
            }
            ui.activityRule.scenario.onActivity { it.setContent { App(services, false) } }
            click("tab-medications")
            node("medications-empty")
            click("medications-add")
            click("medication-assignment-${assigned.id}")
            input("medication-name", "Test A")
            input("medication-dose-amount", "0,125")
            click("medication-unit-ML")
            click("medication-form-liquid")
            click("medication-save")
            ui.onNodeWithTag("medication-form").assertExists()
            assertTrue(runBlocking { services.medications.medications().isEmpty() })
            input("medication-dose-amount", "0,25")
            click("medication-save")
            ui.waitUntil(10_000) { ui.onAllNodes(hasText("Test A")).fetchSemanticsNodes().isNotEmpty() &&
                ui.onAllNodes(hasTestTag("medications-list")).fetchSemanticsNodes().isNotEmpty() }
            val id = runBlocking { services.medications.medications().single().id }
            click("medication-item-$id")
            click("medication-edit")
            input("medication-name", "Test B")
            click("medication-save")
            click("medication-open-schedule")
            node("schedule-fixed-organizer").assertTextContains(assigned.id.toString(), substring = true)
            click("schedule-day-1")
            click("schedule-time-of-day-0")
            ui.onNodeWithTag("schedule-period-0-OTHER").assertDoesNotExist()
            click("schedule-period-0-MORNING")
            input("schedule-time-0", "08:00")
            input("schedule-valid-from", tomorrow)
            click("schedule-save")
            node("live-schedule-summary")
            click("medication-open-schedule")
            click("schedule-save")
            node("schedule-save-error")
            input("schedule-time-0", "09:15")
            click("schedule-save")
            node("live-schedule-summary")
            click("medication-toggle-status")
            ui.waitUntil(10_000) { ui.onAllNodes(hasTestTag("medication-status") and hasText("Zawieszony"))
                .fetchSemanticsNodes().isNotEmpty() }

            ui.activityRule.scenario.onActivity { it.setContent {} }
            ui.waitForIdle()
            runBlocking {
                services.session.signOut()
                register(services)
                assertTrue(services.medications.medications().isEmpty())
                services.session.signOut()
                services.signIn(owner)
                val details = services.medications.medication(id)
                assertEquals(assigned.id, details.userOrganizerId)
                assertEquals("Test B", details.name)
                assertEquals("0.25", details.doseAmount?.content)
                assertEquals("ML", details.doseUnit)
                assertEquals(MedicationStatus.SUSPENDED, details.status)
                val schedule = requireNotNull(details.schedule)
                assertEquals(tomorrow, schedule.validFrom)
                assertEquals(setOf(1), schedule.days)
                assertEquals("09:15", schedule.times.single().time)
                assertEquals(TimeOfDay.MORNING, schedule.times.single().timeOfDay)
            }
        } finally {
            ui.activityRule.scenario.onActivity { it.setContent {} }
            services.close()
        }
    }

    private suspend fun register(services: AppServices): LoginRequest {
        val login = LoginRequest("med-${UUID.randomUUID()}@example.test", UUID.randomUUID().toString().replace("-", ""))
        services.auth.register(RegisterRequest(login.email, login.password, "FE21"))
        services.signIn(login)
        return login
    }

    private fun node(tag: String): SemanticsNodeInteraction {
        ui.waitUntil(10_000) { ui.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
        return ui.onNodeWithTag(tag)
    }

    private fun click(tag: String) {
        val button = node(tag)
        if (!tag.startsWith("tab-") && !tag.startsWith("schedule-period-")) button.performScrollTo()
        button.assertIsEnabled().performClick()
    }
    private fun input(tag: String, text: String) = node(tag).performScrollTo().performTextReplacement(text)
}
