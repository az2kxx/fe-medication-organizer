package com.elcomp.medicationorganizer.features.intake.presentation

import com.elcomp.medicationorganizer.features.intake.data.reloadIntakeOccurrence
import com.elcomp.medicationorganizer.core.demo.CreateMedication
import com.elcomp.medicationorganizer.core.demo.DEMO_DATE
import com.elcomp.medicationorganizer.core.demo.DoseStatus
import com.elcomp.medicationorganizer.core.demo.IntakeStatus
import com.elcomp.medicationorganizer.core.demo.RecordIntake
import com.elcomp.medicationorganizer.core.demo.ReplaceSchedule
import com.elcomp.medicationorganizer.core.demo.ScheduleTime
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.features.organizers.data.UpdateOrganizerAssignment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive

class IntakeReconciliationTest {
    @Test
    fun historyResolvesOnlyTheSelectedDoseAfterItsOrganizerIsDeactivatedOrRemoved() = runBlocking {
        val services = AppServices.create(ApiSettings.Mock())
        try {
            services.signInWithDemoAccount()
            val demo = assertNotNull(services.demo)
            val assignments = assertNotNull(services.assignments)
            val morning = demo.dailyPlan().single()
            val medication = demo.createMedication(CreateMedication("Drugi lek", JsonPrimitive(1), "TABLET"))
            demo.replaceSchedule(
                medication.id,
                ReplaceSchedule(DEMO_DATE, setOf(1), listOf(ScheduleTime("20:00", null))),
            )
            val evening = demo.dailyPlan().single { it.medicationId == medication.id }
            demo.recordIntake(morning.id, RecordIntake(IntakeStatus.TAKEN))

            assignments.update(morning.userOrganizerId, UpdateOrganizerAssignment(null, active = false, isDefault = false))
            assertEquals(morning.copy(status = DoseStatus.TAKEN), demo.reloadIntakeOccurrence(morning))
            assertNull(demo.reloadIntakeOccurrence(evening))

            demo.recordIntake(evening.id, RecordIntake(IntakeStatus.SKIPPED))
            assignments.remove(morning.userOrganizerId)
            assertEquals(morning.copy(status = DoseStatus.TAKEN), demo.reloadIntakeOccurrence(morning))
            assertEquals(evening.copy(status = DoseStatus.SKIPPED), demo.reloadIntakeOccurrence(evening))
        } finally {
            services.close()
        }
    }
}
