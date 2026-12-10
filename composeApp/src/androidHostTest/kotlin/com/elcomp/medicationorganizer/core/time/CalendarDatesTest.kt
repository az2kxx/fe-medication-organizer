package com.elcomp.medicationorganizer.core.time

import kotlin.test.Test
import kotlin.test.assertEquals

class CalendarDatesTest {
    @Test
    fun calendarWeeksStartOnMondayAcrossBoundaries() {
        for ((date, monday) in listOf(
            "2026-11-30" to "2026-11-30",
            "2026-12-06" to "2026-11-30",
            "2027-01-01" to "2026-12-28",
            "2024-02-29" to "2024-02-26",
            "2026-03-29" to "2026-03-23",
        )) {
            assertEquals(monday, mondayOfWeek(date), date)
        }
    }
}
