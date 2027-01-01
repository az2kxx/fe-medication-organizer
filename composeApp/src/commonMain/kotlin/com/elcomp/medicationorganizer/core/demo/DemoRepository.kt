package com.elcomp.medicationorganizer.core.demo

import com.elcomp.medicationorganizer.core.network.ApiClient
import com.elcomp.medicationorganizer.features.medications.data.MedicationRepository
import com.elcomp.medicationorganizer.features.organizers.data.dto.OrganizerModelDetails
import io.ktor.http.encodeURLQueryComponent
import kotlin.time.Instant
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

const val DEMO_DATE = "2026-11-02"
const val DEMO_ORGANIZER_ID = 1L
const val DEMO_MODEL_ID = 1L
const val DOSE_HISTORY_MAX_DAYS = 31

/** Provisional demo payloads and routes. AppServices exposes this repository only in MOCK. */
class DemoRepository internal constructor(private val api: ApiClient) : MedicationRepository {
    /** Same public catalog route and DTO as OrganizerCatalogRepository.model. */
    suspend fun organizerModel(modelId: Long = DEMO_MODEL_ID): OrganizerModelDetails =
        api.get("/api/organizer-models/$modelId")

    override suspend fun medications(): List<Medication> = api.get("/api/medications", requiresSession = true)

    override suspend fun medication(medicationId: Long): MedicationDetails =
        api.get("/api/medications/$medicationId", requiresSession = true)

    suspend fun currentSchedule(medicationId: Long): MedicationSchedule =
        api.get("/api/medications/$medicationId/schedule", requiresSession = true)

    override suspend fun createMedication(request: CreateMedication): Medication =
        api.post("/api/medications", request, requiresSession = true)

    override suspend fun updateMedication(medicationId: Long, request: UpdateMedication): Medication =
        api.patch("/api/medications/$medicationId", request, requiresSession = true)

    override suspend fun updateMedicationStatus(medicationId: Long, request: UpdateMedicationStatus): Medication =
        api.patch("/api/medications/$medicationId/status", request, requiresSession = true)

    override suspend fun replaceSchedule(medicationId: Long, request: ReplaceSchedule): MedicationSchedule =
        api.put("/api/medications/$medicationId/schedule", request, requiresSession = true)

    suspend fun dailyPlan(date: String = DEMO_DATE, organizerId: Long = DEMO_ORGANIZER_ID): List<DoseOccurrence> =
        api.get(
            "/api/plan/daily?date=${date.encodeURLQueryComponent()}&organizerId=$organizerId",
            requiresSession = true,
        )

    suspend fun weeklyPlan(weekStart: String = DEMO_DATE, organizerId: Long = DEMO_ORGANIZER_ID): List<DoseOccurrence> =
        api.get(
            "/api/plan/weekly?weekStart=${weekStart.encodeURLQueryComponent()}&organizerId=$organizerId",
            requiresSession = true,
        )

    suspend fun startPreparation(request: StartPreparation, organizerId: Long = DEMO_ORGANIZER_ID): Preparation =
        api.post("/api/users/me/organizers/$organizerId/preparations", request, requiresSession = true)

    suspend fun currentPreparation(organizerId: Long = DEMO_ORGANIZER_ID): Preparation =
        api.get("/api/users/me/organizers/$organizerId/preparations/current", requiresSession = true)

    suspend fun markCompartment(
        preparationId: Long,
        compartmentId: Long,
        request: UpdateCompartment,
    ): CompartmentProgress = api.patch(
        "/api/preparations/$preparationId/compartments/$compartmentId",
        request,
        requiresSession = true,
    )

    suspend fun completePreparation(preparationId: Long): Preparation =
        api.post("/api/preparations/$preparationId/complete", requiresSession = true)

    suspend fun recordIntake(occurrenceId: Long, request: RecordIntake): IntakeRecord =
        api.post("/api/dose-occurrences/$occurrenceId/intake", request, requiresSession = true)

    suspend fun intakeHistory(from: String = DEMO_DATE, to: String = from): List<IntakeRecord> =
        api.get(
            "/api/intake?from=${from.encodeURLQueryComponent()}&to=${to.encodeURLQueryComponent()}",
            requiresSession = true,
        )

    /** Joined, account-wide MOCK projection, including occurrences whose organizer is no longer active. */
    suspend fun doseHistory(from: String, to: String): List<DoseHistoryEntry> =
        api.get(
            "/api/intake?from=${from.encodeURLQueryComponent()}&to=${to.encodeURLQueryComponent()}&include=occurrences",
            requiresSession = true,
        )
}

@Serializable
data class CreateMedication(
    val name: String,
    val doseAmount: JsonPrimitive,
    val doseUnit: String,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault val startDate: String = DEMO_DATE,
    val endDate: String? = null,
    val strengthValue: JsonPrimitive? = null,
    val strengthUnit: String? = null,
    val form: MedicationForm? = null,
    val userOrganizerId: Long? = null,
)

/** Provisional full set of editable fields sent to the medication PATCH route in MOCK. */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
data class UpdateMedication(
    val name: String,
    val doseAmount: JsonPrimitive,
    val doseUnit: String,
    val startDate: String,
    @EncodeDefault val endDate: String? = null,
    @EncodeDefault val strengthValue: JsonPrimitive? = null,
    @EncodeDefault val strengthUnit: String? = null,
    @EncodeDefault val form: MedicationForm? = null,
)

@Serializable
data class UpdateMedicationStatus(val status: MedicationStatus)

@Serializable
data class Medication(val id: Long, val name: String, val status: MedicationStatus)

/** LIVE embeds the latest schedule. MOCK reads the schedule separately. */
@Serializable
data class MedicationDetails(
    val id: Long,
    val name: String,
    val status: MedicationStatus,
    val doseAmount: JsonPrimitive?,
    val doseUnit: String?,
    val startDate: String,
    val endDate: String? = null,
    val strengthValue: JsonPrimitive? = null,
    val strengthUnit: String? = null,
    val form: MedicationForm? = null,
    val userOrganizerId: Long? = null,
    val schedule: MedicationSchedule? = null,
)

@Serializable
enum class MedicationForm { TABLET, CAPSULE, LIQUID, OTHER }

@Serializable
enum class MedicationStatus { ACTIVE, SUSPENDED, INACTIVE }

@Serializable
data class ReplaceSchedule(
    val validFrom: String,
    val days: Set<Int>,
    val times: List<ScheduleTime>,
    val validUntil: String? = null,
    val userOrganizerId: Long? = null,
)

@Serializable
data class ScheduleTime(val time: String, val timeOfDay: TimeOfDay? = null)

@Serializable
enum class TimeOfDay { MORNING, NOON, EVENING, NIGHT, OTHER }

@Serializable
data class MedicationSchedule(
    val id: Long,
    val medicationId: Long,
    val validFrom: String,
    val days: Set<Int>,
    val times: List<ScheduleTime>,
    val validUntil: String? = null,
    val userOrganizerId: Long? = null,
)

@Serializable
data class DoseOccurrence(
    val id: Long,
    val medicationId: Long,
    val medicationName: String,
    val userOrganizerId: Long,
    val compartmentDefinitionId: Long?,
    val scheduledDate: String,
    val scheduledTime: String,
    val doseAmountSnapshot: JsonPrimitive,
    val doseUnitSnapshot: String,
    val status: DoseStatus,
)

@Serializable
enum class DoseStatus { PENDING, TAKEN, SKIPPED, MISSED }

@Serializable
data class StartPreparation(val periodStart: String, val periodEnd: String)

@Serializable
data class Preparation(
    val id: Long,
    val userOrganizerId: Long,
    val periodStart: String,
    val periodEnd: String,
    val status: PreparationStatus,
    val compartments: List<CompartmentProgress>,
    val completedAt: Instant? = null,
)

@Serializable
enum class PreparationStatus { IN_PROGRESS, READY, CANCELLED }

@Serializable
data class UpdateCompartment(val status: CompartmentStatus, val note: String? = null)

@Serializable
data class CompartmentProgress(
    val id: Long,
    val compartmentDefinitionId: Long,
    val status: CompartmentStatus,
    val checkedAt: Instant? = null,
    val note: String? = null,
)

@Serializable
enum class CompartmentStatus { UNCHECKED, PREPARED, INTENTIONALLY_EMPTY }

@Serializable
data class RecordIntake(val status: IntakeStatus, val occurredAt: Instant? = null, val note: String? = null)

@Serializable
enum class IntakeStatus { TAKEN, SKIPPED }

@Serializable
data class IntakeRecord(
    val id: Long,
    val doseOccurrenceId: Long,
    val status: IntakeStatus,
    val occurredAt: Instant?,
    val recordedAt: Instant,
    val note: String? = null,
)

@Serializable
data class DoseHistoryEntry(val occurrence: DoseOccurrence, val record: IntakeRecord? = null)
