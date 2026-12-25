package com.elcomp.medicationorganizer.core.reminders

import com.elcomp.medicationorganizer.core.demo.DoseOccurrence
import com.elcomp.medicationorganizer.core.demo.DoseStatus
import com.elcomp.medicationorganizer.core.time.shiftDate
import kotlin.time.Instant

/** What the plan says about one active organizer assignment. */
data class OrganizerReminderInput(
    val userOrganizerId: Long,
    val organizerName: String,
    val doses: List<DoseOccurrence>,
    /** Compartment labels by definition ID; a dose without a known label is still reminded. */
    val compartmentLabels: Map<Long, String>,
    /** End of the period of the organizer's READY preparation, if one exists. */
    val readyPeriodEnd: String?,
)

/** A reminder before its text is localized. */
data class PlannedReminder(
    val id: String,
    val kind: ReminderKind,
    val date: String,
    val time: String,
    val userOrganizerId: Long,
    val organizerName: String,
    val dose: DoseOccurrence? = null,
    val compartmentLabel: String? = null,
)

/**
 * Plans every pending dose from [today] for [REMINDER_HORIZON_DAYS] days and one preparation reminder per
 * organizer. [now] is the local minute `YYYY-MM-DDTHH:MM`; anything at or before it is skipped. Doses are
 * capped to [MAX_SCHEDULED_REMINDERS] in total, the soonest first, after the preparation reminders.
 */
fun planReminders(
    organizers: List<OrganizerReminderInput>,
    preparation: PreparationReminderSettings,
    today: String,
    now: String,
): List<PlannedReminder> {
    val lastDay = shiftDate(today, REMINDER_HORIZON_DAYS - 1)
    val doses = organizers.flatMap { organizer ->
        organizer.doses
            .filter { it.status == DoseStatus.PENDING && it.userOrganizerId == organizer.userOrganizerId }
            .filter { it.scheduledDate in today..lastDay && "${it.scheduledDate}T${it.scheduledTime}" > now }
            .map { dose ->
                PlannedReminder(
                    id = "dose-${dose.id}",
                    kind = ReminderKind.DOSE,
                    date = dose.scheduledDate,
                    time = dose.scheduledTime,
                    userOrganizerId = organizer.userOrganizerId,
                    organizerName = organizer.organizerName,
                    dose = dose,
                    compartmentLabel = dose.compartmentDefinitionId?.let(organizer.compartmentLabels::get),
                )
            }
    }.distinctBy { it.id }.sortedWith(compareBy(PlannedReminder::date, PlannedReminder::time, PlannedReminder::id))

    val preparations = if (preparation.enabled) {
        organizers.mapNotNull { organizer ->
            preparationDate(preparation, organizer.readyPeriodEnd, today, now)?.let { date ->
                PlannedReminder(
                    id = "prep-${organizer.userOrganizerId}",
                    kind = ReminderKind.PREPARATION,
                    date = date,
                    time = preparation.time,
                    userOrganizerId = organizer.userOrganizerId,
                    organizerName = organizer.organizerName,
                )
            }
        }
    } else {
        emptyList()
    }
    return preparations + doses.take((MAX_SCHEDULED_REMINDERS - preparations.size).coerceAtLeast(0))
}

/**
 * The chosen weekday and time, as late as possible while the READY organizer still covers it, so the user refills
 * before it runs out. Without a READY period, or when no chosen day falls before its end, the next chosen day.
 */
internal fun preparationDate(
    settings: PreparationReminderSettings,
    readyPeriodEnd: String?,
    today: String,
    now: String,
): String? {
    if (settings.weekday !in 1..7 || !LocalTime.matches(settings.time)) return null
    val candidates = (0 until 14).map { shiftDate(today, it) }
        .filter { isoWeekday(it) == settings.weekday && "${it}T${settings.time}" > now }
    return readyPeriodEnd?.let { end -> candidates.lastOrNull { it <= end } } ?: candidates.firstOrNull()
}

private val LocalTime = Regex("([01][0-9]|2[0-3]):[0-5][0-9]")

// 1970-01-01 was a Thursday. ISO weekdays start at 1 for Monday.
private fun isoWeekday(date: String): Int {
    val epochDay = Instant.parse("${date}T00:00:00Z").epochSeconds / 86_400L
    return (epochDay + 3).mod(7L).toInt() + 1
}
