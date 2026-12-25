package com.elcomp.medicationorganizer.features.medications.data

import com.elcomp.medicationorganizer.core.demo.*

interface MedicationRepository {
    suspend fun medications(): List<Medication>
    suspend fun medication(medicationId: Long): MedicationDetails
    suspend fun createMedication(request: CreateMedication): Medication
    suspend fun updateMedication(medicationId: Long, request: UpdateMedication): Medication
    suspend fun updateMedicationStatus(medicationId: Long, request: UpdateMedicationStatus): Medication
    suspend fun replaceSchedule(medicationId: Long, request: ReplaceSchedule): MedicationSchedule
}
