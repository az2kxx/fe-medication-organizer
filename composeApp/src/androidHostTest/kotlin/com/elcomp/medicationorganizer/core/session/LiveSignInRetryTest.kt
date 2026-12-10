package com.elcomp.medicationorganizer.core.session

import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.features.auth.data.dto.LoginRequest
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class LiveSignInRetryTest {
    @Test
    fun temporaryFailureLeavesUserSignedOutUntilExplicitRetrySucceeds() = runBlocking {
        val attempts = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/auth/login") { exchange ->
            exchange.use {
                if (attempts.incrementAndGet() == 1) {
                    exchange.sendResponseHeaders(503, -1)
                } else {
                    val body = """{"accessToken":"live-retry-token","expiresInSeconds":60}""".encodeToByteArray()
                    exchange.responseHeaders.set("Content-Type", "application/json")
                    exchange.sendResponseHeaders(200, body.size.toLong())
                    exchange.responseBody.write(body)
                }
            }
        }
        server.start()
        try {
            val services = AppServices.create(ApiSettings.Live("http://127.0.0.1:${server.address.port}"))
            try {
                val login = LoginRequest("test@example.org", "example-password")
                val failure = assertFailsWith<ApiException> { services.signIn(login) }
                assertEquals(503, failure.statusCode)
                assertEquals(ApiError.SERVER, failure.error)
                assertTrue(failure.error.retryable)
                assertIs<SessionState.SignedOut>(services.session.state.value)
                assertNull(services.demo)
                assertEquals(1, attempts.get())

                services.signIn(login)
                assertEquals(2, attempts.get())
                assertIs<SessionState.SignedIn>(services.session.state.value)
                assertEquals("live-retry-token", services.session.requireSession().token)
            } finally {
                services.close()
            }
        } finally {
            server.stop(0)
        }
    }
}
