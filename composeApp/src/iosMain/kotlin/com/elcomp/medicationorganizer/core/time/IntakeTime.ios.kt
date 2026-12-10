package com.elcomp.medicationorganizer.core.time

import kotlin.time.Instant
import platform.Foundation.NSDate
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localTimeZone
import platform.Foundation.timeZoneWithName

internal actual fun currentZoneId(): String = NSTimeZone.localTimeZone.name

internal actual fun zoneOffsetSeconds(zoneId: String, instant: Instant): Int? {
    val zone = NSTimeZone.timeZoneWithName(zoneId) ?: return null
    val date = NSDate.dateWithTimeIntervalSince1970(instant.epochSeconds.toDouble())
    return zone.secondsFromGMTForDate(date).toInt()
}
