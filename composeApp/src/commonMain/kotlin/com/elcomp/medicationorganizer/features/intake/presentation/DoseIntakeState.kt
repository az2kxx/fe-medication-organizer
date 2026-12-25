package com.elcomp.medicationorganizer.features.intake.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.setValue
import com.elcomp.medicationorganizer.core.demo.DoseOccurrence
import com.elcomp.medicationorganizer.core.demo.DoseStatus
import com.elcomp.medicationorganizer.core.demo.IntakeRecord
import com.elcomp.medicationorganizer.core.demo.IntakeStatus
import com.elcomp.medicationorganizer.core.demo.RecordIntake
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.time.currentZoneId
import com.elcomp.medicationorganizer.core.time.localIntakeMinute
import com.elcomp.medicationorganizer.core.time.resolveIntakeTime
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal enum class IntakePhase {
    EDITING, INVALID_TIME, SAVING, SAVE_FAILED, REFRESHING, REFRESH_FAILED,
    RECORDED, CONFLICT, UNAVAILABLE, ALREADY_RECORDED,
}

/** One form for one occurrence. The owner provides a UI scope for writes and subsequent reconciliation. */
internal class DoseIntakeState(
    val occurrence: DoseOccurrence,
    private val scope: CoroutineScope,
    private val record: suspend (Long, RecordIntake) -> IntakeRecord,
    private val reload: suspend (DoseOccurrence) -> DoseOccurrence?,
    private val now: Instant = Clock.System.now(),
    private val zoneId: String = currentZoneId(),
    private val onChanged: () -> Unit = {},
    private val onRecorded: () -> Unit = {},
    private val reconcileLostWrite: Boolean = false,
) {
    private val initialMinute = localIntakeMinute(now, zoneId)
    private var clockEdited = false
    var date by mutableStateOf(initialMinute.date)
        private set
    var time by mutableStateOf(initialMinute.time)
        private set
    var note by mutableStateOf("")
        private set

    var resolvedStatus by mutableStateOf(occurrence.status.takeUnless { it == DoseStatus.PENDING })
        private set
    var phase by mutableStateOf(if (resolvedStatus == null) IntakePhase.EDITING else IntakePhase.ALREADY_RECORDED)
        private set
    val editable: Boolean
        get() = phase == IntakePhase.EDITING || phase == IntakePhase.INVALID_TIME || phase == IntakePhase.SAVE_FAILED
    val canClose: Boolean
        get() = phase != IntakePhase.SAVING && phase != IntakePhase.REFRESHING

    fun editDate(value: String) {
        if (editable && value != date) {
            clockEdited = true
            date = value
            phase = IntakePhase.EDITING
        }
    }

    fun editTime(value: String) {
        if (editable && value != time) {
            clockEdited = true
            time = value
            phase = IntakePhase.EDITING
        }
    }

    fun editNote(value: String) {
        if (editable) note = value
    }

    fun submit(status: IntakeStatus) {
        if (!editable || !scope.isActive) return
        // An unchanged device-clock reading already denotes an exact instant, even during a repeated hour.
        val occurredAt = if (!clockEdited) {
            now
        } else {
            resolveIntakeTime(date, time, zoneId)
        }
        if (occurredAt == null) {
            phase = IntakePhase.INVALID_TIME
            return
        }
        val request = RecordIntake(status, occurredAt, note.trim().ifEmpty { null })
        phase = IntakePhase.SAVING
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val saved = try {
                record(occurrence.id, request)
            } catch (error: ApiException) {
                when (error.error) {
                    ApiError.CONFLICT, ApiError.INVALID_RESPONSE -> refresh()
                    ApiError.NETWORK, ApiError.TIMEOUT, ApiError.SERVER, ApiError.UNEXPECTED_STATUS -> {
                        if (reconcileLostWrite) refresh() else phase = IntakePhase.SAVE_FAILED
                    }
                    ApiError.NOT_FOUND -> {
                        phase = IntakePhase.UNAVAILABLE
                        onChanged()
                    }
                    else -> phase = IntakePhase.SAVE_FAILED
                }
                return@launch
            } catch (cancelled: CancellationException) {
                // The transport may already have committed. Only a read can settle an interrupted write.
                phase = IntakePhase.REFRESH_FAILED
                throw cancelled
            }
            if (saved.doseOccurrenceId != occurrence.id || saved.status != status) {
                refresh()
                return@launch
            }
            resolvedStatus = when (saved.status) {
                IntakeStatus.TAKEN -> DoseStatus.TAKEN
                IntakeStatus.SKIPPED -> DoseStatus.SKIPPED
            }
            phase = IntakePhase.RECORDED
            onRecorded()
            onChanged()
        }
    }

    fun retryRefresh() {
        if (phase != IntakePhase.REFRESH_FAILED || !scope.isActive) return
        scope.launch(start = CoroutineStart.UNDISPATCHED) { refresh() }
    }

    private suspend fun refresh() {
        phase = IntakePhase.REFRESHING
        val current = try {
            reload(occurrence)
        } catch (_: ApiException) {
            phase = IntakePhase.REFRESH_FAILED
            return
        } catch (cancelled: CancellationException) {
            phase = IntakePhase.REFRESH_FAILED
            throw cancelled
        }
        if (current == null) {
            phase = IntakePhase.UNAVAILABLE
        } else if (current.id == occurrence.id && current.userOrganizerId == occurrence.userOrganizerId) {
            resolvedStatus = current.status
            phase = IntakePhase.CONFLICT
        } else {
            phase = IntakePhase.REFRESH_FAILED
            return
        }
        onChanged()
    }

    companion object {
        fun saver(create: (Instant, String) -> DoseIntakeState): Saver<DoseIntakeState, Any> = mapSaver(
            save = { state ->
                mapOf(
                    "occurrence" to state.occurrence.id,
                    "organizer" to state.occurrence.userOrganizerId,
                    "openedAt" to state.now.toString(),
                    "zone" to state.zoneId,
                    "date" to state.date,
                    "time" to state.time,
                    "clockEdited" to state.clockEdited,
                    "note" to state.note,
                    "phase" to state.phase.name,
                    "status" to state.resolvedStatus?.name,
                )
            },
            restore = { saved ->
                val state = create(Instant.parse(saved.getValue("openedAt") as String), saved.getValue("zone") as String)
                if (saved["occurrence"] == state.occurrence.id && saved["organizer"] == state.occurrence.userOrganizerId) {
                    state.apply {
                        date = saved.getValue("date") as String
                        time = saved.getValue("time") as String
                        clockEdited = saved.getValue("clockEdited") as Boolean
                        note = saved.getValue("note") as String
                        val savedPhase = IntakePhase.valueOf(saved.getValue("phase") as String)
                        phase = when (savedPhase) {
                            IntakePhase.SAVING, IntakePhase.REFRESHING -> IntakePhase.REFRESH_FAILED
                            IntakePhase.EDITING, IntakePhase.INVALID_TIME, IntakePhase.SAVE_FAILED ->
                                if (resolvedStatus != null) IntakePhase.ALREADY_RECORDED else savedPhase
                            else -> savedPhase
                        }
                        if (phase != IntakePhase.ALREADY_RECORDED || resolvedStatus == null) {
                            resolvedStatus = (saved["status"] as? String)?.let(DoseStatus::valueOf)
                        }
                    }
                } else null
            },
        )
    }
}
