package com.elcomp.medicationorganizer.features.preparation

import com.elcomp.medicationorganizer.core.demo.DEMO_DATE
import com.elcomp.medicationorganizer.core.demo.StartPreparation
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.core.time.shiftDate
import com.elcomp.medicationorganizer.features.preparation.presentation.StartNotice
import com.elcomp.medicationorganizer.features.preparation.presentation.startDateError
import com.elcomp.medicationorganizer.features.preparation.presentation.startOrExplain
import com.elcomp.medicationorganizer.resources.Res
import com.elcomp.medicationorganizer.resources.preparation_invalid_date
import com.elcomp.medicationorganizer.resources.preparation_start_in_past
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking

class PreparationStartLogicTest {
    @Test
    fun aConflictAndALostReplyAreReportedForReReadingInsteadOfRetrying() = runBlocking {
        var posts = 0
        assertNull(startOrExplain { posts++ })
        assertEquals(StartNotice.ALREADY_STARTED, startOrExplain { posts++; throw ApiException(ApiError.CONFLICT) })
        assertEquals(StartNotice.NOT_CONFIRMED, startOrExplain { posts++; throw ApiException(ApiError.NETWORK) })
        assertEquals(3, posts)
    }

    @Test
    fun theMockRejectsASecondStartAndKeepsTheSessionInProgress() = runBlocking {
        val services = AppServices.create(ApiSettings.Mock())
        try {
            services.signInWithDemoAccount()
            val demo = assertNotNull(services.demo)
            val period = StartPreparation(DEMO_DATE, shiftDate(DEMO_DATE, 6))
            val first = demo.startPreparation(period, organizerId = 1)

            val conflict = assertFailsWith<ApiException> { demo.startPreparation(period, organizerId = 1) }

            assertEquals(ApiError.CONFLICT, conflict.error)
            assertEquals(first.id, demo.currentPreparation(1).id)
        } finally {
            services.close()
        }
    }

    @Test
    fun theStartDateMustBeAnExistingDayFromToday() {
        val today = "2026-12-05"
        assertNull(startDateError(today, today))
        assertNull(startDateError("2026-12-31", today))
        assertEquals(Res.string.preparation_start_in_past, startDateError("2026-12-04", today))
        for (invalid in listOf("2026-02-30", "2026-13-01", "5.12.2026", "")) {
            assertEquals(Res.string.preparation_invalid_date, startDateError(invalid, today))
        }
    }
}
