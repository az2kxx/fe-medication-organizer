package com.elcomp.medicationorganizer.features.profile.data

import com.elcomp.medicationorganizer.core.network.ApiClient
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.network.apiJson
import com.elcomp.medicationorganizer.core.network.configureApiClient
import com.elcomp.medicationorganizer.core.session.SessionManager
import com.elcomp.medicationorganizer.features.auth.data.dto.TokenResponse
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.coroutines.runBlocking

class LivePreferencesRepositoryTest {
    private val defaults = AccessibilityPreferences.Default
    private val external = AccessibilityPreferences(false, 250, true)
    private val snapshot = fixture("live-response.json")
    private val scaleRequest = fixture("update-text-scale.json")
    private val me = "/api/preferences/me"

    @Test
    fun firstVisitCreatesOnlyAfterNotFound() = runBlocking {
        withBackend(
            Exchange("GET", me, 404),
            Exchange("POST", "/api/preferences", 201, snapshot),
        ) { assertEquals(external, preferences()) }

        for (status in listOf(401, 403, 503)) {
            withBackend(Exchange("GET", me, status)) {
                assertEquals(status, assertFailsWith<ApiException> { preferences() }.statusCode)
            }
        }
    }

    @Test
    fun concurrentFirstVisitUsesTheExistingRow() = runBlocking {
        for (status in listOf(400, 409, 500)) {
            withBackend(
                Exchange("GET", me, 404),
                Exchange("POST", "/api/preferences", status),
                Exchange("GET", me, 200, snapshot),
            ) { assertEquals(external, preferences()) }
        }
        withBackend(
            Exchange("GET", me, 404),
            Exchange("POST", "/api/preferences", 500),
            Exchange("GET", me, 404),
        ) { assertEquals(500, assertFailsWith<ApiException> { preferences() }.statusCode) }
    }

    @Test
    fun togglingOneFieldKeepsOtherDevicesChanges() = runBlocking {
        // The user saw 100%; another device sets 250% before this user turns off contrast.
        val previous = defaults.copy(highContrast = true)
        val result = external.copy(highContrast = false)
        withBackend(
            Exchange("GET", me, 200, snapshot),
            Exchange("DELETE", "$me/high-contrast", 204),
            Exchange("GET", me, 200, apiJson.encodeToString(result)),
        ) { assertEquals(result, savePreferences(previous, previous.copy(highContrast = false))) }
    }

    @Test
    fun retryAfterPartialSaveOnlySendsOutstandingFields() = runBlocking {
        val desired = AccessibilityPreferences(true, 250, true)
        val firstApplied = defaults.copy(simplifiedMode = true)
        withBackend(
            Exchange("GET", me, 200, apiJson.encodeToString(defaults)),
            Exchange("PATCH", "$me/simplified-mode", 204),
            Exchange("PATCH", "$me/text-scale", 503, request = scaleRequest),
            Exchange("GET", me, 200, apiJson.encodeToString(firstApplied)),
            Exchange("GET", me, 200, apiJson.encodeToString(firstApplied)),
            Exchange("PATCH", "$me/text-scale", 204, request = scaleRequest),
            Exchange("PATCH", "$me/high-contrast", 204),
            Exchange("GET", me, 200, apiJson.encodeToString(desired)),
        ) {
            assertEquals(503, assertFailsWith<ApiException> { savePreferences(defaults, desired) }.statusCode)
            assertEquals(firstApplied, preferences())
            assertEquals(desired, savePreferences(defaults, desired))
        }
    }

    @Test
    fun signInToAnotherAccountDuringInitialReadDoesNotCreatePreferencesForIt() = runBlocking {
        withBackend(Exchange("GET", me, 404, switchAccount = true)) {
            assertEquals(ApiError.UNAUTHORIZED, assertFailsWith<ApiException> { preferences() }.error)
        }
    }

    @Test
    fun invalidScaleIsRejectedAndConcurrentOverwriteIsReported() = runBlocking {
        withBackend {
            assertEquals(ApiError.INVALID_REQUEST, assertFailsWith<ApiException> {
                savePreferences(defaults, defaults.copy(textScale = 400))
            }.error)
        }
        withBackend(
            Exchange("GET", me, 200, snapshot),
            Exchange("DELETE", "$me/high-contrast", 204),
            Exchange("GET", me, 200, snapshot),
        ) {
            assertEquals(ApiError.CONFLICT, assertFailsWith<ApiException> {
                savePreferences(external, external.copy(highContrast = false))
            }.error)
        }
    }

    private data class Exchange(
        val method: String,
        val path: String,
        val status: Int,
        val response: String = "",
        val request: String? = null,
        val switchAccount: Boolean = false,
    )

    private suspend fun withBackend(vararg exchanges: Exchange, test: suspend PreferencesRepository.() -> Unit) {
        val origin = "https://api.example.test"
        val session = SessionManager(origin, null, Clock.System)
        session.signIn { TokenResponse("preferences-fixture", 600) }
        val pending = ArrayDeque(exchanges.toList())
        val client = HttpClient(MockEngine) {
            configureApiClient()
            engine {
                addHandler { request ->
                    val next = pending.removeFirst()
                    assertEquals(next.method, request.method.value)
                    assertEquals(next.path, request.url.encodedPath)
                    assertEquals("Bearer preferences-fixture", request.headers[HttpHeaders.Authorization])
                    val body = request.body.toByteArray().decodeToString()
                    if (next.request == null) assertEquals("", body)
                    else assertEquals(apiJson.parseToJsonElement(next.request), apiJson.parseToJsonElement(body))
                    if (next.switchAccount) session.signIn { TokenResponse("other-account", 600) }
                    respond(next.response, HttpStatusCode.fromValue(next.status), headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }
        }
        try {
            LivePreferencesRepository(ApiClient(client, origin, session)).test()
            assertTrue(pending.isEmpty(), "Expected additional requests: $pending")
        } finally {
            client.close()
        }
    }

    private fun fixture(name: String) = checkNotNull(javaClass.getResource("/fixtures/preferences/$name")).readText()
}
