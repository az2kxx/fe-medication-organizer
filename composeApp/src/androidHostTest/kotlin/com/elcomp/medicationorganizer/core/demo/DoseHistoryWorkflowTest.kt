package com.elcomp.medicationorganizer.core.demo

import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.core.network.MockScenario
import com.elcomp.medicationorganizer.features.organizers.data.AssignOrganizerRequest
import com.elcomp.medicationorganizer.features.organizers.data.UpdateOrganizerAssignment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive

class DoseHistoryWorkflowTest {
    @Test
    fun bothReadAndUnvisitedPastDatesUseOriginalInputsAfterMedicationAndScheduleEdits() = withEmptyDemo { services, demo ->
        val medication = demo.createMedication(CreateMedication("Stara nazwa", JsonPrimitive(0.25), "ml", "2026-10-30"))
        val daily = ReplaceSchedule("2026-10-30", (1..7).toSet(), listOf(ScheduleTime("08:00")), userOrganizerId = 1)
        demo.replaceSchedule(medication.id, daily)
        val pending = demo.dailyPlan("2026-10-30").single()
        val dose = demo.dailyPlan("2026-10-31").single()
        val at = Instant.parse("2026-11-01T01:05:00Z")
        val record = demo.recordIntake(dose.id, RecordIntake(IntakeStatus.TAKEN, at, "Zgłoszenie demo"))

        val assignments = assertNotNull(services.assignments)
        val other = assignments.assign(AssignOrganizerRequest(DEMO_MODEL_7X3_ID, "Druga"))
        demo.updateMedication(medication.id, UpdateMedication("Nowa nazwa", JsonPrimitive(2), "mg", "2026-10-30"))
        demo.replaceSchedule(medication.id, daily.copy(userOrganizerId = other.id, times = listOf(ScheduleTime("22:00"))))
        demo.updateMedicationStatus(medication.id, UpdateMedicationStatus(MedicationStatus.SUSPENDED))
        assignments.update(1, UpdateOrganizerAssignment(null, active = false, isDefault = false))

        val rows = demo.doseHistory("2026-10-30", "2026-11-01")
        assertEquals(listOf("2026-11-01", "2026-10-31", "2026-10-30"), rows.map { it.occurrence.scheduledDate })
        assertEquals(listOf(null, record, null), rows.map { it.record })
        assertEquals(pending, rows.last().occurrence)
        assertEquals(dose.copy(status = DoseStatus.TAKEN), rows[1].occurrence)
        assertTrue(rows.all {
            val snapshot = it.occurrence
            snapshot.medicationName == "Stara nazwa" && snapshot.doseAmountSnapshot?.content == "0.25" &&
                snapshot.doseUnitSnapshot == "ml" && snapshot.scheduledTime == "08:00" && snapshot.userOrganizerId == 1L
        })
        assertEquals(DoseStatus.PENDING, rows.first().occurrence.status)
        assignments.remove(1)
        demo.updateMedicationStatus(medication.id, UpdateMedicationStatus(MedicationStatus.INACTIVE))
        assertEquals(rows, demo.doseHistory("2026-10-30", "2026-11-01"))
        assertEquals(listOf(record), demo.intakeHistory("2026-10-30", "2026-11-01"))
        assertEquals(listOf(rows[1]), demo.doseHistory("2026-10-31", "2026-10-31"))
    }

    @Test
    fun combinesOrganizersAndOrdersByScheduledTimeWithoutInventingDeclarations() = withEmptyDemo { services, demo ->
        val other = assertNotNull(services.assignments).assign(AssignOrganizerRequest(DEMO_MODEL_7X3_ID, "Druga"))
        for (organizerId in listOf(other.id, DEMO_ORGANIZER_ID)) {
            val med = demo.createMedication(CreateMedication("Lek", JsonPrimitive(1), "ml"))
            demo.replaceSchedule(med.id, ReplaceSchedule(
                DEMO_DATE, setOf(1), listOf(ScheduleTime("08:00"), ScheduleTime("22:00")), userOrganizerId = organizerId,
            ))
        }
        val dose = demo.dailyPlan(organizerId = other.id).first()
        val record = demo.recordIntake(dose.id, RecordIntake(IntakeStatus.SKIPPED))
        val rows = demo.doseHistory(DEMO_DATE, DEMO_DATE)
        assertEquals(listOf("22:00", "22:00", "08:00", "08:00"), rows.map { it.occurrence.scheduledTime })
        for (pair in rows.chunked(2)) assertTrue(pair.first().occurrence.id < pair.last().occurrence.id)
        assertEquals(setOf(DEMO_ORGANIZER_ID, other.id), rows.map { it.occurrence.userOrganizerId }.toSet())
        assertEquals(listOf(record), rows.mapNotNull { it.record })
        assertTrue(rows.filter { it.record == null }.all { it.occurrence.status == DoseStatus.PENDING })
        assertEquals(DoseStatus.SKIPPED, rows.single { it.record == record }.occurrence.status)
        assertNull(record.occurredAt)
        assertEquals(rows, demo.doseHistory(DEMO_DATE, DEMO_DATE))
        services.session.signOut()
        services.signInWithDemoAccount()
        assertTrue(demo.doseHistory(DEMO_DATE, DEMO_DATE).isEmpty())
    }

    @Test
    fun deactivationKeepsDeclarationsButDropsFuturePendingDosesEvenIfThePlanWasOpened() = withEmptyDemo { services, demo ->
        val medication = demo.createMedication(CreateMedication("Lek", JsonPrimitive(1), "ml"))
        val schedule = ReplaceSchedule(DEMO_DATE, (1..7).toSet(), listOf(ScheduleTime("08:00"), ScheduleTime("20:00")))
        demo.replaceSchedule(medication.id, schedule)
        val first = demo.dailyPlan("2026-11-03").first()
        val record = demo.recordIntake(first.id, RecordIntake(IntakeStatus.TAKEN))
        val assignments = assertNotNull(services.assignments)
        assignments.update(1, UpdateOrganizerAssignment(null, active = false, isDefault = false))

        val expected = listOf(DoseHistoryEntry(first.copy(status = DoseStatus.TAKEN), record))
        assertEquals(expected, demo.doseHistory("2026-11-03", "2026-11-04"))
        assignments.remove(1)
        assertEquals(expected, demo.doseHistory("2026-11-03", "2026-11-04"))
    }

    @Test
    fun validatesTheInclusiveRangeAndReturnsAnEmptyListForNoDoses() = withEmptyDemo { _, demo ->
        assertTrue(demo.doseHistory("2028-01-30", "2028-02-29").isEmpty())
        for ((from, to) in listOf("2026-02-29" to "2026-03-01", "2026-02-02" to "2026-02-01",
            "2026-06-01" to "2026-07-02")) {
            assertEquals(ApiError.INVALID_REQUEST, assertFailsWith<ApiException> { demo.doseHistory(from, to) }.error)
        }
    }

    private fun withEmptyDemo(test: suspend (AppServices, DemoRepository) -> Unit) = runBlocking {
        val services = AppServices.create(ApiSettings.Mock(MockScenario.EMPTY))
        try {
            services.signInWithDemoAccount()
            test(services, assertNotNull(services.demo))
        } finally {
            services.close()
        }
    }
}
