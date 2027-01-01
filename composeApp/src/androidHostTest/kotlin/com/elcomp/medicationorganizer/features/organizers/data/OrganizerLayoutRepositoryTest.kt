package com.elcomp.medicationorganizer.features.organizers.data

import com.elcomp.medicationorganizer.core.demo.DEMO_MODEL_7X3_ID
import com.elcomp.medicationorganizer.core.demo.DEMO_MODEL_DAILY_ID
import com.elcomp.medicationorganizer.core.demo.TimeOfDay
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.core.network.demoAccountLogin
import com.elcomp.medicationorganizer.features.organizers.domain.layoutRows
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OrganizerLayoutRepositoryTest {
    @Test
    fun liveReadsTheAuthenticatedModelAndPreservesBackendCompartmentIdentityAndTimes() = runBlocking<Unit> {
        val tokenValid = AtomicBoolean(true)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            exchange.use {
                val response = when {
                    it.requestMethod == "POST" && it.requestURI.path == "/api/auth/login" ->
                        """{"accessToken":"fixture-token","expiresInSeconds":60}"""
                    !tokenValid.get() || it.requestMethod != "GET" ||
                        it.requestHeaders.getFirst("Authorization") != "Bearer fixture-token" -> {
                        it.sendResponseHeaders(401, -1)
                        return@use
                    }
                    it.requestURI.path == "/api/user-organizers/me" -> fixture("backend-my-assignments.json")
                    it.requestURI.path == "/api/organizers/416" -> fixture("backend-layout-two-days.json")
                    it.requestURI.path == "/api/organizers/903" -> fixture("backend-layout-daily.json")
                    else -> {
                        it.sendResponseHeaders(404, -1)
                        return@use
                    }
                }.encodeToByteArray()
                it.responseHeaders.set("Content-Type", "application/json")
                it.sendResponseHeaders(200, response.size.toLong())
                it.responseBody.write(response)
            }
        }
        server.start()
        val services = AppServices.create(ApiSettings.Live("http://127.0.0.1:${server.address.port}"))
        try {
            assertEquals(ApiError.UNAUTHORIZED, assertFailsWith<ApiException> {
                services.organizerLayouts.assignedOrganizers()
            }.error)
            services.signIn(demoAccountLogin())
            val assignments = services.organizerLayouts.assignedOrganizers()
            assertEquals(listOf(51L, 67L), assignments.map { it.id })
            assertEquals(listOf(416L, 416L), assignments.map { it.organizerModelId })
            assertEquals(listOf("Dom", null), assignments.map { it.displayName })
            assertEquals(listOf(true, false), assignments.map { it.active })
            assertEquals(listOf(true, false), assignments.map { it.isDefault })
            val model = services.organizerLayouts.model(assignments.first().organizerModelId)
            val rows = model.copy(compartments = model.compartments.reversed()).layoutRows()
            assertEquals(2, model.daysCovered)
            assertEquals(listOf(6, 7), rows.map { it.dayOfWeek })
            assertEquals(listOf(723L, 501L, 836L, 458L), rows.flatMap { row -> row.compartments.map { it.id } })
            assertEquals(listOf(TimeOfDay.MORNING, TimeOfDay.EVENING, TimeOfDay.NOON, TimeOfDay.NIGHT),
                model.compartments.map { it.timeOfDay })
            assertEquals(listOf("06:30:00", "19:00:00", null, null), model.compartments.map { it.timeFrom })
            assertEquals(listOf("08:45:00", null, "13:15:30", null), model.compartments.map { it.timeTo })
            assertTrue(model.compartments.all { it.label.isEmpty() })

            val daily = services.organizerLayouts.model(903)
            assertEquals(listOf(1026L, 1098L), daily.layoutRows().single().compartments.map { it.id })
            assertTrue(daily.compartments.all { it.dayOfWeek == null })
            assertNull(daily.compartments.last().timeOfDay)
            assertEquals(ApiError.NOT_FOUND, assertFailsWith<ApiException> { services.organizerLayouts.model(999) }.error)
            tokenValid.set(false)
            val denied = assertFailsWith<ApiException> { services.organizerLayouts.assignedOrganizers() }
            assertEquals(ApiError.UNAUTHORIZED, denied.error)
            assertEquals(401, denied.statusCode)
        } finally {
            services.close()
            server.stop(0)
        }
    }

    @Test
    fun mockUsesTheSameProtectedLayoutReadAndRetainsIdsUsedByThePlan() = runBlocking<Unit> {
        val services = AppServices.create()
        try {
            val layouts = services.organizerLayouts
            assertEquals(ApiError.UNAUTHORIZED, assertFailsWith<ApiException> { layouts.model(DEMO_MODEL_7X3_ID) }.error)
            services.signIn(demoAccountLogin())
            assertEquals(requireNotNull(services.assignments).list(), layouts.assignedOrganizers())
            for (id in listOf(DEMO_MODEL_7X3_ID, DEMO_MODEL_DAILY_ID)) {
                val catalog = requireNotNull(services.organizers).model(id)
                val layout = layouts.model(id)
                assertEquals(catalog.compartments.map { it.copy(label = "") }, layout.compartments)
                assertEquals(catalog.daysCovered, layout.daysCovered)
                assertEquals(catalog.compartmentsPerDay, layout.compartmentsPerDay)
            }
        } finally {
            services.close()
        }
    }

    @Test
    fun liveCodeLookupUsesOneAuthenticatedParameterAndOnlyMaps404ToNoResult() = runBlocking<Unit> {
        val code = "ELC/A?x=1&y=+%#2"
        val daily = fixture("backend-layout-daily.json")
            .replace("\"qrCode\": null", "\"qrCode\": \"${code.lowercase()}\"")
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            exchange.use {
                val (status, json) = when {
                    it.requestURI.path == "/api/auth/login" -> 200 to """{"accessToken":"fixture","expiresInSeconds":60}"""
                    it.requestHeaders.getFirst("Authorization") != "Bearer fixture" -> 401 to ""
                    it.requestMethod != "GET" || it.requestURI.path != "/api/organizers" -> 400 to ""
                    else -> when (it.requestURI.rawQuery) {
                        "qrCode=ELC%2FA%3Fx%3D1%26y%3D%2B%25%232", "productCode=EXAMPLE%2D1x2" -> 200 to daily
                        "qrCode=missing", "productCode=missing" -> 404 to ""
                        "qrCode=broken" -> 503 to ""
                        "productCode=list" -> 200 to "[$daily]"
                        "qrCode=wrong", "productCode=wrong" -> 200 to daily
                        else -> 400 to ""
                    }
                }
                val bytes = json.encodeToByteArray()
                it.responseHeaders.set("Content-Type", "application/json")
                it.sendResponseHeaders(status, bytes.size.toLong())
                it.responseBody.write(bytes)
            }
        }
        server.start()
        val services = AppServices.create(ApiSettings.Live("http://127.0.0.1:${server.address.port}"))
        try {
            val repo = services.organizerLayouts
            assertEquals(ApiError.UNAUTHORIZED, assertFailsWith<ApiException> { repo.findByQrCode(code) }.error)
            services.signIn(demoAccountLogin())
            val model = checkNotNull(repo.findByProductCode(" EXAMPLE-1x2 "))
            assertEquals(903L, model.id)
            assertEquals(model, repo.findByQrCode(" $code "))
            assertNull(repo.findByQrCode("missing"))
            assertNull(repo.findByProductCode("missing"))
            assertEquals(ApiError.SERVER, assertFailsWith<ApiException> { repo.findByQrCode("broken") }.error)
            for (bad in listOf("list", "wrong")) {
                assertEquals(ApiError.INVALID_RESPONSE, assertFailsWith<ApiException> { repo.findByProductCode(bad) }.error)
            }
            assertEquals(ApiError.INVALID_RESPONSE, assertFailsWith<ApiException> { repo.findByQrCode("wrong") }.error)
            assertEquals(ApiError.INVALID_REQUEST, assertFailsWith<ApiException> { repo.findByProductCode(" ") }.error)
        } finally {
            services.close()
            server.stop(0)
        }
    }

    private fun fixture(file: String): String =
        checkNotNull(javaClass.getResourceAsStream("/fixtures/organizers/$file")).bufferedReader().use { it.readText() }
}
