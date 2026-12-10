package com.elcomp.medicationorganizer.features.intake.presentation

import androidx.compose.runtime.saveable.SaverScope
import com.elcomp.medicationorganizer.core.demo.DoseOccurrence
import com.elcomp.medicationorganizer.core.demo.DoseStatus
import com.elcomp.medicationorganizer.core.demo.IntakeRecord
import com.elcomp.medicationorganizer.core.demo.IntakeStatus
import com.elcomp.medicationorganizer.core.demo.RecordIntake
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonPrimitive

class DoseIntakeStateTest {
    @Test
    fun pendingWriteLocksTheDraftAndIgnoresFurtherSubmitEvents() = runBlocking {
        val release = CompletableDeferred<Unit>()
        val posts = mutableListOf<Pair<Long, RecordIntake>>()
        var changes = 0
        val state = form(onChanged = { changes++ }, record = { id, request ->
            posts += id to request
            release.await()
            receipt(id, request)
        })
        try {
            state.editNote("po śniadaniu")
            state.submit(IntakeStatus.TAKEN)
            state.submit(IntakeStatus.SKIPPED)
            assertFalse(state.editable)
            assertEquals(IntakePhase.SAVING, state.phase)
            withTimeout(5_000) { while (posts.isEmpty()) yield() }
            state.editNote("druga próba")
            state.submit(IntakeStatus.TAKEN)
            assertEquals("po śniadaniu", state.note)
            assertEquals(listOf(dose.id to RecordIntake(IntakeStatus.TAKEN, now, "po śniadaniu")), posts)
            assertEquals(0, changes)
        } finally {
            release.complete(Unit)
        }
        state.await(IntakePhase.RECORDED)
        state.submit(IntakeStatus.SKIPPED)
        yield()
        assertEquals(1, posts.size)
        assertEquals(1, changes)
    }

    @Test
    fun networkFailurePreservesTheEditedLocalTimeAndRequiresAnExplicitRetry() = runBlocking {
        val posts = mutableListOf<Pair<Long, RecordIntake>>()
        val state = form(record = { id, request ->
            posts += id to request
            if (posts.size == 1) throw ApiException(ApiError.NETWORK)
            receipt(id, request)
        })
        state.editDate("2026-07-20")
        state.editTime("00:15")
        state.editNote("pominięto na wyjeździe")
        state.submit(IntakeStatus.SKIPPED)
        state.await(IntakePhase.SAVE_FAILED)
        val expected = dose.id to RecordIntake(
            IntakeStatus.SKIPPED, Instant.parse("2026-07-19T22:15:00Z"), "pominięto na wyjeździe",
        )
        assertEquals(listOf(expected), posts)
        assertEquals("2026-07-20", state.date)
        assertEquals("00:15", state.time)
        assertEquals("pominięto na wyjeździe", state.note)
        state.submit(IntakeStatus.SKIPPED)
        state.await(IntakePhase.RECORDED)
        assertEquals(listOf(expected, expected), posts)
    }

    @Test
    fun conflictRetriesOnlyTheExactOccurrenceReadAndShowsItsAuthoritativeStatus() = runBlocking {
        var writes = 0
        val reads = mutableListOf<DoseOccurrence>()
        val state = form(
            record = { _, _ ->
                writes++
                throw ApiException(ApiError.CONFLICT, 409)
            },
            reload = { target ->
                reads += target
                if (reads.size == 1) throw ApiException(ApiError.TIMEOUT)
                target.copy(status = DoseStatus.SKIPPED)
            },
        )
        state.submit(IntakeStatus.TAKEN)
        state.await(IntakePhase.REFRESH_FAILED)
        assertEquals(listOf(dose), reads)
        assertFalse(state.editable)
        state.submit(IntakeStatus.TAKEN)
        state.retryRefresh()
        state.await(IntakePhase.CONFLICT)
        assertEquals(DoseStatus.SKIPPED, state.resolvedStatus)
        state.retryRefresh()
        state.submit(IntakeStatus.TAKEN)
        yield()
        assertEquals(1, writes)
        assertEquals(listOf(dose, dose), reads)
        assertFalse(state.editable)
    }

    @Test
    fun conflictNeverReopensSubmissionEvenIfTheRefreshedOccurrenceIsPendingOrMissing() = runBlocking {
        for (reloaded in listOf(dose, null)) {
            var writes = 0
            val state = form(
                record = { _, _ ->
                    writes++
                    throw ApiException(ApiError.CONFLICT, 409)
                },
                reload = { reloaded },
            )
            state.submit(IntakeStatus.TAKEN)
            state.await(if (reloaded == null) IntakePhase.UNAVAILABLE else IntakePhase.CONFLICT)
            assertEquals(reloaded?.status, state.resolvedStatus)
            assertFalse(state.editable)
            state.submit(IntakeStatus.SKIPPED)
            yield()
            assertEquals(1, writes)
        }
    }

    @Test
    fun vanishedOccurrenceClosesTheFormWithoutRetryingTheWrite() = runBlocking {
        var writes = 0
        var changes = 0
        val state = form(
            record = { _, _ ->
                writes++
                throw ApiException(ApiError.NOT_FOUND, 404)
            },
            onChanged = { changes++ },
        )
        state.submit(IntakeStatus.TAKEN)
        state.await(IntakePhase.UNAVAILABLE)
        state.submit(IntakeStatus.SKIPPED)
        state.retryRefresh()
        yield()
        assertFalse(state.editable)
        assertEquals(1, writes)
        assertEquals(1, changes)
    }

    @Test
    fun restoringAnInFlightWriteAllowsOnlyAReadAndRestoringATerminalResultKeepsItClosed() = runBlocking {
        val release = CompletableDeferred<Unit>()
        var writes = 0
        var reads = 0
        fun create(at: Instant, zone: String) = DoseIntakeState(
            dose, this,
            record = { id, request ->
                writes++
                release.await()
                receipt(id, request)
            },
            reload = {
                reads++
                dose.copy(status = DoseStatus.TAKEN)
            },
            now = at, zoneId = zone,
        )
        val saver = DoseIntakeState.saver(::create)
        val saverScope = object : SaverScope {
            override fun canBeSaved(value: Any) = true
        }
        fun restore(state: DoseIntakeState): DoseIntakeState = with(saver) {
            assertNotNull(restore(assertNotNull(saverScope.save(state))))
        }

        val original = create(now, "Europe/Warsaw")
        val restored = try {
            original.editNote("Po posiłku")
            original.submit(IntakeStatus.TAKEN)
            assertEquals(IntakePhase.SAVING, original.phase)
            restore(original)
        } finally {
            release.complete(Unit)
        }
        assertEquals(IntakePhase.REFRESH_FAILED, restored.phase)
        assertEquals("Po posiłku", restored.note)
        restored.submit(IntakeStatus.SKIPPED)
        assertEquals(0, reads)
        original.await(IntakePhase.RECORDED)
        restored.retryRefresh()
        restored.await(IntakePhase.CONFLICT)
        val terminal = restore(restored)
        assertEquals(IntakePhase.CONFLICT, terminal.phase)
        assertEquals(DoseStatus.TAKEN, terminal.resolvedStatus)
        terminal.submit(IntakeStatus.SKIPPED)
        terminal.retryRefresh()
        yield()
        assertEquals(1, writes)
        assertEquals(1, reads)
    }

    @Test
    fun invalidCalendarValuesAndAmbiguousOrNonexistentEditedTimesNeverReachTheRepository() = runBlocking {
        var posts = 0
        val state = form(record = { id, request ->
            posts++
            receipt(id, request)
        })
        for ((date, time) in listOf(
            "2026-02-30" to "09:15", "2026-11-02" to "24:01",
            "2026-03-29" to "02:30", "2026-10-25" to "02:30",
        )) {
            state.editDate(date)
            state.editTime(time)
            state.submit(IntakeStatus.TAKEN)
            assertEquals(IntakePhase.INVALID_TIME, state.phase, "$date $time in Europe/Warsaw")
        }
        yield()
        assertEquals(0, posts)
    }

    @Test
    fun bothOriginalInstantsDuringTheRepeatedHourSurviveAnUneditedClockField() = runBlocking {
        for (instant in listOf(Instant.parse("2026-10-25T00:30:17Z"), Instant.parse("2026-10-25T01:30:21Z"))) {
            val posts = mutableListOf<RecordIntake>()
            val state = form(at = instant, record = { id, request ->
                posts += request
                receipt(id, request)
            })
            assertEquals("2026-10-25", state.date)
            assertEquals("02:30", state.time)
            state.submit(IntakeStatus.SKIPPED)
            state.await(IntakePhase.RECORDED)
            assertEquals(listOf(RecordIntake(IntakeStatus.SKIPPED, instant)), posts)
        }
    }

    @Test
    fun changingTheClockBackToTheRepeatedHourCannotReuseTheOriginalInstant() = runBlocking {
        var posts = 0
        val state = form(at = Instant.parse("2026-10-25T01:30:09Z"), record = { id, request ->
            posts++
            receipt(id, request)
        })
        state.editTime("02:40")
        state.editTime("02:30")
        state.submit(IntakeStatus.TAKEN)
        assertEquals(IntakePhase.INVALID_TIME, state.phase)
        assertEquals(0, posts)
    }

    private fun CoroutineScope.form(
        at: Instant = now,
        record: suspend (Long, RecordIntake) -> IntakeRecord,
        reload: suspend (DoseOccurrence) -> DoseOccurrence? = { error("Unexpected refresh") },
        onChanged: () -> Unit = {},
    ) = DoseIntakeState(dose, this, record, reload, now = at, zoneId = "Europe/Warsaw", onChanged = onChanged)

    private suspend fun DoseIntakeState.await(expected: IntakePhase) {
        withTimeout(5_000) { while (phase != expected) yield() }
    }

    private fun receipt(id: Long, request: RecordIntake) =
        IntakeRecord(71L, id, request.status, request.occurredAt, now, request.note)

    private val now = Instant.parse("2026-11-02T09:37:46Z")
    private val dose = DoseOccurrence(
        id = 81L, medicationId = 23L, medicationName = "Lek próbny", userOrganizerId = 5L,
        compartmentDefinitionId = 12L, scheduledDate = "2026-11-02", scheduledTime = "08:00",
        doseAmountSnapshot = JsonPrimitive(1), doseUnitSnapshot = "tabletka", status = DoseStatus.PENDING,
    )
}
