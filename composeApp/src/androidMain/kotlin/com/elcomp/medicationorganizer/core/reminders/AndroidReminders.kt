package com.elcomp.medicationorganizer.core.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.elcomp.medicationorganizer.resources.Res
import com.elcomp.medicationorganizer.resources.reminder_channel_name
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.stringResource

/** Extras on the launch intent of a tapped reminder, for opening the dose (FE-19). */
const val EXTRA_REMINDER_DOSE_ID = "com.elcomp.medicationorganizer.reminder.DOSE_ID"
const val EXTRA_REMINDER_ORGANIZER_ID = "com.elcomp.medicationorganizer.reminder.ORGANIZER_ID"

private const val ChannelId = "medication_reminders"
private const val ActionFire = "com.elcomp.medicationorganizer.reminder.FIRE"
private const val ExtraReminderId = "com.elcomp.medicationorganizer.reminder.ID"

@Composable
internal actual fun rememberReminderPlatform(): ReminderPlatform {
    val context = LocalContext.current.applicationContext
    val channelName = stringResource(Res.string.reminder_channel_name)
    // One holder across recompositions links the system prompt's result to the suspended request.
    val pending = remember { PendingPermission() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pending.deferred?.complete(granted)
    }
    val currentLauncher by rememberUpdatedState(launcher)
    return remember(context, channelName) {
        AndroidReminderPlatform(context, channelName) {
            CompletableDeferred<Boolean>().also { deferred ->
                pending.deferred = deferred
                currentLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }.await()
        }
    }
}

private class PendingPermission {
    var deferred: CompletableDeferred<Boolean>? = null
}

@Composable
internal actual fun OnAppResumed(onResume: () -> Unit) {
    val notify by rememberUpdatedState(onResume)
    LifecycleResumeEffect(Unit) {
        notify()
        onPauseOrDispose { }
    }
}

internal actual fun currentLocalMinute(): String = Calendar.getInstance().let {
    String.format(
        Locale.ROOT,
        "%04d-%02d-%02dT%02d:%02d",
        it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH),
        it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE),
    )
}

class AndroidReminderPlatform internal constructor(
    context: Context,
    private val channelName: String,
    private val askForNotifications: suspend () -> Boolean,
) : ReminderPlatform {
    private val context = context.applicationContext
    private val store = ReminderStore(this.context)

    override suspend fun permission(): ReminderPermission = when {
        notificationsAllowed(context) -> ReminderPermission.GRANTED
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> ReminderPermission.DENIED
        store.permissionRequested -> ReminderPermission.DENIED
        else -> ReminderPermission.NOT_REQUESTED
    }

    override suspend fun requestPermission(): ReminderPermission {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsAllowed(context)) {
            store.permissionRequested = true
            askForNotifications()
        }
        return permission()
    }

    override fun exactAlarmsAllowed(): Boolean = exactAlarmsAllowed(context)

    override suspend fun replaceAll(specs: List<ReminderSpec>) {
        store.channelName = channelName
        val ids = specs.map(ReminderSpec::id).toSet()
        store.specs.filter { it.id !in ids }.forEach { ReminderAlarms.cancel(context, it.id) }
        specs.forEach { ReminderAlarms.schedule(context, it) }
        store.specs = specs
    }

    override suspend fun cancelAll() {
        store.specs.forEach { ReminderAlarms.cancel(context, it.id) }
        store.specs = emptyList()
        // A delivered reminder is no longer among the specs once its time has passed. The app posts only
        // reminders, so clearing all of its notifications removes every one of this account.
        NotificationManagerCompat.from(context).cancelAll()
    }

    override fun remindersEnabled(): Boolean = store.enabled

    override fun setRemindersEnabled(enabled: Boolean) {
        store.enabled = enabled
    }

    override fun preparationSettings(): PreparationReminderSettings = store.preparation

    override fun savePreparationSettings(settings: PreparationReminderSettings) {
        store.preparation = settings
    }

    override fun openSystemSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        }
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Shows the notification of one scheduled reminder. */
class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ActionFire) return
        val id = intent.getStringExtra(ExtraReminderId) ?: return
        val store = ReminderStore(context)
        // A reminder replaced since it was scheduled no longer exists in the store and stays silent.
        val spec = store.specs.firstOrNull { it.id == id } ?: return
        if (!notificationsAllowed(context)) return
        ensureChannel(context, store.channelName)

        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            spec.doseOccurrenceId?.let { putExtra(EXTRA_REMINDER_DOSE_ID, it) }
            putExtra(EXTRA_REMINDER_ORGANIZER_ID, spec.userOrganizerId)
        }
        val notification = NotificationCompat.Builder(context, ChannelId)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(spec.title)
            .setContentText(spec.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(spec.body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .apply {
                open?.let {
                    setContentIntent(
                        PendingIntent.getActivity(
                            context, id.hashCode(), it,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                }
            }
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id.hashCode(), notification)
        } catch (_: SecurityException) {
            // The permission was revoked between the check and the post.
        }
    }
}

/**
 * Restores alarms after a reboot, an app update, a clock or time-zone change and a change of the exact-alarm
 * permission. Each spec is converted again from its local date and time, so 08:00 stays 08:00 in the new zone.
 */
class ReminderRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in RestoreActions) return
        ReminderStore(context).specs.forEach { ReminderAlarms.schedule(context, it) }
    }

    private companion object {
        val RestoreActions = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}

internal object ReminderAlarms {
    fun schedule(context: Context, spec: ReminderSpec) {
        val at = localEpochMillis(spec.date, spec.time) ?: return
        if (at <= System.currentTimeMillis()) {
            cancel(context, spec.id)
            return
        }
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = alarmIntent(context, spec.id, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        if (exactAlarmsAllowed(context)) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }

    fun cancel(context: Context, id: String) {
        val intent = alarmIntent(context, id, PendingIntent.FLAG_NO_CREATE) ?: return
        context.getSystemService(AlarmManager::class.java)?.cancel(intent)
        intent.cancel()
    }

    private fun alarmIntent(context: Context, id: String, flag: Int): PendingIntent? = PendingIntent.getBroadcast(
        context,
        id.hashCode(),
        Intent(context, ReminderAlarmReceiver::class.java)
            .setAction(ActionFire)
            // The data URI makes each reminder's intent distinct, independent of hash collisions.
            .setData(Uri.parse("elcomp-reminder://$id"))
            .putExtra(ExtraReminderId, id),
        flag or PendingIntent.FLAG_IMMUTABLE,
    )

    /** The local wall-clock minute in the device's current time zone, or null for an invalid value. */
    fun localEpochMillis(date: String, time: String): Long? {
        val day = Regex("([0-9]{4})-([0-9]{2})-([0-9]{2})").matchEntire(date) ?: return null
        val minute = Regex("([0-9]{2}):([0-9]{2})").matchEntire(time) ?: return null
        val (year, month, dayOfMonth) = day.destructured
        val (hour, minuteOfHour) = minute.destructured
        return Calendar.getInstance().apply {
            clear()
            isLenient = false
            set(year.toInt(), month.toInt() - 1, dayOfMonth.toInt(), hour.toInt(), minuteOfHour.toInt(), 0)
        }.runCatching { timeInMillis }.getOrNull()
    }
}

private fun notificationsAllowed(context: Context): Boolean {
    val permitted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || ContextCompat.checkSelfPermission(
        context, Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED
    return permitted && NotificationManagerCompat.from(context).areNotificationsEnabled()
}

private fun exactAlarmsAllowed(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

private fun ensureChannel(context: Context, name: String) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val channel = NotificationChannel(ChannelId, name, NotificationManager.IMPORTANCE_HIGH)
    context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
}

/** Local storage of reminder state. Nothing here is sent to the backend. */
internal class ReminderStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(StoreName, Context.MODE_PRIVATE)

    var specs: List<ReminderSpec>
        get() = preferences.getString(SpecsKey, null)
            ?.let { runCatching { json.decodeFromString(SpecList, it) }.getOrNull() }
            .orEmpty()
        set(value) {
            preferences.edit().putString(SpecsKey, json.encodeToString(SpecList, value)).apply()
        }

    var enabled: Boolean
        get() = preferences.getBoolean(EnabledKey, false)
        set(value) {
            preferences.edit().putBoolean(EnabledKey, value).apply()
        }

    var permissionRequested: Boolean
        get() = preferences.getBoolean(RequestedKey, false)
        set(value) {
            preferences.edit().putBoolean(RequestedKey, value).apply()
        }

    var channelName: String
        get() = preferences.getString(ChannelKey, null) ?: "Medication reminders"
        set(value) {
            preferences.edit().putString(ChannelKey, value).apply()
        }

    var preparation: PreparationReminderSettings
        get() = preferences.getString(PreparationKey, null)
            ?.let { runCatching { json.decodeFromString(PreparationReminderSettings.serializer(), it) }.getOrNull() }
            ?: PreparationReminderSettings()
        set(value) {
            preferences.edit()
                .putString(PreparationKey, json.encodeToString(PreparationReminderSettings.serializer(), value))
                .apply()
        }

    private companion object {
        const val StoreName = "elcomp_reminders"
        const val SpecsKey = "specs.v1"
        const val EnabledKey = "enabled.v1"
        const val RequestedKey = "permission_requested.v1"
        const val ChannelKey = "channel_name.v1"
        const val PreparationKey = "preparation.v1"
        val SpecList = ListSerializer(ReminderSpec.serializer())
        val json = Json { ignoreUnknownKeys = true }
    }
}
