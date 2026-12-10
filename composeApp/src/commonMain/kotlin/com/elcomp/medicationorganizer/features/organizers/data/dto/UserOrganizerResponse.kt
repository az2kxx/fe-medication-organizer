package com.elcomp.medicationorganizer.features.organizers.data.dto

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
)
