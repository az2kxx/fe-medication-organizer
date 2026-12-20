package com.elcomp.medicationorganizer.core.time

import java.util.TimeZone
import kotlin.time.Instant

internal actual fun currentZoneId(): String = TimeZone.getDefault().id

internal actual fun zoneOffsetSeconds(zoneId: String, instant: Instant): Int? {
    val zone = TimeZone.getTimeZone(zoneId)
    // Unknown IDs silently map to GMT on Android.
    if (zone.id == "GMT" && zoneId != "GMT") return null
    return zone.getOffset(instant.toEpochMilliseconds()) / 1000
}
