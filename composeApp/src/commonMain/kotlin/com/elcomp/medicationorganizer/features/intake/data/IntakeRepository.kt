package com.elcomp.medicationorganizer.features.intake.data

import com.elcomp.medicationorganizer.core.demo.*
import com.elcomp.medicationorganizer.core.network.ApiClient
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.features.plan.data.LiveDoseReads
import com.elcomp.medicationorganizer.features.plan.data.planTime
import com.elcomp.medicationorganizer.features.plan.data.validDay
import kotlinx.serialization.Serializable
import kotlin.time.Instant

internal interface IntakeRepository {
    val reportsOnly: Boolean
    suspend fun recordIntake(occurrenceId: Long, request: RecordIntake): IntakeRecord
    suspend fun reloadIntakeOccurrence(dose: DoseOccurrence): DoseOccurrence?
    suspend fun history(from: String, to: String): List<DoseHistoryEntry>
}

internal class DemoIntakeRepository(private val demo: DemoRepository) : IntakeRepository {
    override val reportsOnly = false

    override suspend fun recordIntake(occurrenceId: Long, request: RecordIntake) =
        demo.recordIntake(occurrenceId, request)

    override suspend fun history(from: String, to: String) = demo.doseHistory(from, to)

    override suspend fun reloadIntakeOccurrence(dose: DoseOccurrence) = demo.reloadIntakeOccurrence(dose)
}

@Serializable
private data class LiveReport(
    val id: Long,
    val doseOccurrenceId: Long,
    val medicationId: Long,
    val medicationName: String,
    val userOrganizerId: Long,
    val compartmentId: Long,
    val scheduledDate: String,
    val scheduledTime: String,
    val status: IntakeStatus,
    val occurredAt: Instant? = null,
    val recordedAt: Instant,
    val note: String? = null,
) {
    fun record(): IntakeRecord {
        if (id <= 0 || doseOccurrenceId <= 0 || medicationId <= 0 || userOrganizerId <= 0 ||
            compartmentId <= 0 || medicationName.isBlank() || !validDay(scheduledDate)
        ) throw ApiException(ApiError.INVALID_RESPONSE)
        return IntakeRecord(id, doseOccurrenceId, status, occurredAt, recordedAt, note)
    }

    // History supplies the original slot, but no amount. Never infer it from today's prescription.
    fun occurrence() = DoseOccurrence(
        doseOccurrenceId, medicationId, medicationName, userOrganizerId, compartmentId,
        scheduledDate, planTime(scheduledTime), null, null,
        when (status) {
            IntakeStatus.TAKEN -> DoseStatus.TAKEN
            IntakeStatus.SKIPPED -> DoseStatus.SKIPPED
        },
    )
}

private fun DoseOccurrence.sameSlot(other: DoseOccurrence) =
    id == other.id && medicationId == other.medicationId && userOrganizerId == other.userOrganizerId &&
        compartmentDefinitionId == other.compartmentDefinitionId &&
        scheduledDate == other.scheduledDate && scheduledTime == other.scheduledTime

internal class LiveIntakeRepository(private val api: ApiClient) : IntakeRepository {
    override val reportsOnly = true

    override suspend fun recordIntake(occurrenceId: Long, request: RecordIntake): IntakeRecord {
        val session = api.forCurrentSession()
        // The API appends a report on every POST, including reports for an already resolved dose.
        val current = LiveDoseReads(session).occurrence(occurrenceId)
        if (current.status != DoseStatus.PENDING) throw ApiException(ApiError.CONFLICT)
        val saved: LiveReport = session.post("/api/dose-occurrences/$occurrenceId/intake", request, requiresSession = true)
        if (!current.sameSlot(saved.occurrence()) || saved.status != request.status) {
            throw ApiException(ApiError.INVALID_RESPONSE)
        }
        return saved.record()
    }

    override suspend fun reloadIntakeOccurrence(dose: DoseOccurrence): DoseOccurrence? = try {
        LiveDoseReads(api).occurrence(dose.id).also {
            if (!dose.sameSlot(it)) throw ApiException(ApiError.INVALID_RESPONSE)
        }
    } catch (error: ApiException) {
        if (error.error != ApiError.NOT_FOUND) throw error
        null
    }

    override suspend fun history(from: String, to: String): List<DoseHistoryEntry> {
        if (!validDay(from) || !validDay(to) || from > to) throw ApiException(ApiError.INVALID_REQUEST)
        val reports = api.get<List<LiveReport>>("/api/intake?from=$from&to=$to", requiresSession = true)
        val ids = mutableSetOf<Long>()
        return reports.sortedByDescending { it.recordedAt }.map { row ->
            if (row.scheduledDate !in from..to || !ids.add(row.id)) throw ApiException(ApiError.INVALID_RESPONSE)
            DoseHistoryEntry(row.occurrence(), row.record())
        }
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
