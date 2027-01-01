package com.elcomp.medicationorganizer.features.history

import com.elcomp.medicationorganizer.core.demo.DemoRepository
import com.elcomp.medicationorganizer.core.demo.DoseStatus
import com.elcomp.medicationorganizer.core.demo.IntakeStatus
import com.elcomp.medicationorganizer.core.network.ApiClient
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.network.configureApiClient
import com.elcomp.medicationorganizer.core.session.SessionManager
import com.elcomp.medicationorganizer.features.auth.data.dto.TokenResponse
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking

class HistoryReadContractTest {
    @Test
    fun readsOccurrenceSnapshotsAndOptionalReportsInOneAuthenticatedRequest() = runBlocking {
        val response = requireNotNull(javaClass.getResource("/fixtures/history/occurrences-response.json")).readText()
        val session = SessionManager("https://demo.invalid", null, Clock.System)
        var requests = 0
        val client = HttpClient(MockEngine) {
            configureApiClient()
            engine {
                addHandler { request ->
                    requests++
                    assertEquals(HttpMethod.Get, request.method)
                    assertEquals("/api/intake", request.url.encodedPath)
                    assertEquals("2026-11-01", request.url.parameters["from"])
                    assertEquals("2026-11-02", request.url.parameters["to"])
                    assertEquals("occurrences", request.url.parameters["include"])
                    assertEquals("Bearer fixture-history-token", request.headers[HttpHeaders.Authorization])
                    respond(response, headers = headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }
        }
        try {
            val demo = DemoRepository(ApiClient(client, "https://demo.invalid", session))
            val error = assertFailsWith<ApiException> { demo.doseHistory("2026-11-01", "2026-11-02") }
            assertEquals(ApiError.UNAUTHORIZED, error.error)
            assertEquals(0, requests)

            session.signIn { TokenResponse("fixture-history-token", 60) }
            val rows = demo.doseHistory("2026-11-01", "2026-11-02")
            assertEquals(1, requests)
            assertEquals(listOf(52L, 51L), rows.map { it.occurrence.id })
            assertEquals(DoseStatus.MISSED, rows.first().occurrence.status)
            assertEquals("0.25", rows.first().occurrence.doseAmountSnapshot?.content)
            assertNull(rows.first().record)
            val skipped = assertNotNull(rows.last().record)
            assertEquals(rows.last().occurrence.id, skipped.doseOccurrenceId)
            assertEquals(IntakeStatus.SKIPPED, skipped.status)
            assertNull(skipped.occurredAt)
            assertEquals(Instant.parse("2026-11-02T08:00:00Z"), skipped.recordedAt)
        } finally {
            client.close()
        }
    }
}
