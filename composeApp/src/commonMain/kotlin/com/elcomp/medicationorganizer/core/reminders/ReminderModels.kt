package com.elcomp.medicationorganizer.core.reminders

import kotlinx.serialization.Serializable

/** Reminders are planned this many days ahead, starting today. The app refreshes the window on every sync. */
const val REMINDER_HORIZON_DAYS = 7

/** iOS keeps at most 64 pending notifications per app; the plan stays below that on both platforms. */
const val MAX_SCHEDULED_REMINDERS = 60

enum class ReminderKind { DOSE, PREPARATION }

/**
 * One system notification at a local wall-clock minute. The ID is stable for the same dose or organizer, so
 * replacing the whole set never duplicates a reminder. Platforms convert [date] and [time] in the device's current
 * time zone when scheduling, which keeps a dose at 08:00 local after a time-zone change.
 */
@Serializable
data class ReminderSpec(
    val id: String,
    val kind: ReminderKind,
    val date: String,
    val time: String,
    val title: String,
    val body: String,
    /** Lets FE-19 open the exact dose from the notification. */
    val doseOccurrenceId: Long? = null,
    val userOrganizerId: Long,
)

/** Local preference only: the backend has no field for it. */
@Serializable
data class PreparationReminderSettings(
    val enabled: Boolean = false,
    /** ISO weekday, Monday = 1. */
    val weekday: Int = 7,
    val time: String = "18:00",
)

enum class ReminderPermission { GRANTED, DENIED, NOT_REQUESTED }

/** System notifications for the signed-in app. Implementations keep their own local storage. */
interface ReminderPlatform {
    suspend fun permission(): ReminderPermission

    /** Shows the system prompt when the platform still allows it and returns the resulting state. */
    suspend fun requestPermission(): ReminderPermission

    /** False when Android only allows inexact alarms; reminders may then arrive several minutes late. */
    fun exactAlarmsAllowed(): Boolean

    /** Schedules exactly [specs]: previously scheduled IDs that are missing from the list are cancelled. */
    suspend fun replaceAll(specs: List<ReminderSpec>)

    /** Removes every scheduled and delivered reminder of the current account. */
    suspend fun cancelAll()

    fun remindersEnabled(): Boolean

    fun setRemindersEnabled(enabled: Boolean)

    fun preparationSettings(): PreparationReminderSettings

    fun savePreparationSettings(settings: PreparationReminderSettings)

    fun openSystemSettings()
}
