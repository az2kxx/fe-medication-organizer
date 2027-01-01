package com.elcomp.medicationorganizer.features.plan.data

import com.elcomp.medicationorganizer.core.demo.DemoRepository
import com.elcomp.medicationorganizer.core.demo.DoseOccurrence
import com.elcomp.medicationorganizer.features.organizers.data.OrganizerLayoutRepository
import com.elcomp.medicationorganizer.features.organizers.data.dto.OrganizerModelDetails

internal interface PlanRepository {
    suspend fun dailyPlan(date: String, organizerId: Long): List<DoseOccurrence>
    suspend fun weeklyPlan(weekStart: String, organizerId: Long): List<DoseOccurrence>
    suspend fun organizerModel(modelId: Long): OrganizerModelDetails
}

internal class DemoPlanRepository(private val demo: DemoRepository) : PlanRepository {
    override suspend fun dailyPlan(date: String, organizerId: Long) = demo.dailyPlan(date, organizerId)
    override suspend fun weeklyPlan(weekStart: String, organizerId: Long) = demo.weeklyPlan(weekStart, organizerId)
    override suspend fun organizerModel(modelId: Long) = demo.organizerModel(modelId)
}

internal class LivePlanRepository(
    private val doses: LiveDoseReads,
    private val layouts: OrganizerLayoutRepository,
) : PlanRepository {
    override suspend fun dailyPlan(date: String, organizerId: Long) = doses.plan(date, organizerId, weekly = false)
    override suspend fun weeklyPlan(weekStart: String, organizerId: Long) = doses.plan(weekStart, organizerId, weekly = true)
    override suspend fun organizerModel(modelId: Long) = layouts.model(modelId)
}
