package com.elcomp.medicationorganizer.core.reminders

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitHour
import platform.Foundation.NSCalendarUnitMinute
import platform.Foundation.NSCalendarUnitMonth
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusNotDetermined
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNCalendarNotificationTrigger
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** userInfo keys of a delivered reminder, for opening the dose (FE-19). */
const val REMINDER_DOSE_ID_KEY = "doseOccurrenceId"
const val REMINDER_ORGANIZER_ID_KEY = "userOrganizerId"

@Composable
internal actual fun rememberReminderPlatform(): ReminderPlatform = remember { IosReminderPlatform() }

@Composable
internal actual fun OnAppResumed(onResume: () -> Unit) {
    val notify by rememberUpdatedState(onResume)
    DisposableEffect(Unit) {
        val center = NSNotificationCenter.defaultCenter
        val observer = center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) {
            notify()
        }
        notify()
        onDispose { center.removeObserver(observer) }
    }
}

internal actual fun currentLocalMinute(): String {
    val parts = NSCalendar.currentCalendar.components(
        NSCalendarUnitYear or NSCalendarUnitMonth or NSCalendarUnitDay or NSCalendarUnitHour or NSCalendarUnitMinute,
        NSDate(),
    )
    fun Long.pad(length: Int) = toString().padStart(length, '0')
    return "${parts.year.pad(4)}-${parts.month.pad(2)}-${parts.day.pad(2)}T${parts.hour.pad(2)}:${parts.minute.pad(2)}"
}

/**
 * Calendar triggers carry local date components, so iOS itself follows time-zone changes and keeps pending
 * requests across restarts. Adding a request with an existing identifier replaces it, so IDs never duplicate.
 */
internal class IosReminderPlatform : ReminderPlatform {
    private val center = UNUserNotificationCenter.currentNotificationCenter()
    private val defaults = NSUserDefaults.standardUserDefaults

    override suspend fun permission(): ReminderPermission = suspendCancellableCoroutine { continuation ->
        center.getNotificationSettingsWithCompletionHandler { settings ->
            val state = when (settings?.authorizationStatus) {
                UNAuthorizationStatusAuthorized, UNAuthorizationStatusProvisional, UNAuthorizationStatusEphemeral ->
                    ReminderPermission.GRANTED
                UNAuthorizationStatusNotDetermined, null -> ReminderPermission.NOT_REQUESTED
                else -> ReminderPermission.DENIED
            }
            dispatch_async(dispatch_get_main_queue()) { if (continuation.isActive) continuation.resume(state) }
        }
    }

    override suspend fun requestPermission(): ReminderPermission {
        if (permission() == ReminderPermission.NOT_REQUESTED) {
            suspendCancellableCoroutine { continuation ->
                center.requestAuthorizationWithOptions(
                    UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge,
                ) { _, _ ->
                    dispatch_async(dispatch_get_main_queue()) { if (continuation.isActive) continuation.resume(Unit) }
                }
            }
        }
        return permission()
    }

    override fun exactAlarmsAllowed(): Boolean = true

    override suspend fun replaceAll(specs: List<ReminderSpec>) {
        val ids = specs.map(ReminderSpec::id).toSet()
        val stale = scheduledIds.filter { it !in ids }
        if (stale.isNotEmpty()) center.removePendingNotificationRequestsWithIdentifiers(stale)
        specs.forEach { spec -> request(spec)?.let { center.addNotificationRequest(it, withCompletionHandler = null) } }
        scheduledIds = ids.toList()
    }

    override suspend fun cancelAll() {
        val ids = scheduledIds
        if (ids.isNotEmpty()) center.removePendingNotificationRequestsWithIdentifiers(ids)
        scheduledIds = emptyList()
        // A delivered reminder is no longer scheduled once its time has passed. The app posts only reminders,
        // so clearing all delivered notifications removes every one of this account.
        center.removeAllDeliveredNotifications()
    }

    override fun remindersEnabled(): Boolean = defaults.boolForKey(EnabledKey)

    override fun setRemindersEnabled(enabled: Boolean) {
        defaults.setBool(enabled, forKey = EnabledKey)
    }

    override fun preparationSettings(): PreparationReminderSettings = defaults.stringForKey(PreparationKey)
        ?.let { runCatching { json.decodeFromString(PreparationReminderSettings.serializer(), it) }.getOrNull() }
        ?: PreparationReminderSettings()

    override fun savePreparationSettings(settings: PreparationReminderSettings) {
        defaults.setObject(json.encodeToString(PreparationReminderSettings.serializer(), settings), forKey = PreparationKey)
    }

    override fun openSystemSettings() {
        val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
        UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
    }

    private var scheduledIds: List<String>
        get() = defaults.stringForKey(IdsKey)
            ?.let { runCatching { json.decodeFromString(IdList, it) }.getOrNull() }
            .orEmpty()
        set(value) {
            defaults.setObject(json.encodeToString(IdList, value), forKey = IdsKey)
        }

    private fun request(spec: ReminderSpec): UNNotificationRequest? {
        val day = Regex("([0-9]{4})-([0-9]{2})-([0-9]{2})").matchEntire(spec.date) ?: return null
        val minute = Regex("([0-9]{2}):([0-9]{2})").matchEntire(spec.time) ?: return null
        val components = NSDateComponents().apply {
            year = day.groupValues[1].toLong()
            month = day.groupValues[2].toLong()
            this.day = day.groupValues[3].toLong()
            hour = minute.groupValues[1].toLong()
            this.minute = minute.groupValues[2].toLong()
        }
        val content = UNMutableNotificationContent().apply {
            setTitle(spec.title)
            setBody(spec.body)
            setSound(UNNotificationSound.defaultSound)
            setUserInfo(
                buildMap<Any?, Any?> {
                    spec.doseOccurrenceId?.let { put(REMINDER_DOSE_ID_KEY, it) }
                    put(REMINDER_ORGANIZER_ID_KEY, spec.userOrganizerId)
                },
            )
        }
        val trigger = UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(components, repeats = false)
        return UNNotificationRequest.requestWithIdentifier(spec.id, content, trigger)
    }

    private companion object {
        const val EnabledKey = "com.elcomp.medicationorganizer.reminders.enabled.v1"
        const val PreparationKey = "com.elcomp.medicationorganizer.reminders.preparation.v1"
        const val IdsKey = "com.elcomp.medicationorganizer.reminders.ids.v1"
        val IdList = ListSerializer(String.serializer())
        val json = Json { ignoreUnknownKeys = true }
    }
}
