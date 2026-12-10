package com.elcomp.medicationorganizer.core.time

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/** A Gregorian date in the device's local timezone, without converting midnight through UTC. */
expect fun currentLocalDate(): String

/** Follows the device's local day while this screen is visible, including when it resumes. */
@Composable
internal fun rememberLocalDate(): String {
    var date by remember { mutableStateOf(currentLocalDate()) }
    ObserveDeviceTimeChanges { date = currentLocalDate() }
    return date
}

fun shiftDate(date: String, days: Int): String =
    (Instant.parse("${date}T00:00:00Z") + days.days).toString().substringBefore('T')

internal fun mondayOfWeek(date: String): String {
    val epochDay = Instant.parse("${date}T00:00:00Z").epochSeconds / 86_400L
    return shiftDate(date, 1 - isoWeekday(epochDay))
}

// 1970-01-01 was a Thursday. ISO weekdays start at 1 for Monday.
internal fun isoWeekday(epochDay: Long): Int = (epochDay + 3).mod(7L).toInt() + 1
