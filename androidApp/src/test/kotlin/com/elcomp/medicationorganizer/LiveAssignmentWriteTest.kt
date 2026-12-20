package com.elcomp.medicationorganizer

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.elcomp.medicationorganizer.app.App
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.features.auth.data.dto.LoginRequest
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import kotlin.concurrent.thread
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "pl-rPL-w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveAssignmentWriteTest {
    @get:Rule
    val ui = createAndroidComposeRule<MainActivity>()

    @Test
    fun leavingDuringCreateAndRetryingTheReadDoesNotCreateASecondOrganizer() {
        val posts = AtomicInteger()
        val changes = AtomicInteger()
        val missedRead = AtomicBoolean(false)
        val receivedCreate = CountDownLatch(1)
        val releaseCreate = CountDownLatch(1)
        val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val time = "2026-11-02T09:00:00Z"
        val model = """{"id":8,"name":"Model A","productCode":"ELC-A","daysCovered":1,"compartmentsPerDay":1,
            "description":null,"qrCode":null,"active":true,"createdAt":"$time","updatedAt":"$time","compartments":[]}"""
        val listener = thread(name = "assignment-write-fixture", isDaemon = true) {
            try {
                while (!server.isClosed) server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
                    val (method, path) = reader.readLine().split(' ')
                    val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }
                        .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
                    repeat(headers["content-length"]?.toInt() ?: 0) { reader.read() }
                    val (status, json) = when (method to path) {
                        "POST" to "/api/auth/login" -> 200 to """{"accessToken":"fixture","expiresInSeconds":3600}"""
                        "GET" to "/api/organizers" -> 200 to "[$model]"
                        "GET" to "/api/user-organizers/me" -> when {
                            posts.get() == 0 -> 200 to "[]"
                            !missedRead.getAndSet(true) -> 503 to ""
                            else -> 200 to """[{"id":93,"userId":1,"organizerId":8,"displayName":"Dom","active":true,
                                "isDefault":${changes.get() > 0},"assignedAt":"$time"}]"""
                        }
                        "POST" to "/api/user-organizers" -> {
                            posts.incrementAndGet()
                            receivedCreate.countDown()
                            releaseCreate.await(10, TimeUnit.SECONDS)
                            // The backend persisted the request but the client did not receive its acknowledgement.
                            503 to ""
                        }
                        "PATCH" to "/api/user-organizers/me/93/default" -> {
                            changes.incrementAndGet()
                            204 to ""
                        }
                        else -> 404 to ""
                    }
                    val bytes = json.toByteArray()
                    val header = "HTTP/1.1 $status test\r\nContent-Type: application/json\r\n" +
                        "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                    socket.getOutputStream().apply {
                        write(header.toByteArray(Charsets.US_ASCII))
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
            ui.activityRule.scenario.onActivity { it.setContent { App(services, false) } }
            click("tab-organizer")
            click("live-assignment-add")
            click("live-model-8")
            val name = ui.onNodeWithTag("live-assignment-name").performScrollTo()
            name.performTextReplacement("💊".repeat(255))
            ui.onNodeWithTag("live-assignment-create").assertIsEnabled()
            name.performTextReplacement("💊".repeat(256))
            ui.onNodeWithTag("live-assignment-create").assertIsNotEnabled()
            name.performTextReplacement("Dom")
            click("live-assignment-create")
            assertTrue(receivedCreate.await(5, TimeUnit.SECONDS))
            click("tab-medications")
            click("tab-organizer")
            ui.onNodeWithTag("live-assignment-create").assertDoesNotExist()
            releaseCreate.countDown()

            ui.waitUntil(5_000) { ui.onAllNodes(hasText("Spróbuj ponownie")).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("live-assignment-notice").assertExists()
            ui.onNodeWithTag("live-assignment-add").assertDoesNotExist()
            ui.onNodeWithText("Spróbuj ponownie").performScrollTo().performClick()
            click("live-assignment-93")
            click("live-default-toggle")
            ui.waitUntil(5_000) { ui.onAllNodes(hasText("Dom · domyślna")).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(1, posts.get())
            assertEquals(1, changes.get())
        } finally {
            releaseCreate.countDown()
            ui.activityRule.scenario.onActivity { it.setContent {} }
            services.close()
            server.close()
            listener.join(1_000)
        }
    }

    private fun click(tag: String) {
        ui.waitUntil(5_000) { ui.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
        val node = ui.onNodeWithTag(tag)
        if (tag.startsWith("tab-")) node.performClick() else node.performScrollTo().performClick()
    }
}
