package com.elcomp.medicationorganizer.features.organizers.data.dto

import com.elcomp.medicationorganizer.features.organizers.data.UserOrganizer
import kotlin.time.Instant
import kotlinx.serialization.Serializable

@Serializable
internal data class UserOrganizerResponse(
    val id: Long,
    val userId: Long,
    val organizerId: Long,
    val displayName: String?,
    val active: Boolean,
    val isDefault: Boolean,
    val assignedAt: Instant,
) {
    fun toAssignment() = UserOrganizer(
        id = id,
        organizerModelId = organizerId,
        displayName = displayName,
        active = active,
        isDefault = isDefault,
        assignedAt = assignedAt,
    )
}

@Serializable
internal data class CreateUserOrganizerRequest(val organizerId: Long, val displayName: String? = null)
