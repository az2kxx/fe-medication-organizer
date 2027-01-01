package com.elcomp.medicationorganizer.core.reminders

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.elcomp.medicationorganizer.core.demo.DemoRepository
import com.elcomp.medicationorganizer.core.demo.Preparation
import com.elcomp.medicationorganizer.core.demo.PreparationStatus
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.core.time.currentLocalDate
import com.elcomp.medicationorganizer.resources.*
import org.jetbrains.compose.resources.getString

/** Shared reminder state for the signed-in app and the Settings section. */
@Stable
class ReminderController internal constructor(val platform: ReminderPlatform) {
    var permission by mutableStateOf(ReminderPermission.NOT_REQUESTED)
        private set
    var enabled by mutableStateOf(platform.remindersEnabled())
        private set
    var preparation by mutableStateOf(platform.preparationSettings())
        private set
    var scheduled by mutableStateOf<Int?>(null)
        internal set

    /** Changes whenever the reminders must be planned again. */
    var version by mutableIntStateOf(0)
        private set

    suspend fun refreshPermission() {
        permission = platform.permission()
    }

    /** Asks for the system permission only now, when the user turns reminders on. */
    suspend fun enable() {
        permission = platform.requestPermission()
        if (permission == ReminderPermission.GRANTED) {
            platform.setRemindersEnabled(true)
            enabled = true
            version++
        }
    }

    suspend fun disable() {
        platform.setRemindersEnabled(false)
        enabled = false
        scheduled = null
        platform.cancelAll()
        version++
    }

    fun savePreparation(settings: PreparationReminderSettings) {
        platform.savePreparationSettings(settings)
        preparation = settings
        version++
    }

    /** The day may have changed or permissions may have been edited in the system settings. */
    fun resync() {
        version++
    }
}

val LocalReminders = staticCompositionLocalOf<ReminderController?> { null }

/**
 * Replans every reminder after a data revision (plan, medication status, intake, preparation), a settings change,
 * a return to the foreground and a new sign-in. Without permission or MOCK data, nothing stays scheduled.
 */
@Composable
internal fun ReminderSyncEffect(controller: ReminderController, services: AppServices, revision: Long) {
    OnAppResumed(controller::resync)
    LaunchedEffect(controller, services, revision, controller.version) {
        controller.refreshPermission()
        val demo = services.demo
        val assignments = services.assignments
        if (!controller.enabled || controller.permission != ReminderPermission.GRANTED ||
            demo == null || assignments == null
        ) {
            controller.platform.cancelAll()
            controller.scheduled = null
            return@LaunchedEffect
        }
        val specs = try {
            val today = currentLocalDate()
            val inputs = assignments.list().filter { it.active }.map { assignment ->
                val model = demo.organizerModel(assignment.organizerModelId)
                OrganizerReminderInput(
                    userOrganizerId = assignment.id,
                    organizerName = assignment.displayName ?: model.name,
                    doses = demo.weeklyPlan(today, assignment.id),
                    compartmentLabels = model.compartments.associate { it.id to it.label },
                    readyPeriodEnd = demo.preparationOrNull(assignment.id)
                        ?.takeIf { it.status == PreparationStatus.READY }?.periodEnd,
                )
            }
            planReminders(inputs, controller.preparation, today, currentLocalMinute()).map { it.localized() }
        } catch (_: ApiException) {
            // Keep what is already scheduled; the next revision or resume tries again.
            return@LaunchedEffect
        }
        controller.platform.replaceAll(specs)
        controller.scheduled = specs.size
    }
}

private suspend fun DemoRepository.preparationOrNull(organizerId: Long): Preparation? = try {
    currentPreparation(organizerId)
} catch (failure: ApiException) {
    if (failure.error == ApiError.NOT_FOUND) null else throw failure
}

internal suspend fun PlannedReminder.localized(): ReminderSpec {
    val dose = dose
    val (title, body) = if (kind == ReminderKind.DOSE && dose != null) {
        val amount = getString(Res.string.reminder_dose_amount, dose.doseAmountSnapshot.content, dose.doseUnitSnapshot)
        getString(Res.string.reminder_dose_title, time, dose.medicationName) to listOfNotNull(
            amount,
            compartmentLabel?.takeIf { it.isNotBlank() }?.let { getString(Res.string.reminder_dose_compartment, it) },
            getString(Res.string.reminder_dose_organizer, organizerName),
        ).joinToString(" · ")
    } else {
        getString(Res.string.reminder_preparation_title) to getString(Res.string.reminder_preparation_body, organizerName)
    }
    return ReminderSpec(id, kind, date, time, title, body, dose?.id, userOrganizerId)
}
