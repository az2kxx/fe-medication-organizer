package com.elcomp.medicationorganizer.core.demo

import com.elcomp.medicationorganizer.core.network.apiJson
import com.elcomp.medicationorganizer.core.time.isoWeekday
import com.elcomp.medicationorganizer.features.organizers.data.AssignOrganizerRequest
import com.elcomp.medicationorganizer.features.organizers.data.UpdateOrganizerAssignment
import com.elcomp.medicationorganizer.features.organizers.data.UserOrganizer
import com.elcomp.medicationorganizer.features.organizers.data.dto.OrganizerModelDetails
import com.elcomp.medicationorganizer.features.organizers.data.dto.UserOrganizerResponse
import com.elcomp.medicationorganizer.features.organizers.data.dto.toSummary
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonPrimitive

/** DemoSession serializes all calls to the routes and reset. */
internal class DemoRoutes(private val clock: Clock, private val empty: Boolean = false) {
    private var state = DemoState(empty, clock)

    suspend fun reset() {
        state = DemoState(empty, clock)
    }

    fun assignedOrganizers(userId: Long): List<UserOrganizerResponse> = state.listAssignments().map {
        UserOrganizerResponse(it.id, userId, it.organizerModelId, it.displayName, it.active, it.isDefault, it.assignedAt)
    }

    suspend fun MockRequestHandleScope.handle(request: HttpRequestData): HttpResponseData {
        val path = request.url.encodedPath
        val segments = path.split('/')
        val ids = segments.mapNotNull(String::toLongOrNull)
        val route = segments.joinToString("/") { if (it.toLongOrNull() == null) it else "{id}" }
        val query = request.url.parameters

        fun id(index: Int = 0): Long = ids.getOrNull(index) ?: missing("Unknown demo resource")
        fun date(name: String): String = requireNotNull(query[name]) { "Missing $name" }
        fun organizerId(): Long = requireNotNull(query["organizerId"]?.toLongOrNull()) { "Invalid organizerId" }

        return try {
            when ("${request.method.value} $route") {
                "GET /api/organizer-models" -> {
                    val productCode = query["productCode"]
                    val qrCode = query["qrCode"]
                    require(productCode == null || qrCode == null)
                    val models = when {
                        productCode != null -> DemoCatalog.findByProductCode(productCode)
                        qrCode != null -> DemoCatalog.findByQrCode(qrCode)
                        else -> DemoCatalog.models
                    }
                    json(models.map(OrganizerModelDetails::toSummary))
                }
                "GET /api/organizer-models/{id}" -> json(DemoCatalog.model(id()) ?: missing("Unknown demo model"))
                "GET /api/organizers/{id}" -> json(DemoCatalog.layout(id()) ?: missing("Unknown demo organizer"))
                "GET /api/users/me/organizers" -> json(state.listAssignments())
                "GET /api/users/me/organizers/{id}" -> json(state.assignment(id()))
                "POST /api/users/me/organizers" -> json(state.assignOrganizer(request.decode()), HttpStatusCode.Created)
                "PATCH /api/users/me/organizers/{id}" -> json(state.updateAssignment(id(), request.decode()))
                "DELETE /api/users/me/organizers/{id}" -> {
                    state.removeAssignment(id())
                    respond("", HttpStatusCode.NoContent)
                }
                "GET /api/medications" -> json(state.medications())
                "GET /api/medications/{id}" -> json(state.medication(id()))
                "POST /api/medications" -> json(state.createMedication(request.decode()), HttpStatusCode.Created)
                "PATCH /api/medications/{id}" -> json(state.updateMedication(id(), request.decode()))
                "PATCH /api/medications/{id}/status" -> json(state.updateMedicationStatus(id(), request.decode()))
                "PUT /api/medications/{id}/schedule" -> json(state.replaceSchedule(id(), request.decode()))
                "GET /api/medications/{id}/schedule" -> json(state.currentSchedule(id()))
                "GET /api/plan/daily" -> json(state.dailyPlan(organizerId(), date("date")))
                "GET /api/plan/weekly" -> json(state.weeklyPlan(organizerId(), date("weekStart")))
                "POST /api/users/me/organizers/{id}/preparations" ->
                    json(state.startPreparation(id(), request.decode()), HttpStatusCode.Created)
                "GET /api/users/me/organizers/{id}/preparations/current" -> json(state.currentPreparation(id()))
                "PATCH /api/preparations/{id}/compartments/{id}" ->
                    json(state.markCompartment(id(), id(1), request.decode()))
                "POST /api/preparations/{id}/complete" -> json(state.completePreparation(id()))
                "POST /api/dose-occurrences/{id}/intake" ->
                    json(state.recordIntake(id(), request.decode()), HttpStatusCode.Created)
                "GET /api/intake" -> if (query["include"] == "occurrences") {
                    json(state.doseHistory(date("from"), date("to")))
                } else {
                    json(state.intakeHistory(date("from"), date("to")))
                }
                else -> missing("Unknown demo route")
            }
        } catch (error: DemoFailure) {
            respond(error.message.orEmpty(), error.status)
        } catch (_: SerializationException) {
            respond("Invalid demo request body", HttpStatusCode.BadRequest)
        } catch (_: IllegalArgumentException) {
            respond("Invalid demo request", HttpStatusCode.BadRequest)
        }
    }
}

private suspend inline fun <reified Request> HttpRequestData.decode(): Request =
    apiJson.decodeFromString(body.toByteArray().decodeToString())

private inline fun <reified Response> MockRequestHandleScope.json(
    response: Response,
    status: HttpStatusCode = HttpStatusCode.OK,
): HttpResponseData = respond(
    apiJson.encodeToString(response),
    status,
    headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
)

private class DemoFailure(val status: HttpStatusCode, message: String) : Exception(message)

private fun missing(message: String): Nothing = throw DemoFailure(HttpStatusCode.NotFound, message)

private fun conflict(message: String): Nothing = throw DemoFailure(HttpStatusCode.Conflict, message)

private val demoNow = Instant.parse("${DEMO_DATE}T09:00:00Z")
private val dateFormat = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
private val timeFormat = Regex("([01][0-9]|2[0-3]):[0-5][0-9]")
private val decimalFormat = Regex("[0-9]+(\\.[0-9]+)?")
private const val secondsPerDay = 86_400L
private const val backupAssignmentId = 101L

private fun dayOf(date: String): Long {
    require(dateFormat.matches(date))
    return Instant.parse("${date}T00:00:00Z").epochSeconds / secondsPerDay
}

private fun dateOf(day: Long): String = Instant.fromEpochSeconds(day * secondsPerDay).toString().substringBefore('T')

private fun JsonPrimitive.isPositiveDecimal(): Boolean =
    !isString && decimalFormat.matches(content) && content.any { it in '1'..'9' }

private class DemoState(empty: Boolean, private val clock: Clock) {
    private data class StoredMedication(val summary: Medication, val request: CreateMedication)
    private data class HistoricalPlan(val medication: StoredMedication, val schedules: List<MedicationSchedule>)
    private data class DoseKey(val medicationId: Long, val date: String, val time: String)
    private data class PreparationDose(
        val key: DoseKey,
        val name: String,
        val amount: JsonPrimitive,
        val unit: String,
        val strength: JsonPrimitive?,
        val strengthUnit: String?,
        val form: MedicationForm?,
    )

    private var nextId = 1L
    private var nextAssignmentId = backupAssignmentId + 1
    private val assignments = linkedMapOf(
        DEMO_ORGANIZER_ID to UserOrganizer(DEMO_ORGANIZER_ID, DEMO_MODEL_ID, "Moja kasetka", true, true, demoNow),
    )
    private val removedAssignments = mutableSetOf<Long>()
    private val medications = linkedMapOf<Long, StoredMedication>()
    private val medicationAssignments = mutableMapOf<Long, Long>()
    private val schedules = mutableMapOf<Long, MutableList<MedicationSchedule>>()
    private val plansBeforeDemoDate = mutableMapOf<Long, HistoricalPlan>()
    private val occurrences = linkedMapOf<DoseKey, DoseOccurrence>()
    private val intake = mutableListOf<IntakeRecord>()
    private val preparations = mutableMapOf<Long, Preparation>()
    private val checkedContents = mutableMapOf<Long, Set<PreparationDose>>()

    init {
        if (!empty) {
            assignments[backupAssignmentId] =
                UserOrganizer(backupAssignmentId, DEMO_MODEL_7X3_ID, "Kasetka zapasowa", true, false, demoNow)
            val medication = createMedication(CreateMedication("Lek demonstracyjny", JsonPrimitive(1), "TABLET"))
            replaceSchedule(
                medication.id,
                ReplaceSchedule(DEMO_DATE, setOf(1), listOf(ScheduleTime("08:00", TimeOfDay.MORNING))),
            )
        }
    }

    fun listAssignments(): List<UserOrganizer> = assignments.values.filter { it.id !in removedAssignments }

    fun assignment(id: Long): UserOrganizer =
        assignments[id]?.takeUnless { id in removedAssignments } ?: missing("Unknown demo organizer assignment")

    fun assignOrganizer(request: AssignOrganizerRequest): UserOrganizer {
        val model = DemoCatalog.model(request.organizerModelId) ?: missing("Unknown demo model")
        if (!model.active) conflict("Organizer model is withdrawn")
        val displayName = normalizeDisplayName(request.displayName)
        return UserOrganizer(nextAssignmentId++, model.id, displayName, true, false, demoNow)
            .also { assignments[it.id] = it }
    }

    fun updateAssignment(id: Long, request: UpdateOrganizerAssignment): UserOrganizer {
        val current = assignment(id)
        val displayName = normalizeDisplayName(request.displayName)
        if (request.isDefault && !request.active) conflict("Default organizer must be active")

        if (request.isDefault) {
            for (entry in assignments.entries) {
                if (entry.key != id && entry.value.isDefault) {
                    entry.setValue(entry.value.copy(isDefault = false))
                }
            }
        }
        return current.copy(displayName = displayName, active = request.active, isDefault = request.isDefault)
            .also { assignments[id] = it }
    }

    fun removeAssignment(id: Long) {
        assignments[id] = assignment(id).copy(active = false, isDefault = false)
        removedAssignments.add(id)
    }

    private fun normalizeDisplayName(value: String?): String? {
        require(value?.any(Char::isISOControl) != true)
        val name = value?.trim()
        require(name == null || name.length <= 32)
        return name?.takeUnless(String::isEmpty)
    }

    fun medications(): List<Medication> = medications.values.map(StoredMedication::summary)

    fun medication(id: Long): MedicationDetails {
        val stored = medications[id] ?: missing("Unknown demo medication")
        val fields = stored.request
        return MedicationDetails(
            id, stored.summary.name, stored.summary.status, fields.doseAmount, fields.doseUnit, fields.startDate,
            fields.endDate, fields.strengthValue, fields.strengthUnit, fields.form,
            schedules[id]?.lastOrNull()?.userOrganizerId ?: medicationAssignments[id],
        )
    }

    fun currentSchedule(id: Long): MedicationSchedule {
        if (id !in medications) missing("Unknown demo medication")
        return schedules[id]?.lastOrNull() ?: missing("No demo schedule")
    }

    fun createMedication(request: CreateMedication): Medication {
        val fields = validateMedication(request)
        val medication = Medication(nextId++, fields.name, MedicationStatus.ACTIVE)
        medications[medication.id] = StoredMedication(medication, fields)
        return medication
    }

    fun updateMedication(id: Long, request: UpdateMedication): Medication {
        val current = medications[id] ?: missing("Unknown demo medication")
        val fields = validateMedication(
            CreateMedication(
                name = request.name,
                doseAmount = request.doseAmount,
                doseUnit = request.doseUnit,
                startDate = request.startDate,
                endDate = request.endDate,
                strengthValue = request.strengthValue,
                strengthUnit = request.strengthUnit,
                form = request.form,
            ),
        )
        if (current.request == fields) return current.summary

        preservePastPlan(id)
        val updated = current.summary.copy(name = fields.name)
        medications[id] = StoredMedication(updated, fields)
        removePendingDoses(id, DEMO_DATE)
        return updated
    }

    fun updateMedicationStatus(id: Long, request: UpdateMedicationStatus): Medication {
        val current = medications[id] ?: missing("Unknown demo medication")
        if (current.summary.status == request.status) return current.summary

        preservePastPlan(id)
        val updated = current.summary.copy(status = request.status)
        medications[id] = current.copy(summary = updated)
        if (request.status != MedicationStatus.ACTIVE) removePendingDoses(id, DEMO_DATE)
        return updated
    }

    private fun validateMedication(request: CreateMedication): CreateMedication {
        require(request.name.isNotBlank() && request.doseUnit.isNotBlank())
        require(request.doseAmount.isPositiveDecimal())
        require(request.strengthValue?.isPositiveDecimal() != false)
        val start = dayOf(request.startDate)
        require(request.endDate?.let { dayOf(it) >= start } != false)
        return request.copy(name = request.name.trim())
    }

    fun replaceSchedule(medicationId: Long, request: ReplaceSchedule): MedicationSchedule {
        if (medicationId !in medications) missing("Unknown demo medication")
        val start = dayOf(request.validFrom)
        require(request.validUntil?.let { dayOf(it) >= start } != false)
        require(request.days.isNotEmpty() && request.days.all { it in 1..7 })
        require(request.times.isNotEmpty() && request.times.all { timeFormat.matches(it.time) })
        require(request.times.map(ScheduleTime::time).toSet().size == request.times.size)

        if (request.userOrganizerId != null) {
            requireActiveAssignment(request.userOrganizerId)
            medicationAssignments[medicationId] = request.userOrganizerId
        } else if (medicationId !in medicationAssignments) {
            val organizer = assignments.values.firstOrNull { it.active && it.isDefault }
                ?: assignments.values.firstOrNull(UserOrganizer::active)
            organizer?.let { medicationAssignments[medicationId] = it.id }
        }
        val versions = schedules.getOrPut(medicationId) { mutableListOf() }
        val latest = versions.lastOrNull()
        val assignedOrganizerId = medicationAssignments[medicationId]
        if (latest != null && latest.validFrom == request.validFrom && latest.validUntil == request.validUntil &&
            latest.days == request.days && latest.times == request.times && latest.userOrganizerId == assignedOrganizerId
        ) {
            return latest
        }
        preservePastPlan(medicationId)
        versions.removeAll { it.validFrom >= request.validFrom }
        versions.lastOrNull()?.let { previous ->
            if (previous.validUntil == null || previous.validUntil >= request.validFrom) {
                versions[versions.lastIndex] = previous.copy(validUntil = dateOf(start - 1))
            }
        }
        removePendingDoses(medicationId, maxOf(request.validFrom, DEMO_DATE))

        return MedicationSchedule(
            nextId++, medicationId, request.validFrom, request.days, request.times, request.validUntil, assignedOrganizerId,
        ).also(versions::add)
    }

    /** MOCK mutations take effect on DEMO_DATE. Past dates may be requested for the first time after an edit. */
    private fun preservePastPlan(medicationId: Long) {
        val versions = schedules[medicationId]
        if (!versions.isNullOrEmpty()) {
            plansBeforeDemoDate.getOrPut(medicationId) {
                HistoricalPlan(medications.getValue(medicationId), versions.toList())
            }
        }
    }

    private fun removePendingDoses(medicationId: Long, from: String) {
        occurrences.entries.removeAll { (key, dose) ->
            key.medicationId == medicationId && key.date >= from && dose.status == DoseStatus.PENDING
        }
    }

    fun dailyPlan(organizerId: Long, date: String): List<DoseOccurrence> {
        val day = dayOf(date)
        return plan(organizerId, day, day)
    }

    fun weeklyPlan(organizerId: Long, weekStart: String): List<DoseOccurrence> {
        val first = dayOf(weekStart)
        return plan(organizerId, first, first + 6)
    }

    fun startPreparation(organizerId: Long, request: StartPreparation): Preparation {
        val model = activeModel(organizerId)
        val first = dayOf(request.periodStart)
        val last = dayOf(request.periodEnd)
        require(last in first..(first + (model.daysCovered ?: 7) - 1))
        if (preparations[organizerId]?.status == PreparationStatus.IN_PROGRESS) {
            conflict("Preparation already in progress")
        }

        val days = (first..last).map(::isoWeekday).toSet()
        val sessionId = nextId++
        return Preparation(
            sessionId, organizerId, request.periodStart, request.periodEnd, PreparationStatus.IN_PROGRESS,
            model.compartments.filter { it.dayOfWeek == null || it.dayOfWeek in days }.map { definition ->
                CompartmentProgress(nextId++, definition.id, CompartmentStatus.UNCHECKED)
            },
        ).also { preparations[organizerId] = it }
    }

    fun currentPreparation(organizerId: Long): Preparation {
        requireActiveAssignment(organizerId)
        val session = preparations[organizerId] ?: missing("No demo preparation")
        return if (session.status == PreparationStatus.IN_PROGRESS) refreshChecks(session) else session
    }

    private fun plannedContents(session: Preparation): Map<Long?, Set<PreparationDose>> =
        plan(session.userOrganizerId, dayOf(session.periodStart), dayOf(session.periodEnd))
            .groupBy { it.compartmentDefinitionId }
            .mapValues { (_, doses) ->
                doses.map { dose ->
                    val medication = medications.getValue(dose.medicationId).request
                    PreparationDose(
                        DoseKey(dose.medicationId, dose.scheduledDate, dose.scheduledTime),
                        dose.medicationName, dose.doseAmountSnapshot, dose.doseUnitSnapshot,
                        medication.strengthValue, medication.strengthUnit, medication.form,
                    )
                }.toSet()
            }

    private fun refreshChecks(session: Preparation): Preparation {
        val contents = plannedContents(session)
        val compartments = session.compartments.map { progress ->
            if (progress.status == CompartmentStatus.UNCHECKED ||
                checkedContents[progress.id] == contents[progress.compartmentDefinitionId].orEmpty()
            ) progress else {
                checkedContents.remove(progress.id)
                progress.copy(status = CompartmentStatus.UNCHECKED, checkedAt = null)
            }
        }
        return session.copy(compartments = compartments).also { preparations[session.userOrganizerId] = it }
    }

    fun markCompartment(preparationId: Long, compartmentId: Long, request: UpdateCompartment): CompartmentProgress {
        val session = inProgress(preparationId)
        val index = session.compartments.indexOfFirst { it.compartmentDefinitionId == compartmentId }
        if (index == -1) missing("Unknown compartment for this session")
        val contents = plannedContents(session)[compartmentId].orEmpty()
        when (request.status) {
            CompartmentStatus.PREPARED -> if (contents.isEmpty()) conflict("Compartment has no planned doses")
            CompartmentStatus.INTENTIONALLY_EMPTY -> if (contents.isNotEmpty()) conflict("Compartment has planned doses")
            CompartmentStatus.UNCHECKED -> Unit
        }
        val progress = session.compartments[index].copy(
            status = request.status,
            checkedAt = demoNow.takeUnless { request.status == CompartmentStatus.UNCHECKED },
            note = request.note,
        )
        val compartments = session.compartments.toMutableList()
        compartments[index] = progress
        if (progress.status == CompartmentStatus.UNCHECKED) checkedContents.remove(progress.id)
        else checkedContents[progress.id] = contents
        preparations[session.userOrganizerId] = session.copy(compartments = compartments)
        return progress
    }

    fun completePreparation(id: Long): Preparation {
        val session = refreshChecks(inProgress(id))
        if (session.compartments.any { it.status == CompartmentStatus.UNCHECKED }) {
            conflict("Check every compartment against the current plan before completing preparation")
        }
        session.compartments.forEach { checkedContents.remove(it.id) }
        return session.copy(status = PreparationStatus.READY, completedAt = demoNow)
            .also { preparations[session.userOrganizerId] = it }
    }

    fun recordIntake(id: Long, request: RecordIntake): IntakeRecord {
        val (key, dose) = occurrences.entries.firstOrNull { it.value.id == id } ?: missing("Unknown demo dose")
        if (dose.status != DoseStatus.PENDING) conflict("Demo dose is not pending")
        val status = when (request.status) {
            IntakeStatus.TAKEN -> DoseStatus.TAKEN
            IntakeStatus.SKIPPED -> DoseStatus.SKIPPED
        }
        occurrences[key] = dose.copy(status = status)
        return IntakeRecord(nextId++, id, request.status, request.occurredAt, clock.now(), request.note).also(intake::add)
    }

    fun intakeHistory(from: String, to: String): List<IntakeRecord> {
        require(dayOf(to) >= dayOf(from))
        val doseIds = occurrences.values.filter { it.scheduledDate in from..to }.map(DoseOccurrence::id).toSet()
        return intake.filter { it.doseOccurrenceId in doseIds }
    }

    fun doseHistory(from: String, to: String): List<DoseHistoryEntry> {
        val first = dayOf(from)
        val last = dayOf(to)
        require(last - first in 0L until DOSE_HISTORY_MAX_DAYS.toLong())
        val lastHistoricalDay = dayOf(DEMO_DATE) - 1
        for (organizer in assignments.values) {
            // Keep earlier days readable after removal; new plans only use active assignments.
            val through = if (organizer.active) last else minOf(last, lastHistoricalDay)
            if (first <= through) {
                val model = checkNotNull(DemoCatalog.model(organizer.organizerModelId))
                materializeOccurrences(organizer.id, model, first, through)
            }
        }
        val recordsByDose = intake.associateBy(IntakeRecord::doseOccurrenceId)
        return occurrences.values
            .filter { dose ->
                dose.scheduledDate in from..to && (dose.scheduledDate < DEMO_DATE ||
                    dose.status != DoseStatus.PENDING || assignments[dose.userOrganizerId]?.active == true)
            }
            .sortedWith(compareByDescending<DoseOccurrence> { it.scheduledDate }
                .thenByDescending { it.scheduledTime }.thenBy { it.id })
            .map { DoseHistoryEntry(it, recordsByDose[it.id]) }
    }

    private fun plan(organizerId: Long, first: Long, last: Long): List<DoseOccurrence> {
        val model = activeModel(organizerId)
        materializeOccurrences(organizerId, model, first, last)
        val dates = dateOf(first)..dateOf(last)
        return occurrences.values.filter { it.userOrganizerId == organizerId && it.scheduledDate in dates }
            .sortedWith(compareBy(DoseOccurrence::scheduledDate, DoseOccurrence::scheduledTime, DoseOccurrence::id))
    }

    private fun materializeOccurrences(organizerId: Long, model: OrganizerModelDetails, first: Long, last: Long) {
        for (day in first..last) {
            val date = dateOf(day)
            val weekday = isoWeekday(day)
            for ((id, current) in medications) {
                val historical = if (date < DEMO_DATE) plansBeforeDemoDate[id] else null
                val medication = historical?.medication ?: current
                val summary = medication.summary
                if (summary.status != MedicationStatus.ACTIVE) continue
                val request = medication.request
                if (date < request.startDate || (request.endDate != null && date > request.endDate)) continue
                val versions = historical?.schedules ?: schedules[id]
                val schedule = versions?.lastOrNull {
                    date >= it.validFrom && (it.validUntil == null || date <= it.validUntil)
                } ?: continue
                if (schedule.userOrganizerId != organizerId) continue
                if (weekday !in schedule.days) continue

                for (time in schedule.times) {
                    val key = DoseKey(summary.id, date, time.time)
                    occurrences.getOrPut(key) {
                        val compartment = model.compartments.firstOrNull {
                            it.dayOfWeek == weekday && it.timeOfDay == time.timeOfDay
                        } ?: model.compartments.firstOrNull {
                            it.dayOfWeek == null && it.timeOfDay == time.timeOfDay
                        }
                        DoseOccurrence(
                            nextId++, summary.id, summary.name, organizerId, compartment?.id, date,
                            time.time, request.doseAmount, request.doseUnit, DoseStatus.PENDING,
                        )
                    }
                }
            }
        }
    }

    private fun inProgress(id: Long): Preparation {
        val session = preparations.values.firstOrNull { it.id == id } ?: missing("Unknown demo preparation")
        requireActiveAssignment(session.userOrganizerId)
        if (session.status != PreparationStatus.IN_PROGRESS) conflict("Preparation is already complete")
        return session
    }

    private fun requireActiveAssignment(id: Long): UserOrganizer =
        assignment(id).also { if (!it.active) conflict("Organizer assignment is inactive") }

    private fun activeModel(id: Long): OrganizerModelDetails =
        checkNotNull(DemoCatalog.model(requireActiveAssignment(id).organizerModelId))
}
