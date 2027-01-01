package com.elcomp.medicationorganizer.core.demo

import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.core.network.MockScenario
import com.elcomp.medicationorganizer.features.auth.data.dto.LoginRequest
import com.elcomp.medicationorganizer.features.auth.data.dto.RegisterRequest
import com.elcomp.medicationorganizer.features.organizers.data.AssignOrganizerRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive

class MockAcceptanceTest {
    @Test
    fun dailyOrganizer() = checkWorkflow("ELC-1X4", 4, DEMO_DATE)

    @Test
    fun weeklyOrganizer() = checkWorkflow("ELC-7X3", 21, "2026-11-08")

    private fun checkWorkflow(code: String, slots: Int, end: String) = runBlocking<Unit> {
        val services = AppServices.create(ApiSettings.Mock(MockScenario.EMPTY))
        try {
            val credentials = LoginRequest("acceptance@example.org", "example-password")
            services.auth.register(RegisterRequest(credentials.email, credentials.password))
            services.signIn(credentials)
            val catalog = assertNotNull(services.organizers)
            val model = catalog.model(catalog.findByProductCode(code).single().id)
            val assignments = assertNotNull(services.assignments)
            val box = assignments.assign(AssignOrganizerRequest(model.id, "Test"))
            val demo = assertNotNull(services.demo)

            // DEMO_DATE is a Monday. The daily model has no weekday on its slots.
            val morning = model.compartments.single {
                (it.dayOfWeek == null || it.dayOfWeek == 1) && it.timeOfDay == TimeOfDay.MORNING
            }
            val rule = ReplaceSchedule(
                DEMO_DATE, setOf(1), listOf(ScheduleTime("08:00", TimeOfDay.MORNING)),
                validUntil = DEMO_DATE, userOrganizerId = box.id,
            )
            val medications = listOf("Lek A", "Lek B").map { name ->
                val medication = demo.createMedication(CreateMedication(name, JsonPrimitive(0.5), "ml"))
                demo.replaceSchedule(medication.id, rule)
                medication.id
            }
            val doses = demo.dailyPlan(DEMO_DATE, box.id)
            assertEquals(medications.sorted(), doses.map { it.medicationId }.sorted())
            assertTrue(doses.all { it.compartmentDefinitionId == morning.id && it.userOrganizerId == box.id })
            assertEquals(doses, demo.weeklyPlan(DEMO_DATE, box.id))

            val session = demo.startPreparation(StartPreparation(DEMO_DATE, end), box.id)
            assertEquals(slots, session.compartments.size)
            demo.markCompartment(session.id, morning.id, UpdateCompartment(CompartmentStatus.PREPARED))
            assertEquals(ApiError.CONFLICT, assertFailsWith<ApiException> {
                demo.completePreparation(session.id)
            }.error)
            // Reopening the wizard reads the saved progress within the same MOCK session.
            val resumed = demo.currentPreparation(box.id)
            assertEquals(session.id, resumed.id)
            assertEquals(PreparationStatus.IN_PROGRESS, resumed.status)
            val prepared = resumed.compartments.single { it.status == CompartmentStatus.PREPARED }
            assertEquals(morning.id, prepared.compartmentDefinitionId)
            for (slot in resumed.compartments.filter { it.compartmentDefinitionId != morning.id }) {
                assertEquals(CompartmentStatus.UNCHECKED, slot.status)
                demo.markCompartment(
                    session.id, slot.compartmentDefinitionId, UpdateCompartment(CompartmentStatus.INTENTIONALLY_EMPTY),
                )
            }
            assertEquals(PreparationStatus.READY, demo.completePreparation(session.id).status)
            assertTrue(demo.intakeHistory(DEMO_DATE, end).isEmpty())

            val (first, second) = doses
            val taken = demo.recordIntake(first.id, RecordIntake(IntakeStatus.TAKEN))
            assertEquals(ApiError.CONFLICT, assertFailsWith<ApiException> {
                demo.recordIntake(first.id, RecordIntake(IntakeStatus.SKIPPED))
            }.error)
            val skipped = demo.recordIntake(second.id, RecordIntake(IntakeStatus.SKIPPED))
            val history = demo.doseHistory(DEMO_DATE, end)
            assertEquals(2, history.size)
            assertEquals(mapOf(first.id to taken, second.id to skipped), history.associate { it.occurrence.id to it.record })
            assertEquals(
                mapOf(first.id to DoseStatus.TAKEN, second.id to DoseStatus.SKIPPED),
                demo.dailyPlan(DEMO_DATE, box.id).associate { it.id to it.status },
            )

            services.session.signOut()
            services.signIn(credentials)
            assertTrue(demo.doseHistory(DEMO_DATE, end).isEmpty())
            assertTrue(assignments.list().none { it.id == box.id })
        } finally {
            services.close()
        }
    }
}
