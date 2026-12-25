package com.elcomp.medicationorganizer.features.medications.data

import com.elcomp.medicationorganizer.core.demo.*
import com.elcomp.medicationorganizer.core.network.ApiClient
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.features.organizers.data.dto.OrganizerWeekday
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Instant

private const val path = "/api/medications"

internal class LiveMedicationRepository(private val api: ApiClient) : MedicationRepository {
    // Use the account-scoped collection for both list and details.
    private suspend fun mine() = api.get<List<LiveMedication>>("$path/me", requiresSession = true)

    override suspend fun medications() = mine().map { it.summary() }

    override suspend fun medication(medicationId: Long): MedicationDetails =
        mine().singleOrNull { it.id == medicationId }?.details() ?: throw ApiException(ApiError.NOT_FOUND)

    override suspend fun createMedication(request: CreateMedication): Medication {
        val assignment = request.userOrganizerId ?: throw ApiException(ApiError.INVALID_REQUEST)
        if (assignment <= 0 || request.form == null) throw ApiException(ApiError.INVALID_REQUEST)
        val saved: LiveMedication = api.post(path, request, requiresSession = true)
        if (saved.userOrganizerId != assignment) invalidResponse()
        return saved.summary()
    }

    override suspend fun updateMedication(medicationId: Long, request: UpdateMedication): Medication =
        patch(medicationId, "", request).summary()

    override suspend fun updateMedicationStatus(medicationId: Long, request: UpdateMedicationStatus): Medication {
        val saved = patch(medicationId, "/status", request)
        if (saved.status != request.status) invalidResponse()
        return saved.summary()
    }

    override suspend fun replaceSchedule(medicationId: Long, request: ReplaceSchedule): MedicationSchedule {
        val saved = patch(medicationId, "/schedule", LiveScheduleRequest.from(request))
        return saved.details().schedule ?: invalidResponse()
    }

    private suspend inline fun <reified T> patch(id: Long, suffix: String, request: T): LiveMedication {
        val saved: LiveMedication = api.patch("$path/$id$suffix", request, requiresSession = true)
        if (saved.id != id) invalidResponse()
        return saved
    }
}

private fun invalidResponse(): Nothing = throw ApiException(ApiError.INVALID_RESPONSE)

internal enum class DoseUnit { TABLET, CAPSULE, ML, DROP, PUFF, UNIT, MG, MCG }

@Serializable
internal data class LiveMedication(
    val id: Long,
    val userOrganizerId: Long,
    val name: String,
    val status: MedicationStatus,
    val form: MedicationForm,
    val doseAmount: JsonPrimitive?,
    val doseUnit: DoseUnit?,
    val strengthValue: JsonPrimitive?,
    val strengthUnit: String?,
    val startDate: String,
    val endDate: String?,
    val schedules: List<LiveSchedule>,
) {
    fun summary() = Medication(id, name, status)

    fun details(): MedicationDetails {
        val current = schedules.filter { it.replacedAt == null }
        if (current.size > 1 || (doseAmount == null) != (doseUnit == null)) invalidResponse()
        return MedicationDetails(
            id, name, status, doseAmount, doseUnit?.name, startDate, endDate, strengthValue,
            strengthUnit, form, userOrganizerId, current.singleOrNull()?.toSchedule(id, userOrganizerId),
        )
    }
}

@Serializable
internal data class LiveSchedule(
    val id: Long,
    val days: List<OrganizerWeekday>,
    val times: List<ScheduleTime>,
    val validFrom: String,
    val validUntil: String?,
    val replacedAt: Instant?,
) {
    fun toSchedule(medicationId: Long, assignmentId: Long): MedicationSchedule {
        val entries = times.map {
            // Keep non-zero seconds visible instead of silently rounding them in the editor.
            it.copy(time = if (it.time.length == 8) it.time.removeSuffix(":00") else it.time)
        }
        return MedicationSchedule(id, medicationId, validFrom, days.map { it.isoNumber }.toSet(),
            entries, validUntil, assignmentId)
    }
}

@Serializable
internal data class LiveScheduleRequest(
    val days: List<OrganizerWeekday>,
    val times: List<ScheduleTime>,
    val validFrom: String,
    val validUntil: String?,
) {
    companion object {
        fun from(schedule: ReplaceSchedule): LiveScheduleRequest {
            val days = schedule.days.sorted().map { day ->
                OrganizerWeekday.entries.firstOrNull { it.isoNumber == day } ?: throw ApiException(ApiError.INVALID_REQUEST)
            }
            if (schedule.times.any { it.timeOfDay == TimeOfDay.OTHER }) throw ApiException(ApiError.INVALID_REQUEST)
            return LiveScheduleRequest(days, schedule.times, schedule.validFrom, schedule.validUntil)
        }
    }
}
