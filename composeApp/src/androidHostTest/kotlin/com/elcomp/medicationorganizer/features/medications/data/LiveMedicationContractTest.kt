package com.elcomp.medicationorganizer.features.medications.data

import com.elcomp.medicationorganizer.core.demo.*
import com.elcomp.medicationorganizer.core.network.*
import com.elcomp.medicationorganizer.core.session.SessionManager
import com.elcomp.medicationorganizer.core.session.SessionState
import com.elcomp.medicationorganizer.features.auth.data.dto.TokenResponse
import com.elcomp.medicationorganizer.features.medications.domain.MedicationDraft
import com.elcomp.medicationorganizer.features.schedules.domain.ScheduleDateRange
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlin.test.*
import kotlin.time.Clock
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray

class LiveMedicationContractTest {
    private val date = "2026-12-23"
    private val draft = MedicationDraft("Test A", "0,25", "ML", date, form = MedicationForm.LIQUID)
    private val rule = ReplaceSchedule(date, setOf(3, 1),
        listOf(ScheduleTime("09:00", TimeOfDay.MORNING), ScheduleTime("16:00")), userOrganizerId = 2)

    private fun fixture(name: String) = apiJson.parseToJsonElement(
        checkNotNull(javaClass.getResource("/fixtures/medications/live-$name.json")).readText(),
    )

    @Test
    fun liveRequiresAnExplicitFormAndPreservesDecimalPrecision() {
        assertNull(draft.copy(name = "A".repeat(256)).validate(live = true).request)
        assertNull(draft.copy(form = null).validate(live = true).request)
        assertNull(draft.copy(doseAmount = "0,125").validate(live = true).request)
        assertNull(draft.copy(strengthValue = "1.235", strengthUnit = "mg").validate(live = true).request)
        assertNotNull(draft.copy(doseAmount = "0,2500").validate(live = true).request)
        assertNotNull(draft.copy(doseAmount = "0,125", form = null).validate().request)
    }

    @Test
    fun replacementMustFitTheMedicationAndMustNotBeBackdated() {
        val range = requireNotNull(ScheduleDateRange.from(date, "2026-12-30"))
        val bounded = rule.copy(validUntil = "2026-12-30")
        assertTrue(range.allowsReplacement(bounded, date))
        assertFalse(range.allowsReplacement(rule, date))
        assertFalse(range.allowsReplacement(bounded, "2026-12-24"))
        assertFalse(range.allowsReplacement(bounded.copy(validFrom = "2026-12-22"), "2026-12-21"))
        assertFalse(range.allowsReplacement(bounded.copy(validUntil = "2026-12-31"), date))
    }

    @Test
    fun usesOwnedCollectionAndPatchesOnlyRuleFields() = runBlocking<Unit> {
        val origin = "https://meds.test"
        val session = SessionManager(origin, null, Clock.System)
        val mine = fixture("mine")
        val item = mine.jsonArray.single().toString()
        val headers = headersOf(HttpHeaders.ContentType, "application/json")
        val client = HttpClient(MockEngine) {
            configureApiClient()
            engine {
                addHandler { request ->
                    assertEquals("Bearer fixture", request.headers[HttpHeaders.Authorization])
                    val body = request.body.toByteArray().decodeToString()
                    when (request.method to request.url.encodedPath) {
                        HttpMethod.Get to "/api/medications/me" -> respond(mine.toString(), HttpStatusCode.OK, headers)
                        HttpMethod.Post to "/api/medications" -> {
                            assertEquals(fixture("create"), apiJson.parseToJsonElement(body))
                            respond(item, HttpStatusCode.Created, headers)
                        }
                        HttpMethod.Patch to "/api/medications/1/schedule" -> {
                            assertEquals(fixture("schedule"), apiJson.parseToJsonElement(body))
                            respond(item, HttpStatusCode.OK, headers)
                        }
                        HttpMethod.Patch to "/api/medications/1/status" -> respond("", HttpStatusCode.Unauthorized)
                        else -> error("Unexpected route ${request.url.encodedPath}")
                    }
                }
            }
        }
        try {
            val repo = LiveMedicationRepository(ApiClient(client, origin, session))
            session.signIn { TokenResponse("fixture", 60) }
            val create = assertNotNull(draft.validate(live = true).request)
            assertEquals(ApiError.INVALID_REQUEST, assertFailsWith<ApiException> { repo.createMedication(create) }.error)
            val added = repo.createMedication(create.copy(userOrganizerId = 2))
            assertEquals(added, repo.medications().single())
            val read = repo.medication(added.id)
            assertEquals(2L, read.userOrganizerId)
            val schedule = assertNotNull(read.schedule)
            assertEquals(2L, schedule.id)
            assertEquals(rule.days, schedule.days)
            assertEquals(rule.times, schedule.times)
            assertEquals(schedule, repo.replaceSchedule(1, rule))
            assertEquals(ApiError.NOT_FOUND, assertFailsWith<ApiException> { repo.medication(99) }.error)
            assertEquals(ApiError.UNAUTHORIZED, assertFailsWith<ApiException> {
                repo.updateMedicationStatus(1, UpdateMedicationStatus(MedicationStatus.SUSPENDED))
            }.error)
            assertIs<SessionState.SignedOut>(session.state.value)
        } finally {
            client.close()
        }
    }

    @Test
    fun rejectsAmbiguousSchedulesAndUnsupportedPeriods() {
        val med = apiJson.decodeFromString<List<LiveMedication>>(fixture("mine").toString()).single()
        val ambiguous = med.copy(schedules = med.schedules.map { it.copy(replacedAt = null) })
        assertEquals(ApiError.INVALID_RESPONSE, assertFailsWith<ApiException> { ambiguous.details() }.error)
        assertEquals(ApiError.INVALID_REQUEST, assertFailsWith<ApiException> {
            LiveScheduleRequest.from(rule.copy(times = listOf(ScheduleTime("11:00", TimeOfDay.OTHER))))
        }.error)
    }
}
