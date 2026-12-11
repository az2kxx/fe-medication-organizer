package com.elcomp.medicationorganizer.features.organizers.data.dto

import com.elcomp.medicationorganizer.core.demo.TimeOfDay
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** Spring's OrganizerResponse and CompartmentResponse from GET /api/organizers/{id}. */
@Serializable
internal data class OrganizerLayoutResponse(
    val id: Long,
    val productCode: String,
    val name: String,
    val daysCovered: Int,
    val compartmentsPerDay: Int,
    val description: String?,
    val qrCode: String?,
    val active: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant,
    val compartments: List<CompartmentResponse>,
) {
    fun toModel(): OrganizerModelDetails = OrganizerModelDetails(
        id = id,
        productCode = productCode,
        name = name,
        description = description,
        daysCovered = daysCovered,
        compartmentsPerDay = compartmentsPerDay,
        active = active,
        compartments = compartments.map {
            CompartmentDefinitionResponse(
                id = it.id,
                positionIndex = it.positionIndex,
                label = "",
                dayOfWeek = it.dayOfWeek?.isoNumber,
                timeOfDay = it.timeOfDay,
                timeFrom = it.timeFrom,
                timeTo = it.timeTo,
            )
        },
    )
}

@Serializable
internal data class CompartmentResponse(
    val id: Long,
    val positionIndex: Int,
    val dayOfWeek: OrganizerWeekday?,
    val timeOfDay: TimeOfDay?,
    val timeFrom: String?,
    val timeTo: String?,
)

/** Java DayOfWeek is encoded by name. ISO weekday numbers belong to the plan model. */
@Serializable
internal enum class OrganizerWeekday(val isoNumber: Int) {
    MONDAY(1), TUESDAY(2), WEDNESDAY(3), THURSDAY(4), FRIDAY(5), SATURDAY(6), SUNDAY(7),
}
