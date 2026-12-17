package com.elcomp.medicationorganizer.features.intake.data

import com.elcomp.medicationorganizer.core.demo.DemoRepository
import com.elcomp.medicationorganizer.core.demo.IntakeRecord
import com.elcomp.medicationorganizer.core.demo.IntakeStatus
import com.elcomp.medicationorganizer.core.demo.RecordIntake
import com.elcomp.medicationorganizer.core.network.ApiClient
import com.elcomp.medicationorganizer.core.network.apiJson
import com.elcomp.medicationorganizer.core.network.configureApiClient
import com.elcomp.medicationorganizer.core.session.SessionManager
import com.elcomp.medicationorganizer.features.auth.data.dto.TokenResponse
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking

class IntakeContractTest {
    @Test
    fun sendsOneAuthenticatedDeclarationForTheSelectedOccurrenceAndDecodesItsReceipt() = runBlocking {
        val origin = "https://demo.invalid"
        val session = SessionManager(origin, null, Clock.System)
        session.signIn { TokenResponse("fixture-intake-token", 60) }
        val requestJson = fixture("record-intake-request.json")
        val responseJson = fixture("record-intake-response.json")
        var posts = 0
        val engine = MockEngine { request ->
            posts++
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("/api/dose-occurrences/50/intake", request.url.encodedPath)
            assertEquals("Bearer fixture-intake-token", request.headers[HttpHeaders.Authorization])
            assertEquals(apiJson.parseToJsonElement(requestJson), apiJson.parseToJsonElement(request.body.toByteArray().decodeToString()))
            respond(responseJson, HttpStatusCode.Created, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val client = HttpClient(engine) { configureApiClient() }
        try {
            val submitted = RecordIntake(IntakeStatus.SKIPPED, Instant.parse("2026-11-27T07:05:00Z"), "Wpis demonstracyjny")
            val receipt = DemoRepository(ApiClient(client, origin, session)).recordIntake(50, submitted)
            assertEquals(apiJson.decodeFromString<IntakeRecord>(responseJson), receipt)
            assertEquals(1, posts)
        } finally {
            client.close()
        }
    }

    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResource("/fixtures/intake/$name")).readText()
}
