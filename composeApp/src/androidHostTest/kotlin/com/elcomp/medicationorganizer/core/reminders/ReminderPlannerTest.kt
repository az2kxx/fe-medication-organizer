package com.elcomp.medicationorganizer.core.reminders

import com.elcomp.medicationorganizer.core.demo.DoseOccurrence
import com.elcomp.medicationorganizer.core.demo.DoseStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.JsonPrimitive

class ReminderPlannerTest {
    // 2026-12-05 is a Saturday.
    private val today = "2026-12-05"
    private val now = "2026-12-05T10:00"

    @Test
    fun onlyFuturePendingDosesInsideTheSevenDayWindowAreReminded() {
        val organizer = organizer(
            dose(1, "2026-12-05", "09:59"), // already past today
            dose(2, "2026-12-05", "10:01", compartment = 11),
            dose(3, "2026-12-06", "08:00", status = DoseStatus.TAKEN),
            dose(4, "2026-12-11", "20:00"), // last day of the window
            dose(5, "2026-12-12", "08:00"), // day 8: outside
            dose(6, "2026-12-07", "08:00", organizer = 9), // belongs to another organizer
        )

        val planned = planReminders(listOf(organizer), PreparationReminderSettings(), today, now)

        assertEquals(listOf("dose-2", "dose-4"), planned.map(PlannedReminder::id))
        assertEquals("Pon. rano", planned[0].compartmentLabel)
        assertNull(planned[1].compartmentLabel)
        assertEquals(2L, planned[0].dose?.id)
    }

    @Test
    fun theSameDoseKeepsOneStableIdAcrossPlansAndOrganizers() {
        val twice = organizer(dose(2, "2026-12-06", "08:00"), dose(2, "2026-12-06", "08:00"))
        val first = planReminders(listOf(twice), PreparationReminderSettings(), today, now)
        val second = planReminders(listOf(twice), PreparationReminderSettings(), today, now)
        assertEquals(listOf("dose-2"), first.map(PlannedReminder::id))
        assertEquals(first, second)
    }

    @Test
    fun theTotalStaysUnderTheIosLimitKeepingPreparationAndTheSoonestDoses() {
        val many = (0 until 100).map { dose(100L + it, "2026-12-06", "%02d:%02d".format(it / 60, it % 60)) }
        val planned = planReminders(
            listOf(organizer(*many.toTypedArray())),
            PreparationReminderSettings(enabled = true, weekday = 1, time = "18:00"),
            today,
            now,
        )
        assertEquals(MAX_SCHEDULED_REMINDERS, planned.size)
        assertEquals("prep-1", planned.first().id)
        assertEquals("dose-100", planned[1].id)
        assertEquals("dose-158", planned.last().id)
    }

    @Test
    fun thePreparationReminderComesBeforeTheReadyPeriodRunsOut() {
        val sunday = PreparationReminderSettings(enabled = true, weekday = 7, time = "18:00")
        // READY until Sunday 13.12: remind on the last Sunday that is still inside the period.
        assertEquals("2026-12-13", preparationDate(sunday, readyPeriodEnd = "2026-12-13", today, now))
        // READY until Wednesday 09.12: the Sunday before it.
        assertEquals("2026-12-06", preparationDate(sunday, readyPeriodEnd = "2026-12-09", today, now))
        // No READY period: the next chosen day.
        assertEquals("2026-12-06", preparationDate(sunday, readyPeriodEnd = null, today, now))
        // Today's chosen time has not passed yet.
        val saturday = sunday.copy(weekday = 6)
        assertEquals("2026-12-05", preparationDate(saturday, null, today, now))
        assertEquals("2026-12-12", preparationDate(saturday, null, today, "2026-12-05T18:00"))
        // A READY period that ends before any chosen day falls back to the next chosen day.
        assertEquals("2026-12-06", preparationDate(sunday, readyPeriodEnd = "2026-12-05", today, now))
        assertNull(preparationDate(sunday.copy(time = "24:00"), null, today, now))
    }

    @Test
    fun aDisabledPreparationReminderIsNotPlanned() {
        val planned = planReminders(listOf(organizer()), PreparationReminderSettings(enabled = false), today, now)
        assertEquals(emptyList(), planned)
    }

    private fun organizer(vararg doses: DoseOccurrence) = OrganizerReminderInput(
        userOrganizerId = 1,
        organizerName = "Moja kasetka",
        doses = doses.toList(),
        compartmentLabels = mapOf(11L to "Pon. rano"),
        readyPeriodEnd = null,
    )

    private fun dose(
        id: Long,
        date: String,
        time: String,
        status: DoseStatus = DoseStatus.PENDING,
        compartment: Long? = null,
        organizer: Long = 1,
    ) = DoseOccurrence(
        id, medicationId = 1, medicationName = "Lek", userOrganizerId = organizer,
        compartmentDefinitionId = compartment, scheduledDate = date, scheduledTime = time,
        doseAmountSnapshot = JsonPrimitive(1), doseUnitSnapshot = "TABLET", status = status,
    )
}
