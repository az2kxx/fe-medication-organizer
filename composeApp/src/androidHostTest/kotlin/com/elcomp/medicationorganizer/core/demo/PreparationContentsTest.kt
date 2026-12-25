package com.elcomp.medicationorganizer.core.demo

import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive

class PreparationContentsTest {
    @Test
    fun changedSlotRequiresAnotherCheckWhileUnchangedSlotsKeepTheirProgress() = runBlocking {
        val services = AppServices.create(ApiSettings.Mock())
        try {
            services.signInWithDemoAccount()
            val demo = assertNotNull(services.demo)
            val session = demo.startPreparation(StartPreparation(DEMO_DATE, DEMO_DATE))
            val morning = assertNotNull(demo.dailyPlan().single().compartmentDefinitionId)
            val evening = session.compartments.single { it.compartmentDefinitionId != morning }.compartmentDefinitionId
            demo.markCompartment(session.id, morning, UpdateCompartment(CompartmentStatus.PREPARED))
            val checkedEvening = demo.markCompartment(session.id, evening, UpdateCompartment(CompartmentStatus.INTENTIONALLY_EMPTY))

            val added = demo.createMedication(CreateMedication("Drugi lek", JsonPrimitive(1), "tabletka"))
            demo.replaceSchedule(added.id, ReplaceSchedule(DEMO_DATE, setOf(1), listOf(ScheduleTime("09:00", TimeOfDay.MORNING))))
            assertEquals(ApiError.CONFLICT, assertFailsWith<ApiException> { demo.completePreparation(session.id) }.error)

            val progress = demo.currentPreparation().compartments.associateBy { it.compartmentDefinitionId }
            assertEquals(CompartmentStatus.UNCHECKED, progress.getValue(morning).status)
            assertNull(progress.getValue(morning).checkedAt)
            assertEquals(checkedEvening, progress.getValue(evening))
            demo.markCompartment(session.id, morning, UpdateCompartment(CompartmentStatus.PREPARED))

            demo.updateMedication(added.id, UpdateMedication("Drugi lek", JsonPrimitive(2), "tabletka", DEMO_DATE))
            val afterDoseChange = demo.currentPreparation().compartments.associateBy { it.compartmentDefinitionId }
            assertEquals(CompartmentStatus.UNCHECKED, afterDoseChange.getValue(morning).status)
            assertEquals(checkedEvening, afterDoseChange.getValue(evening))
            demo.markCompartment(session.id, morning, UpdateCompartment(CompartmentStatus.PREPARED))

            // Recording an intake changes its status, while the planned contents stay the same.
            demo.recordIntake(demo.dailyPlan().first().id, RecordIntake(IntakeStatus.TAKEN))
            assertEquals(PreparationStatus.READY, demo.completePreparation(session.id).status)
        } finally {
            services.close()
        }
    }
}
