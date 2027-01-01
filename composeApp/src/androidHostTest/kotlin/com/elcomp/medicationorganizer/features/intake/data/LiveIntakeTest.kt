package com.elcomp.medicationorganizer.features.intake.data

import com.elcomp.medicationorganizer.core.demo.*
import com.elcomp.medicationorganizer.core.network.*
import com.elcomp.medicationorganizer.features.intake.presentation.DoseIntakeState
import com.elcomp.medicationorganizer.features.intake.presentation.IntakePhase
import com.elcomp.medicationorganizer.features.plan.data.LiveDoseReads
import kotlin.test.*
import kotlinx.coroutines.*

class LiveIntakeTest {
    private val dose = liveDoseJson("occurrence")
    private val record = liveDoseJson("report")
    private val body = liveDoseJson("report-request")
    private val day = "2026-10-30"
    private val history = "/api/intake?from=$day&to=$day"
    private val item = "/api/dose-occurrences/50"

    private val preflight = DoseExchange("GET", item, response = dose)

    @Test
    fun acceptsReceiptOnlyForThisDoseAndStatus() = runBlocking {
        val post = DoseExchange("POST", "$item/intake", 201, record, body)
        val command = apiJson.decodeFromString<RecordIntake>(body)
        doseApi(preflight, post) {
            assertEquals(90L, LiveIntakeRepository(it).recordIntake(50, command).id)
        }
        for (row in listOf(record.replace("50,", "51,"), record.replace("TAKEN", "SKIPPED"))) {
            doseApi(preflight, post.copy(response = row)) {
                assertEquals(ApiError.INVALID_RESPONSE, assertFailsWith<ApiException> {
                    LiveIntakeRepository(it).recordIntake(50, command)
                }.error)
            }
        }
    }

    @Test
    fun twoReportsForOneDoseNeedOnlyOneHistoryRequest() = runBlocking {
        val second = record.replace("90,", "91,").replace("TAKEN", "SKIPPED").replace("08:06", "08:07")
        doseApi(DoseExchange("GET", history, response = "[$record,$second]")) {
            val rows = LiveIntakeRepository(it).history(day, day)
            assertEquals(listOf(91L, 90L), rows.map { row -> row.record?.id })
            assertEquals(listOf(DoseStatus.SKIPPED, DoseStatus.TAKEN), rows.map { row -> row.occurrence.status })
            assertNull(rows.first().occurrence.doseAmountSnapshot)
            assertEquals("08:00", rows.first().occurrence.scheduledTime)
        }
    }

    @Test
    fun rejectsRepeatedRecordsWrongDatesAndAccountChanges() = runBlocking {
        for (invalid in listOf("$record,$record", record.replace(day, "2026-10-31"))) {
            doseApi(DoseExchange("GET", history, response = "[$invalid]")) {
                assertEquals(ApiError.INVALID_RESPONSE, assertFailsWith<ApiException> {
                    LiveIntakeRepository(it).history(day, day)
                }.error)
            }
        }
        doseApi(preflight.copy(switchAccount = true)) {
            assertFailsWith<ApiException> { LiveIntakeRepository(it).recordIntake(50, apiJson.decodeFromString(body)) }
        }
    }

    @Test
    fun staleDoseNeverGetsPostedAgain() = runBlocking {
        doseApi(preflight.copy(response = dose.replace("PENDING", "SKIPPED"))) {
            assertEquals(ApiError.CONFLICT, assertFailsWith<ApiException> {
                LiveIntakeRepository(it).recordIntake(50, apiJson.decodeFromString(body))
            }.error)
        }
    }

    @Test
    fun conflictOrLostWriteReadsStatusWithoutAnotherPost() = runBlocking {
        for (code in listOf(409, 504)) {
            doseApi(
                preflight, preflight,
                DoseExchange("POST", "$item/intake", code, request = body),
                DoseExchange("GET", item, response = dose.replace("PENDING", "TAKEN")),
            ) { api ->
                val occurrence = LiveDoseReads(api).occurrence(50)
                val repo = LiveIntakeRepository(api)
                val state = DoseIntakeState(occurrence, this, repo::recordIntake, repo::reloadIntakeOccurrence,
                    now = checkNotNull(apiJson.decodeFromString<RecordIntake>(body).occurredAt),
                    zoneId = "UTC", reconcileLostWrite = true)
                state.submit(IntakeStatus.TAKEN)
                state.submit(IntakeStatus.TAKEN)
                withTimeout(5_000) {
                    while (state.phase in listOf(IntakePhase.SAVING, IntakePhase.REFRESHING)) delay(5)
                }
                assertEquals(IntakePhase.CONFLICT, state.phase)
                assertEquals(DoseStatus.TAKEN, state.resolvedStatus)
            }
        }
    }
}
