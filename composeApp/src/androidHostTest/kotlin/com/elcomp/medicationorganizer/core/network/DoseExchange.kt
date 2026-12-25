package com.elcomp.medicationorganizer.core.network

import com.elcomp.medicationorganizer.core.session.SessionManager
import com.elcomp.medicationorganizer.features.auth.data.dto.TokenResponse
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.*
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock

internal fun liveDoseJson(path: String) =
    checkNotNull(DoseExchange::class.java.getResource("/fixtures/live-dose/$path.json")).readText()

internal data class DoseExchange(
    val method: String,
    val path: String,
    val status: Int = 200,
    val response: String = "",
    val request: String? = null,
    val switchAccount: Boolean = false,
)

internal suspend fun doseApi(vararg replies: DoseExchange, test: suspend (ApiClient) -> Unit) {
    val origin = "https://api.example.test"
    val session = SessionManager(origin, null, Clock.System)
    session.signIn { TokenResponse("dose-fixture", 600) }
    val pending = ArrayDeque(replies.toList())
    val client = HttpClient(MockEngine) {
        configureApiClient()
        engine {
            addHandler { call ->
                val expected = pending.removeFirst()
                assertEquals(expected.method, call.method.value)
                assertEquals(expected.path, call.url.fullPath)
                assertEquals("Bearer dose-fixture", call.headers[HttpHeaders.Authorization])
                val body = call.body.toByteArray().decodeToString()
                if (expected.request == null) assertEquals("", body)
                else assertEquals(apiJson.parseToJsonElement(expected.request), apiJson.parseToJsonElement(body))
                if (expected.switchAccount) session.signIn { TokenResponse("second", 600) }
                respond(expected.response, HttpStatusCode.fromValue(expected.status),
                    headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
    }
    try {
        test(ApiClient(client, origin, session))
        assertTrue(pending.isEmpty(), "Missing requests: $pending")
    } finally {
        client.close()
    }
}
