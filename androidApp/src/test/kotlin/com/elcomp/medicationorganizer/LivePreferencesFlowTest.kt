package com.elcomp.medicationorganizer

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.elcomp.medicationorganizer.app.App
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.core.session.SessionTokenStore
import com.elcomp.medicationorganizer.features.auth.data.dto.LoginRequest
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "pl-rPL-w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LivePreferencesFlowTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun partialSaveShowsAnErrorAndConfirmedRetrySurvivesAFailedReadAndRestart() {
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val flags = mutableSetOf<String>()
        val paths = CopyOnWriteArrayList<String>()
        var failNextRead = true
        var textScale = 250
        var writes = 0
        val listener = thread(name = "live-preferences-test", isDaemon = true) {
            try {
                while (!server.isClosed) server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
                    val (method, path) = reader.readLine().split(' ')
                    val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }
                        .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
                    repeat(headers["content-length"]?.toInt() ?: 0) { reader.read() }
                    paths.add("$method $path")
                    var status = "200 OK"
                    val response = when {
                        method == "POST" && path == "/api/auth/login" ->
                            """{"accessToken":"test-preferences","expiresInSeconds":3600}"""
                        headers["authorization"] != "Bearer test-preferences" -> {
                            status = "401 Unauthorized"
                            ""
                        }
                        method == "GET" && path == "/api/preferences/me" -> {
                            if (failNextRead) {
                                failNextRead = false
                                status = "503 Service Unavailable"
                            }
                            """{"id":7,"userId":4,"simplifiedMode":${"simplified-mode" in flags},
                                "highContrast":${"high-contrast" in flags},"textScale":$textScale,"updatedAt":"2026-11-27T12:00:00Z"}"""
                        }
                        method == "PATCH" && path in setOf("/api/preferences/me/simplified-mode", "/api/preferences/me/high-contrast") -> {
                            writes++
                            if (writes == 2) {
                                status = "503 Service Unavailable"
                            } else {
                                flags.add(path.substringAfterLast('/'))
                                status = "204 No Content"
                                if (writes == 3) {
                                    // The retry was persisted. Its verification GET fails once while
                                    // another device changes a field left untouched by this user.
                                    failNextRead = true
                                    textScale = 275
                                }
                            }
                            ""
                        }
                        else -> {
                            status = "404 Not Found"
                            ""
                        }
                    }.encodeToByteArray()
                    val header = "HTTP/1.1 $status\r\nContent-Type: application/json\r\n" +
                        "Content-Length: ${response.size}\r\nConnection: close\r\n\r\n"
                    socket.getOutputStream().apply {
                        write(header.toByteArray(Charsets.US_ASCII))
                        write(response)
                        flush()
                    }
                }
            } catch (closed: SocketException) {
                if (!server.isClosed) throw closed
            }
        }
        val origin = ApiSettings.Live("http://127.0.0.1:${server.localPort}")
        val store = object : SessionTokenStore {
            var bytes: ByteArray? = null
            override suspend fun read() = bytes
            override suspend fun write(bytes: ByteArray) { this.bytes = bytes }
            override suspend fun clear() { bytes = null }
        }
        var services = AppServices.create(origin, store)
        try {
            runBlocking { services.signIn(LoginRequest("owner@example.test", "fixture-password")) }
            show(services)
            click("today-open-settings")
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText("Spróbuj ponownie")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Spróbuj ponownie").performScrollTo().performClick()
            waitFor("preferences-text-250")
            compose.onNodeWithTag("navigation-open-profile").assertDoesNotExist()
            // LIVE has no plan routes yet, so Settings offer no reminders (FE-18).
            compose.onNodeWithTag("reminders-enable").assertDoesNotExist()
            compose.onNodeWithTag("preferences-text-250").performScrollTo().assertIsSelected()

            click("preferences-simplified")
            click("preferences-high-contrast")
            click("preferences-save")
            val error = "Nie udało się zapisać wszystkich zmian. Sprawdź ustawienia i spróbuj ponownie."
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText(error)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("preferences-saved").assertDoesNotExist()
            val writesSoFar = paths.filter { it.startsWith("PATCH") }
            assertEquals(2, writesSoFar.size)
            val saved = tagFor(writesSoFar.first())
            val remaining = tagFor(writesSoFar.last())
            compose.onNodeWithTag(saved).performScrollTo().assertIsOn()
            compose.onNodeWithTag(remaining).performScrollTo().assertIsOff()
            compose.onNodeWithTag("preferences-save").performScrollTo().assertIsNotEnabled()

            click(remaining)
            click("preferences-save")
            waitFor("preferences-saved")
            compose.onNodeWithText(error).assertDoesNotExist()
            compose.onNodeWithTag("preferences-text-275").performScrollTo().assertIsSelected()
            assertEquals(listOf(writesSoFar.last(), "GET /api/preferences/me", "GET /api/preferences/me"), paths.takeLast(3))

            compose.activityRule.scenario.onActivity { it.setContent {} }
            compose.waitForIdle()
            services.close()
            services = AppServices.create(origin, store)
            show(services)
            waitFor("simplified-live-plan")
            click("today-open-settings")
            waitFor("preferences-high-contrast")
            compose.onNodeWithTag("preferences-high-contrast").performScrollTo().assertIsOn()
            compose.onNodeWithTag("preferences-simplified").performScrollTo().assertIsOn()
            compose.onNodeWithTag("preferences-text-275").performScrollTo().assertIsSelected().assertIsEnabled()
            assertEquals(1, paths.count { it == "POST /api/auth/login" })
            assertEquals(0, paths.count { "/api/users" in it || "/text-scale" in it })
        } finally {
            compose.activityRule.scenario.onActivity { it.setContent {} }
            services.close()
            server.close()
            listener.join(2_000)
        }
    }

    private fun tagFor(request: String) = when (request.substringAfterLast('/')) {
        "simplified-mode" -> "preferences-simplified"
        "high-contrast" -> "preferences-high-contrast"
        else -> error("Unexpected write $request")
    }

    private fun show(services: AppServices) {
        compose.activityRule.scenario.onActivity { it.setContent { App(services, false) } }
        waitFor("today-open-settings")
    }

    private fun waitFor(tag: String) {
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun click(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()
}
