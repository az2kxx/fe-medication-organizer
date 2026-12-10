package com.elcomp.medicationorganizer.features.organizers.data

import com.elcomp.medicationorganizer.core.network.ApiClient
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.network.apiJson
import com.elcomp.medicationorganizer.core.network.configureApiClient
import com.elcomp.medicationorganizer.core.session.SessionManager
import com.elcomp.medicationorganizer.core.session.SessionState
import com.elcomp.medicationorganizer.core.session.SignOutReason
import com.elcomp.medicationorganizer.features.auth.data.dto.TokenResponse
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.coroutines.runBlocking

class LiveAssignmentContractTest {
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun authenticatedCatalogAndCreateUseModelIdAndBodylessDefaultWritesUseAssignmentId() = runBlocking {
        val requests = mutableListOf<Pair<HttpMethod, String>>()
        withRepository(handler = { request ->
            assertEquals("Bearer fixture-token", request.headers[HttpHeaders.Authorization])
            val path = request.url.encodedPath
            requests += request.method to path
            when (path) {
                "/api/organizers" ->
                    respond("[${fixture("backend-layout-daily.json")}]", headers = jsonHeaders)
                "/api/user-organizers" -> {
                    assertEquals(
                        apiJson.parseToJsonElement(fixture("backend-create-assignment-request.json")),
                        apiJson.parseToJsonElement(request.body.toByteArray().decodeToString()),
                    )
                    respond(fixture("backend-created-assignment.json"), HttpStatusCode.Created, jsonHeaders)
                }
                "/api/user-organizers/me/67/default" -> {
                    assertTrue(request.body.toByteArray().isEmpty())
                    respond("", HttpStatusCode.NoContent)
                }
                else -> error("Unexpected path $path")
            }
        }) { repository, session ->
            assertEquals(ApiError.UNAUTHORIZED, assertFailsWith<ApiException> { repository.catalog() }.error)
            assertEquals(ApiError.UNAUTHORIZED, assertFailsWith<ApiException> { repository.assign(903, null) }.error)
            assertEquals(ApiError.UNAUTHORIZED, assertFailsWith<ApiException> { repository.setDefault(67, true) }.error)
            assertTrue(requests.isEmpty())

            session.signIn { TokenResponse("fixture-token", 60) }
            val model = repository.catalog().single()
            assertEquals(903L, model.id)
            assertEquals(listOf(1026L, 1098L), model.compartments.map { it.id })
            val created = repository.assign(model.id, " Podróż ")
            assertEquals(67L, created.id)
            assertEquals(model.id, created.organizerModelId)
            assertEquals("Podróż", created.displayName)
            assertTrue(created.active)
            assertFalse(created.isDefault)
            repository.setDefault(created.id, true)
            repository.setDefault(created.id, false)
            assertEquals(listOf(
                HttpMethod.Get to "/api/organizers",
                HttpMethod.Post to "/api/user-organizers",
                HttpMethod.Patch to "/api/user-organizers/me/67/default",
                HttpMethod.Delete to "/api/user-organizers/me/67/default",
            ), requests)
        }
    }

    @Test
    fun unnamedAssignmentOmitsOptionalNameAndRejectsResponseForAnotherModel() = runBlocking<Unit> {
        withRepository(handler = { request ->
            assertEquals(
                apiJson.parseToJsonElement("""{"organizerId":416}"""),
                apiJson.parseToJsonElement(request.body.toByteArray().decodeToString()),
            )
            respond(fixture("backend-created-assignment.json"), HttpStatusCode.Created, jsonHeaders)
        }) { repository, session ->
            session.signIn { TokenResponse("fixture-token", 60) }
            assertEquals(ApiError.INVALID_RESPONSE, assertFailsWith<ApiException> { repository.assign(416, "  ") }.error)
        }
    }

    @Test
    fun failedWritesPreserveBackendErrorsAndUnauthorizedEndsTheSession() = runBlocking {
        val statuses = ArrayDeque(listOf(
            HttpStatusCode.BadRequest, HttpStatusCode.NotFound, HttpStatusCode.Conflict, HttpStatusCode.Unauthorized,
        ))
        withRepository(handler = { respond("", statuses.removeFirst()) }) { repository, session ->
            session.signIn { TokenResponse("fixture-token", 60) }
            assertEquals(ApiError.INVALID_REQUEST, assertFailsWith<ApiException> { repository.setDefault(67, true) }.error)
            assertEquals(ApiError.NOT_FOUND, assertFailsWith<ApiException> { repository.assign(999, null) }.error)
            assertEquals(ApiError.CONFLICT, assertFailsWith<ApiException> { repository.setDefault(67, false) }.error)
            assertEquals(ApiError.UNAUTHORIZED, assertFailsWith<ApiException> { repository.setDefault(67, false) }.error)
            assertEquals(SessionState.SignedOut(SignOutReason.UNAUTHORIZED), session.state.value)
        }
    }

    private suspend fun withRepository(
        handler: MockRequestHandler,
        test: suspend (OrganizerLayoutRepository, SessionManager) -> Unit,
    ) {
        val origin = "https://organizers.test"
        val session = SessionManager(origin, null, Clock.System)
        val client = HttpClient(MockEngine) {
            configureApiClient()
            engine { addHandler(handler) }
        }
        try {
            test(OrganizerLayoutRepository(ApiClient(client, origin, session)), session)
        } finally {
            client.close()
        }
    }

    private fun fixture(file: String) = checkNotNull(javaClass.getResource("/fixtures/organizers/$file")).readText()
}
