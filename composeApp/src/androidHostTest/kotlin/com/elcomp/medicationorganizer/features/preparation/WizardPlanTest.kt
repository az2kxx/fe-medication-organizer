package com.elcomp.medicationorganizer.features.preparation

import com.elcomp.medicationorganizer.core.demo.CompartmentProgress
import com.elcomp.medicationorganizer.core.demo.CompartmentStatus
import com.elcomp.medicationorganizer.core.demo.DoseOccurrence
import com.elcomp.medicationorganizer.core.demo.DoseStatus
import com.elcomp.medicationorganizer.core.demo.Preparation
import com.elcomp.medicationorganizer.core.demo.PreparationStatus
import com.elcomp.medicationorganizer.features.organizers.data.dto.CompartmentDefinitionResponse
import com.elcomp.medicationorganizer.features.preparation.presentation.wizardPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonPrimitive

class WizardPlanTest {
    private val session = Preparation(
        id = 30, userOrganizerId = 7, periodStart = "2026-12-07", periodEnd = "2026-12-08",
        status = PreparationStatus.IN_PROGRESS,
        // Progress records have their own IDs; steps are keyed by the compartment definition ID.
        compartments = listOf(100L to 12L, 101L to 11L).map { (id, definition) ->
            CompartmentProgress(id, definition, CompartmentStatus.UNCHECKED)
        },
    )
    private val definitions = listOf(
        CompartmentDefinitionResponse(12, positionIndex = 1, label = "Pon. wieczór"),
        CompartmentDefinitionResponse(11, positionIndex = 0, label = "Pon. rano"),
        CompartmentDefinitionResponse(13, positionIndex = 2, label = "Wt. rano"),
    )

    @Test
    fun stepsFollowThePhysicalOrderAndCarryOnlyThePlannedDosesOfThePeriod() {
        val doses = listOf(
            dose(1, compartment = 11, date = "2026-12-07", time = "08:00"),
            dose(2, compartment = 11, date = "2026-12-14", time = "08:00"), // next week: outside the period
            dose(3, compartment = 13, date = "2026-12-08", time = "08:00"), // not part of this session
            dose(4, compartment = null, date = "2026-12-08", time = "13:00"),
            dose(5, compartment = 11, date = "2026-12-07", time = "08:00", organizer = 8), // another organizer
        )

        val plan = wizardPlan(session, definitions, doses)

        assertEquals(listOf(11L, 12L), plan.steps.map { it.definition.id })
        assertEquals(listOf(1L), plan.steps[0].doses.map(DoseOccurrence::id))
        assertEquals(CompartmentStatus.PREPARED, plan.steps[0].target)
        assertEquals(CompartmentStatus.INTENTIONALLY_EMPTY, plan.steps[1].target)
        assertEquals(listOf(3L, 4L), plan.outsideOrganizer.map(DoseOccurrence::id))
    }

    private fun dose(id: Long, compartment: Long?, date: String, time: String, organizer: Long = 7) = DoseOccurrence(
        id, medicationId = 1, medicationName = "Lek", userOrganizerId = organizer, compartmentDefinitionId = compartment,
        scheduledDate = date, scheduledTime = time, doseAmountSnapshot = JsonPrimitive(1), doseUnitSnapshot = "TABLET",
        status = DoseStatus.PENDING,
    )
}
