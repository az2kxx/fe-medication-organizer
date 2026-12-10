package com.elcomp.medicationorganizer.core.time

import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal expect fun currentZoneId(): String

/** The platform supplies its timezone database, including the historical offset for this instant. */
internal expect fun zoneOffsetSeconds(zoneId: String, instant: Instant): Int?

internal data class LocalIntakeMinute(val date: String, val time: String)

internal fun localIntakeMinute(instant: Instant, zoneId: String): LocalIntakeMinute {
    val offset = requireNotNull(zoneOffsetSeconds(zoneId, instant)) { "Unknown time zone: $zoneId" }
    val local = (instant + offset.seconds).toString()
    return LocalIntakeMinute(local.substringBefore('T'), local.substringAfter('T').take(5))
}

/** Reject skipped and repeated local minutes so an edited declaration always names one instant. */
internal fun resolveIntakeTime(date: String, time: String, zoneId: String): Instant? {
    val minute = "${date}T$time"
    if (!IsoLocalMinute.matches(minute)) return null
    // Interpret the fields as UTC only to get a numeric representation of the wall clock.
    val wall = Instant.parseOrNull("${minute}:00Z") ?: return null
    if (!wall.toString().startsWith("$minute:")) return null

    // A candidate local time can have the offset before or after the transition.
    val offsets = listOf(wall - 1.days, wall, wall + 1.days)
        .mapNotNull { zoneOffsetSeconds(zoneId, it) }.distinct()
    return offsets.mapNotNull { offset ->
        val candidate = wall - offset.seconds
        candidate.takeIf { zoneOffsetSeconds(zoneId, it) == offset }
    }.singleOrNull()
}

private val IsoLocalMinute = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}")
