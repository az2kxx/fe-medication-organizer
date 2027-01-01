package com.elcomp.medicationorganizer

import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.elcomp.medicationorganizer.app.App
import com.elcomp.medicationorganizer.core.demo.CompartmentStatus
import com.elcomp.medicationorganizer.core.demo.DEMO_MODEL_ID
import com.elcomp.medicationorganizer.core.demo.DEMO_MODEL_DAILY_ID
import com.elcomp.medicationorganizer.core.demo.IntakeStatus
import com.elcomp.medicationorganizer.core.demo.RecordIntake
import com.elcomp.medicationorganizer.core.demo.ReplaceSchedule
import com.elcomp.medicationorganizer.core.demo.ScheduleTime
import com.elcomp.medicationorganizer.core.demo.StartPreparation
import com.elcomp.medicationorganizer.core.demo.TimeOfDay
import com.elcomp.medicationorganizer.core.demo.UpdateCompartment
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.core.network.MockScenario
import com.elcomp.medicationorganizer.core.time.currentLocalDate
import com.elcomp.medicationorganizer.features.auth.data.dto.LoginRequest
import com.elcomp.medicationorganizer.features.organizers.data.AssignOrganizerRequest
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "pl-rPL-w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DigitalOrganizerFlowTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun preparedCellShowsSeparateDoseStatusesAndDoesNotAbsorbAnUnmappedDose() = withEmptyApp { services ->
        val demo = requireNotNull(services.demo)
        val today = currentLocalDate()
        val weekday = LocalDate.parse(today).dayOfWeek.value
        val firstName = "Lek próbny A"
        val secondName = "Lek próbny B"
        composeRule.onNodeWithTag("tab-medications").performClick()
        addMedication(firstName, "0,5", today)
        addMedication(secondName, "2", today)
        val morning = ScheduleTime("08:00", TimeOfDay.MORNING)
        val doses = runBlocking {
            val medications = demo.medications().associateBy { it.name }
            val schedule = ReplaceSchedule(today, setOf(weekday), listOf(morning), validUntil = today)
            demo.replaceSchedule(medications.getValue(firstName).id, schedule)
            demo.replaceSchedule(medications.getValue(secondName).id, schedule.copy(
                times = listOf(morning, ScheduleTime("12:00", TimeOfDay.NOON)),
            ))
            demo.dailyPlan(today)
        }
        val first = doses.single { it.medicationName == firstName }
        val second = doses.single { it.medicationName == secondName && it.scheduledTime == "08:00" }
        val unmapped = doses.single { it.compartmentDefinitionId == null }
        val cellId = requireNotNull(first.compartmentDefinitionId)
        assertEquals(cellId, second.compartmentDefinitionId)
        runBlocking {
            val preparation = demo.startPreparation(StartPreparation(today, today))
            demo.markCompartment(preparation.id, cellId, UpdateCompartment(CompartmentStatus.PREPARED))
            demo.recordIntake(first.id, RecordIntake(IntakeStatus.TAKEN))
        }

        openLayout()
        click("digital-layout-day")
        waitFor(hasTestTag("digital-dose-${unmapped.id}"))
        composeRule.onNodeWithTag("digital-unassigned").assertExists()
        composeRule.onNodeWithTag("digital-dose-${unmapped.id}").assert(containsText("12:00"))
        val partial = hasText("1/2", substring = true) or hasContentDescription("1/2", substring = true)
        composeRule.onNodeWithTag("digital-cell-$cellId").assert(partial or hasAnyDescendant(partial))
        click("digital-cell-$cellId")
        waitFor(hasTestTag("digital-details-$cellId"))
        composeRule.onNodeWithTag("digital-preparation").assert(containsText("Przygotowana"))
        val firstRow = composeRule.onNodeWithTag("digital-dose-${first.id}")
        firstRow.assert(containsText(firstName)).assert(containsText("Zgłoszono przyjęcie"))
        firstRow.assert(containsText("0.5") or containsText("0,5")).assert(containsText("ml"))
        composeRule.onNodeWithTag("digital-dose-${second.id}")
            .assert(containsText(secondName)).assert(containsText("Oczekuje"))
        composeRule.onNode(hasTestTag("digital-dose-${unmapped.id}") and hasAnyAncestor(hasTestTag("digital-details-$cellId")))
            .assertDoesNotExist()
        composeRule.onNodeWithTag("digital-close").performClick()
        val eveningCell = runBlocking { demo.organizerModel() }.compartments.single {
            it.dayOfWeek == weekday && it.timeOfDay == TimeOfDay.EVENING
        }
        click("digital-cell-${eveningCell.id}")
        waitFor(hasTestTag("digital-empty"))
    }

    @Test
    @Config(qualifiers = "pl-rPL-w320dp-h470dp", fontScale = 2f)
    fun dayAndFullLayoutsRemainSelectableAtLargeTextAcrossModelChanges() = withEmptyApp(
        setup = { services -> requireNotNull(services.assignments).assign(AssignOrganizerRequest(DEMO_MODEL_DAILY_ID)) },
    ) { services ->
        val weekly = runBlocking { services.organizerLayouts.model(DEMO_MODEL_ID) }
        openLayout()
        waitFor(hasTestTag("digital-cell-${weekly.compartments.last().id}"))
        composeRule.onAllNodes(cellTag).assertCountEquals(weekly.compartments.size)
        click("digital-layout-day")
        composeRule.onNodeWithTag("digital-layout-day").assertIsSelected()
        val day = LocalDate.parse(currentLocalDate()).dayOfWeek.value
        val dailyCells = weekly.compartments.filter { it.dayOfWeek == day || it.dayOfWeek == null }
        waitForCount(cellTag, dailyCells.size)
        val cell = dailyCells.first()
        val button = composeRule.onNodeWithTag("digital-cell-${cell.id}")
        button.performScrollTo().assertIsDisplayed().assert(hasClickAction())
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))
            .assert(hasContentDescription("Przegródka ${cell.positionIndex + 1}", substring = true))
            .assert(hasContentDescription("Rano", substring = true))
        button.performClick()
        waitFor(hasTestTag("digital-details-${cell.id}"))
        composeRule.onNodeWithTag("digital-close").performClick()
        composeRule.onNodeWithTag("tab-organizer").performClick()
        click("organizer-open-assignments")
        val daily = runBlocking { requireNotNull(services.assignments).list() }.single {
            it.organizerModelId == DEMO_MODEL_DAILY_ID
        }
        click("assignment-use-${daily.id}")
        click("organizer-open-layout")
        val model = runBlocking { services.organizerLayouts.model(daily.organizerModelId) }
        val last = model.compartments.last()
        waitFor(hasTestTag("digital-cell-${last.id}"))
        click("digital-layout-day")
        waitForCount(cellTag, model.compartments.size)
        click("digital-cell-${last.id}")
        waitFor(hasTestTag("digital-empty"))
        composeRule.onNodeWithTag("digital-preparation").assert(containsText("Brak danych o przygotowaniu"))
    }

    private fun withEmptyApp(
        setup: suspend (AppServices) -> Unit = {},
        test: (AppServices) -> Unit,
    ) {
        val services = AppServices.create(ApiSettings.Mock(MockScenario.EMPTY))
        try {
            runBlocking {
                services.signIn(LoginRequest("alex@example.com", "example-password"))
                setup(services)
            }
            composeRule.activityRule.scenario.onActivity { it.setContent { App(services, false) } }
            waitFor(hasTestTag("screen-today"))
            test(services)
        } finally {
            composeRule.activityRule.scenario.onActivity { it.setContent {} }
            services.close()
        }
    }

    @Test
    fun liveShowsTheAssignedBackendLayoutWithoutReportingUnknownDoseDataAsEmpty() {
        val paths = CopyOnWriteArrayList<String>()
        val assignments = """[{"id":84,"userId":3,"organizerId":62,"displayName":"Kasetka podróżna",
            "active":true,"isDefault":true,"assignedAt":"2026-11-02T09:00:00Z"},
            {"id":52,"userId":3,"organizerId":86,"displayName":"Kasetka podróżna",
            "active":true,"isDefault":false,"assignedAt":"2026-11-06T09:00:00Z"}]"""
        val model = """{"id":86,"productCode":"TEST-DAY","name":"Kasetka testowa","description":null,
            "daysCovered":1,"compartmentsPerDay":1,"qrCode":null,"active":true,
            "createdAt":"2026-11-06T09:00:00Z","updatedAt":"2026-11-06T09:05:00Z",
            "compartments":[{"id":903,"positionIndex":0,"dayOfWeek":null,"timeOfDay":null,
            "timeFrom":"08:30:00","timeTo":null}]}"""
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val listener = thread(name = "organizer-layout-fixture", isDaemon = true) {
            try {
                while (!server.isClosed) server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
                    val (method, path) = reader.readLine().split(' ')
                    paths.add(path)
                    val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }
                        .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
                    repeat(headers["content-length"]?.toInt() ?: 0) { reader.read() }
                    val authenticated = headers["authorization"] == "Bearer test-layout"
                    val body = when {
                        method == "POST" && path == "/api/auth/login" ->
                            """{"accessToken":"test-layout","expiresInSeconds":3600}"""
                        !authenticated || method != "GET" -> null
                        path == "/api/preferences/me" ->
                            """{"id":17,"userId":3,"simplifiedMode":false,"highContrast":false,"textScale":100,"updatedAt":"2026-11-02T09:00:00Z"}"""
                        path == "/api/user-organizers/me" -> assignments
                        path == "/api/organizers/86" -> model
                        else -> null
                    }
                    val status = if (body != null) "200 OK" else if (authenticated) "404 Not Found" else "401 Unauthorized"
                    val bytes = body.orEmpty().encodeToByteArray()
                    val response = "HTTP/1.1 $status\r\nContent-Type: application/json\r\n" +
                        "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                    socket.getOutputStream().apply {
                        write(response.toByteArray(Charsets.US_ASCII))
                        write(bytes)
                        flush()
                    }
                }
            } catch (closed: SocketException) {
                if (!server.isClosed) throw closed
            }
        }
        val services = AppServices.create(ApiSettings.Live("http://127.0.0.1:${server.localPort}"))
        try {
            runBlocking { services.signIn(LoginRequest("owner@example.test", "fixture-password")) }
            composeRule.activityRule.scenario.onActivity { it.setContent { App(services, false) } }
            waitFor(hasTestTag("screen-today"))
            composeRule.onNodeWithTag("tab-organizer").performClick()
            waitFor(hasTestTag("live-assignment-84"))
            composeRule.onNodeWithTag("live-assignment-84").assert(containsText("Kasetka podróżna (nr 84)"))
            composeRule.onNodeWithTag("live-assignment-52").assert(containsText("Kasetka podróżna (nr 52)"))
            click("live-assignment-52")
            click("organizer-open-layout")
            waitFor(hasTestTag("digital-plan-error"))
            composeRule.onAllNodes(cellTag).assertCountEquals(1)
            val cell = composeRule.onNodeWithTag("digital-cell-903")
            cell.assert(hasContentDescription("Przegródka 1", substring = true))
                .assert(hasContentDescription("08:30", substring = true))
            click("digital-cell-903")
            waitFor(hasTestTag("digital-slot-plan-error"))
            assertTrue(paths.any { it.startsWith("/api/plan/weekly?") && it.endsWith("&userOrganizerId=52") })
            composeRule.onNodeWithTag("digital-preparation").assertExists()
            composeRule.onNodeWithTag("digital-empty").assertDoesNotExist()
            assertEquals(
                setOf("/api/auth/login", "/api/preferences/me", "/api/user-organizers/me", "/api/organizers/86"),
                paths.filterNot { it.startsWith("/api/plan/") }.toSet(),
            )
        } finally {
            composeRule.activityRule.scenario.onActivity { it.setContent {} }
            services.close()
            server.close()
            listener.join(1_000)
        }
    }

    private fun openLayout() {
        composeRule.onNodeWithTag("tab-organizer").performClick()
        click("organizer-open-layout")
        waitFor(hasTestTag("screen-digital-organizer"))
    }

    private fun addMedication(name: String, amount: String, date: String) {
        click("medications-add")
        for ((tag, value) in listOf(
            "medication-name" to name, "medication-dose-amount" to amount,
            "medication-dose-unit" to "ml", "medication-start-date" to date,
        )) composeRule.onNodeWithTag(tag).performScrollTo().performTextReplacement(value)
        click("medication-save")
        waitFor(hasTestTag("medications-list") and containsText(name))
    }

    private fun click(tag: String) {
        waitFor(hasTestTag(tag))
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun containsText(text: String) = hasText(text, substring = true) or
        hasAnyDescendant(hasText(text, substring = true))

    private val cellTag = SemanticsMatcher("digital compartment") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("digital-cell-") == true
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    private fun waitForCount(matcher: SemanticsMatcher, expected: Int) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).size == expected
        }
    }
}
