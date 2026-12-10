package com.elcomp.medicationorganizer.features.intake.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import com.elcomp.medicationorganizer.core.demo.DemoRepository
import com.elcomp.medicationorganizer.core.demo.DoseOccurrence
import com.elcomp.medicationorganizer.core.demo.DoseStatus
import com.elcomp.medicationorganizer.core.demo.IntakeStatus
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.time.currentZoneId
import kotlin.time.Clock
import kotlin.time.Instant

/** Displays the reporting form for an occurrence supplied by the signed-in MOCK plan. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DoseIntakeContent(
    demo: DemoRepository,
    occurrence: DoseOccurrence,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onChanged: () -> Unit = {},
    onRecorded: () -> Unit = {},
) {
    key(occurrence.userOrganizerId, occurrence.id) {
        val scope = rememberCoroutineScope()
        val notifyChanged by rememberUpdatedState(onChanged)
        val notifyRecorded by rememberUpdatedState(onRecorded)
        fun create(now: Instant, zoneId: String): DoseIntakeState =
            DoseIntakeState(
                occurrence = occurrence,
                scope = scope,
                now = now,
                zoneId = zoneId,
                onChanged = { notifyChanged() },
                onRecorded = { notifyRecorded() },
                record = demo::recordIntake,
                reload = demo::reloadIntakeOccurrence,
            )
        val state = rememberSaveable(demo, saver = DoseIntakeState.saver(::create)) {
            create(Clock.System.now(), currentZoneId())
        }
        BackHandler { if (state.canClose) onClose() }
        DoseIntakeForm(state, onClose, modifier)
    }
}

internal suspend fun DemoRepository.reloadIntakeOccurrence(dose: DoseOccurrence): DoseOccurrence? {
    try {
        return dailyPlan(dose.scheduledDate, dose.userOrganizerId).firstOrNull { it.id == dose.id }
    } catch (error: ApiException) {
        if (error.error != ApiError.CONFLICT && error.error != ApiError.NOT_FOUND) throw error
    }

    // An inactive or removed organizer has no accessible plan, but its intake history is retained.
    val records = intakeHistory(dose.scheduledDate, dose.scheduledDate).filter { it.doseOccurrenceId == dose.id }
    if (records.isEmpty()) return null
    val record = records.singleOrNull() ?: throw ApiException(ApiError.INVALID_RESPONSE)
    val status = when (record.status) {
        IntakeStatus.TAKEN -> DoseStatus.TAKEN
        IntakeStatus.SKIPPED -> DoseStatus.SKIPPED
    }
    return dose.copy(status = status)
}
