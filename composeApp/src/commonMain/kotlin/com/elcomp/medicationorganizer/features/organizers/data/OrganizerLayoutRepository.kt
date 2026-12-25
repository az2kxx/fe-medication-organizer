package com.elcomp.medicationorganizer.features.organizers.data

import com.elcomp.medicationorganizer.core.network.ApiClient
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.features.organizers.data.dto.CreateUserOrganizerRequest
import com.elcomp.medicationorganizer.features.organizers.data.dto.OrganizerLayoutResponse
import com.elcomp.medicationorganizer.features.organizers.data.dto.OrganizerModelDetails
import com.elcomp.medicationorganizer.features.organizers.data.dto.UserOrganizerResponse
import com.elcomp.medicationorganizer.features.organizers.domain.normalizeQrValue
import io.ktor.http.encodeURLQueryComponent

class OrganizerLayoutRepository internal constructor(private val api: ApiClient) {
    suspend fun assignedOrganizers(): List<UserOrganizer> =
        api.get<List<UserOrganizerResponse>>("/api/user-organizers/me", requiresSession = true)
            .map(UserOrganizerResponse::toAssignment)

    suspend fun catalog(): List<OrganizerModelDetails> =
        api.get<List<OrganizerLayoutResponse>>("/api/organizers", requiresSession = true)
            .map(OrganizerLayoutResponse::toModel)

    suspend fun findByProductCode(code: String): OrganizerModelDetails? = lookup("productCode", code)

    suspend fun findByQrCode(code: String): OrganizerModelDetails? = lookup("qrCode", code)

    // Spring returns a single model and normalizes both identifiers to lowercase.
    private suspend fun lookup(parameter: String, raw: String): OrganizerModelDetails? {
        val code = normalizeQrValue(raw) ?: throw ApiException(ApiError.INVALID_REQUEST)
        val response = try {
            api.get<OrganizerLayoutResponse>(
                "/api/organizers?$parameter=${code.encodeURLQueryComponent(encodeFull = true)}",
                requiresSession = true,
            )
        } catch (failure: ApiException) {
            if (failure.error == ApiError.NOT_FOUND) return null
            throw failure
        }
        val returnedCode = if (parameter == "qrCode") response.qrCode else response.productCode
        if (response.id <= 0 || !code.equals(returnedCode, ignoreCase = true)) {
            throw ApiException(ApiError.INVALID_RESPONSE)
        }
        return response.toModel()
    }

    suspend fun assign(modelId: Long, displayName: String?): UserOrganizer {
        val response: UserOrganizerResponse = api.post(
            "/api/user-organizers",
            CreateUserOrganizerRequest(modelId, displayName?.trim()?.takeIf { it.isNotEmpty() }),
            requiresSession = true,
        )
        if (response.organizerId != modelId) throw ApiException(ApiError.INVALID_RESPONSE)
        return response.toAssignment()
    }

    suspend fun setDefault(assignmentId: Long, enabled: Boolean) {
        val path = "/api/user-organizers/me/$assignmentId/default"
        if (enabled) api.patch(path, requiresSession = true)
        else api.delete(path, requiresSession = true)
    }

    suspend fun model(id: Long): OrganizerModelDetails {
        val response = api.get<OrganizerLayoutResponse>("/api/organizers/$id", requiresSession = true)
        if (response.id != id) throw ApiException(ApiError.INVALID_RESPONSE)
        return response.toModel()
    }
}
