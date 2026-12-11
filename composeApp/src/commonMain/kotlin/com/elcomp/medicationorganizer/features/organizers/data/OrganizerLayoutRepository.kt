package com.elcomp.medicationorganizer.features.organizers.data

import com.elcomp.medicationorganizer.core.network.ApiClient
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.features.organizers.data.dto.OrganizerLayoutResponse
import com.elcomp.medicationorganizer.features.organizers.data.dto.OrganizerModelDetails
import com.elcomp.medicationorganizer.features.organizers.data.dto.UserOrganizerResponse

class OrganizerLayoutRepository internal constructor(private val api: ApiClient) {
    suspend fun assignedOrganizers(): List<UserOrganizer> =
        api.get<List<UserOrganizerResponse>>("/api/user-organizers/me", requiresSession = true)
            .map { assignment ->
                UserOrganizer(
                    id = assignment.id,
                    organizerModelId = assignment.organizerId,
                    displayName = assignment.displayName,
                    active = assignment.active,
                    isDefault = assignment.isDefault,
                    assignedAt = assignment.assignedAt,
                )
            }

    suspend fun model(id: Long): OrganizerModelDetails {
        val response = api.get<OrganizerLayoutResponse>("/api/organizers/$id", requiresSession = true)
        if (response.id != id) throw ApiException(ApiError.INVALID_RESPONSE)
        return response.toModel()
    }
}
