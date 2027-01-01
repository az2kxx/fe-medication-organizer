package com.elcomp.medicationorganizer.features.plan.data

import com.elcomp.medicationorganizer.core.network.*
import com.elcomp.medicationorganizer.features.organizers.data.OrganizerLayoutRepository
import kotlin.test.*
import kotlinx.coroutines.runBlocking

class LivePlanTest {
    private val dose = liveDoseJson("occurrence")
    private val day = "/api/plan/daily?date=2026-10-30&userOrganizerId=7"
    private val week = "/api/plan/weekly?weekStart=2026-10-26&userOrganizerId=7"

    private fun daily(rows: String) = """{"date":"2026-10-30","groups":[
        {"time":"08:00:00","timeOfDay":"MORNING","doses":[$rows]}]}"""
    private val days = (0..6).map {
        val date = com.elcomp.medicationorganizer.core.time.shiftDate("2026-10-26", it)
        if (it == 4) daily(dose) else """{"date":"$date","groups":[]}"""
    }
    private fun weekly(rows: List<String>) =
        """{"weekStart":"2026-10-26","weekEnd":"2026-11-01","days":[${rows.joinToString()}]}"""

    @Test
    fun dayWeekAndDetailUseAssignmentAndKeepLocalTime() = runBlocking {
        doseApi(
            DoseExchange("GET", day, response = daily(dose)),
            DoseExchange("GET", week, response = weekly(days)),
            DoseExchange("GET", "/api/dose-occurrences/50", response = dose),
        ) { api ->
            val reads = LiveDoseReads(api)
            val plans = LivePlanRepository(reads, OrganizerLayoutRepository(api))
            val item = plans.dailyPlan("2026-10-30", 7).single()
            assertEquals("08:00", item.scheduledTime)
            assertEquals("0.25", item.doseAmountSnapshot?.content)
            assertEquals(item, plans.weeklyPlan("2026-10-26", 7).single())
            assertEquals(item, reads.occurrence(50))
        }
    }

    @Test
    fun sameSlotCanHaveTwoDosesAndAnUnspecifiedAmount() = runBlocking {
        val other = dose.replace("50,", "51,").replace("0.25", "null").replace("\"ML\"", "null")
        doseApi(DoseExchange("GET", day, response = daily("$dose,$other"))) {
            val rows = LiveDoseReads(it).plan("2026-10-30", 7, false)
            assertEquals(listOf(50L, 51L), rows.map { row -> row.id })
            assertNull(rows.last().doseAmountSnapshot)
        }
    }

    @Test
    fun rejectsIncompleteOrReorderedWeeksAndInvalidRequests() = runBlocking {
        for (rows in listOf(days.dropLast(1), days.reversed())) {
            doseApi(DoseExchange("GET", week, response = weekly(rows))) {
                assertEquals(ApiError.INVALID_RESPONSE, assertFailsWith<ApiException> {
                    LiveDoseReads(it).plan("2026-10-26", 7, true)
                }.error)
            }
        }
        doseApi {
            for (first in listOf("2026-02-29", "2026-10-30")) {
                assertEquals(ApiError.INVALID_REQUEST, assertFailsWith<ApiException> {
                    LiveDoseReads(it).plan(first, 7, true)
                }.error)
            }
        }
    }

    @Test
    fun refusesOtherAssignmentsInvalidDatesAndDuplicates() = runBlocking {
        for (row in listOf(
            dose.replace(": 7,", ": 8,"), dose.replace(": 7,", ": null,"),
            dose.replace("10-30", "10-31"), dose.replace("08:00", "25:00"),
            dose.replace("0.25", "-1"), dose.replace("MORNING", "EVENING"),
            dose.replace("08:00", "09:00"), dose.replace("0.25", "null"), "$dose,$dose",
        )) {
            doseApi(DoseExchange("GET", day, response = daily(row))) {
                assertEquals(ApiError.INVALID_RESPONSE, assertFailsWith<ApiException> {
                    LiveDoseReads(it).plan("2026-10-30", 7, false)
                }.error)
            }
        }
    }

    @Test
    fun emptyIsDistinctFromMissingOrExpired() = runBlocking {
        doseApi(DoseExchange("GET", day, response = """{"date":"2026-10-30","groups":[]}""")) {
            assertTrue(LiveDoseReads(it).plan("2026-10-30", 7, false).isEmpty())
        }
        for (code in listOf(400, 401, 403, 404, 409, 504)) {
            doseApi(DoseExchange("GET", day, code)) {
                assertEquals(code, assertFailsWith<ApiException> {
                    LiveDoseReads(it).plan("2026-10-30", 7, false)
                }.statusCode)
            }
        }
    }
}
