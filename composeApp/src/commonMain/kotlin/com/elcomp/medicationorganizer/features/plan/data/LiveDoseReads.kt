package com.elcomp.medicationorganizer.features.plan.data

import com.elcomp.medicationorganizer.core.demo.DoseOccurrence
import com.elcomp.medicationorganizer.core.demo.DoseStatus
import com.elcomp.medicationorganizer.core.network.ApiClient
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.time.mondayOfWeek
import com.elcomp.medicationorganizer.core.time.shiftDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

@Serializable
private data class Week(val weekStart: String, val weekEnd: String, val days: List<Day>)

@Serializable
private data class Day(val date: String, val groups: List<DoseGroup>)

@Serializable
private data class DoseGroup(val time: String, val timeOfDay: String?, val doses: List<PlannedDose>)

@Serializable
private data class PlannedDose(
    val id: Long,
    val medicationId: Long,
    val medicationName: String,
    val userOrganizerId: Long,
    val compartmentId: Long,
    val scheduledDate: String,
    val scheduledTime: String,
    val timeOfDay: String?,
    val doseAmount: JsonPrimitive?,
    val doseUnit: String?,
    val status: DoseStatus,
) {
    fun toOccurrence(): DoseOccurrence {
        if (id <= 0 || medicationId <= 0 || medicationName.isBlank() || userOrganizerId <= 0 ||
            compartmentId <= 0 || !validDay(scheduledDate) || (doseAmount == null) != (doseUnit == null)
        ) invalidDose()
        if (doseAmount != null && (doseAmount.isString || !decimal.matches(doseAmount.content) ||
                doseAmount.content.none { it in '1'..'9' } || doseUnit.isNullOrBlank())
        ) invalidDose()
        return DoseOccurrence(id, medicationId, medicationName, userOrganizerId, compartmentId,
            scheduledDate, planTime(scheduledTime), doseAmount, doseUnit, status)
    }
}

private val localTime = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9](?::[0-5][0-9])?")
private val decimal = Regex("[0-9]+(?:[.][0-9]+)?")
private val date = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
internal fun validDay(value: String) = date.matches(value) && runCatching { shiftDate(value, 0) }.getOrNull() == value

internal fun planTime(value: String): String {
    if (!localTime.matches(value)) invalidDose()
    return if (value.length == 8 && value.endsWith(":00")) value.take(5) else value
}

private fun invalidDose(): Nothing = throw ApiException(ApiError.INVALID_RESPONSE)

internal class LiveDoseReads(private val api: ApiClient) {
    suspend fun occurrence(id: Long): DoseOccurrence {
        if (id <= 0) throw ApiException(ApiError.INVALID_REQUEST)
        val dose = api.get<PlannedDose>("/api/dose-occurrences/$id", requiresSession = true)
        if (dose.id != id) invalidDose()
        return dose.toOccurrence()
    }

    suspend fun plan(first: String, assignmentId: Long, weekly: Boolean): List<DoseOccurrence> {
        if (assignmentId <= 0 || !validDay(first) || weekly && mondayOfWeek(first) != first) {
            throw ApiException(ApiError.INVALID_REQUEST)
        }
        val filter = "userOrganizerId=$assignmentId"
        val days = if (weekly) {
            val week = api.get<Week>("/api/plan/weekly?weekStart=$first&$filter", requiresSession = true)
            if (week.weekStart != first || week.weekEnd != shiftDate(first, 6) || week.days.size != 7) invalidDose()
            week.days
        } else {
            listOf(api.get<Day>("/api/plan/daily?date=$first&$filter", requiresSession = true))
        }
        val ids = mutableSetOf<Long>()
        return buildList {
            days.forEachIndexed { index, day ->
                if (day.date != shiftDate(first, index)) invalidDose()
                for (group in day.groups) {
                    val time = planTime(group.time)
                    for (row in group.doses) {
                        val dose = row.toOccurrence()
                        if (dose.userOrganizerId != assignmentId || dose.scheduledDate != day.date ||
                            dose.scheduledTime != time || row.timeOfDay != group.timeOfDay || !ids.add(dose.id)
                        ) invalidDose()
                        add(dose)
                    }
                }
            }
        }
    }
}
