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
import com.elcomp.medicationorganizer.core.time.currentZoneId
import kotlin.time.Clock
import kotlin.time.Instant
import com.elcomp.medicationorganizer.features.intake.data.LiveIntakeRepository
import androidx.compose.runtime.remember
import com.elcomp.medicationorganizer.features.intake.data.DemoIntakeRepository
import com.elcomp.medicationorganizer.features.intake.data.IntakeRepository

@Composable
fun DoseIntakeContent(
    demo: DemoRepository,
    occurrence: DoseOccurrence,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onChanged: () -> Unit = {},
    onRecorded: () -> Unit = {},
) = DoseIntakeContent(remember(demo) { DemoIntakeRepository(demo) }, occurrence, onClose, modifier, onChanged, onRecorded)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DoseIntakeContent(
    repository: IntakeRepository,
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
                reconcileLostWrite = repository is LiveIntakeRepository,
                record = repository::recordIntake,
                reload = repository::reloadIntakeOccurrence,
            )
        val state = rememberSaveable(repository, saver = DoseIntakeState.saver(::create)) {
            create(Clock.System.now(), currentZoneId())
        }
        BackHandler { if (state.canClose) onClose() }
        DoseIntakeForm(state, onClose, modifier)
    }
}
