package com.elcomp.medicationorganizer

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.elcomp.medicationorganizer.app.App
import com.elcomp.medicationorganizer.core.demo.CreateMedication
import com.elcomp.medicationorganizer.core.demo.ReplaceSchedule
import com.elcomp.medicationorganizer.core.demo.ScheduleTime
import com.elcomp.medicationorganizer.core.demo.TimeOfDay
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.core.reminders.EXTRA_REMINDER_DOSE_ID
import com.elcomp.medicationorganizer.core.reminders.EXTRA_REMINDER_ORGANIZER_ID
import com.elcomp.medicationorganizer.core.reminders.ReminderAlarmReceiver
import com.elcomp.medicationorganizer.core.reminders.ReminderRestoreReceiver
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "pl-rPL-w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LocalRemindersTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val context get() = composeRule.activity.applicationContext
    private val alarms get() = shadowOf(context.getSystemService(AlarmManager::class.java))

    @Test
    fun turningRemindersOnAsksForPermissionAndSchedulesEveryUpcomingDose() = withApp { _ ->
        enableReminders(grant = true)

        // A daily 12:00 medication guarantees at least six future doses in any seven-day window.
        waitForAlarms { it >= 6 }
        composeRule.onNodeWithTag("reminders-state").assertTextEquals("Przypomnienia o dawkach są włączone.")
        val intents = alarms.scheduledAlarms.map { shadowOf(it.operation).savedIntent }
        assertTrue(intents.all { it.data.toString().startsWith("elcomp-reminder://dose-") })
        assertEquals("IDs keep one alarm per dose", intents.size, intents.map { it.data }.toSet().size)
    }

    @Test
    fun aFiredReminderShowsTimeMedicationAndOpensTheDose() = withApp { _ ->
        enableReminders(grant = true)
        waitForAlarms { it >= 6 }
        val alarm = alarms.scheduledAlarms.minBy { it.triggerAtTime }
        val fired = shadowOf(alarm.operation).savedIntent

        ReminderAlarmReceiver().onReceive(context, fired)

        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        val notification = manager.allNotifications.single()
        val title = notification.extras.getString("android.title").orEmpty()
        val text = notification.extras.getCharSequence("android.text").toString()
        assertTrue(title, Regex("[0-9]{2}:[0-9]{2} · .+").matches(title))
        assertTrue(text, text.startsWith("Weź: "))
        val open = shadowOf(notification.contentIntent).savedIntent
        assertTrue(open.getLongExtra(EXTRA_REMINDER_DOSE_ID, -1) > 0)
        assertEquals(1L, open.getLongExtra(EXTRA_REMINDER_ORGANIZER_ID, -1))
    }

    @Test
    fun aDeniedPermissionExplainsItAndOffersTheSystemSettings() = withApp { _ ->
        enableReminders(grant = false)

        waitFor("reminders-system-settings")
        composeRule.onNodeWithTag("reminders-state").assertTextEquals(
            "Powiadomienia dla tej aplikacji są wyłączone w ustawieniach telefonu. Włącz je tam, aby dostawać przypomnienia.",
        )
        assertEquals(0, alarms.scheduledAlarms.size)
    }

    @Test
    fun alarmsComeBackAfterARebootOrATimeZoneChange() = withApp { _ ->
        enableReminders(grant = true)
        waitForAlarms { it >= 6 }
        val before = alarms.scheduledAlarms.map { shadowOf(it.operation).savedIntent.data }.toSet()
        val manager = context.getSystemService(AlarmManager::class.java)
        alarms.scheduledAlarms.forEach { manager.cancel(requireNotNull(it.operation)) }
        assertEquals(0, alarms.scheduledAlarms.size)

        ReminderRestoreReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(before, alarms.scheduledAlarms.map { shadowOf(it.operation).savedIntent.data }.toSet())

        ReminderRestoreReceiver().onReceive(context, Intent(Intent.ACTION_TIMEZONE_CHANGED))
        assertEquals("Restoring again replaces, never duplicates", before.size, alarms.scheduledAlarms.size)
    }

    @Test
    fun signingOutCancelsTheAccountsReminders() = withApp { _ ->
        enableReminders(grant = true)
        waitForAlarms { it >= 6 }

        composeRule.onNodeWithTag("settings-sign-out").performScrollTo().performClick()

        waitFor("auth-login")
        waitForAlarms { it == 0 }
    }

    @Test
    fun signingOutAlsoRemovesAReminderAlreadyShownInTheTray() = withApp { _ ->
        enableReminders(grant = true)
        waitForAlarms { it >= 6 }
        ReminderAlarmReceiver().onReceive(
            context,
            shadowOf(alarms.scheduledAlarms.minBy { it.triggerAtTime }.operation).savedIntent,
        )
        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        assertEquals(1, manager.allNotifications.size)

        composeRule.onNodeWithTag("settings-sign-out").performScrollTo().performClick()

        waitFor("auth-login")
        waitForAlarms { it == 0 }
        composeRule.waitUntil(5_000) { manager.allNotifications.isEmpty() }
    }

    @Test
    fun aPreparationReminderIsScheduledForTheChosenDayAndTime() = withApp { _ ->
        enableReminders(grant = true)
        waitForAlarms { it >= 6 }
        val day = LocalDate.now().plusDays(2).dayOfWeek.value

        composeRule.onNodeWithTag("reminders-preparation-switch").performScrollTo().performClick()
        composeRule.onNodeWithTag("reminders-preparation-day-$day").performScrollTo().performClick()
        composeRule.onNodeWithTag("reminders-preparation-time").performScrollTo().performTextReplacement("19:30")
        composeRule.onNodeWithTag("reminders-preparation-save").performScrollTo().performClick()

        composeRule.waitUntil(5_000) {
            alarms.scheduledAlarms.any { shadowOf(it.operation).savedIntent.data.toString() == "elcomp-reminder://prep-1" }
        }
    }

    private fun enableReminders(grant: Boolean) {
        composeRule.onNodeWithTag("today-open-settings").performScrollTo().performClick()
        waitFor("reminders-enable")
        composeRule.onNodeWithTag("reminders-enable").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { shadowOf(composeRule.activity).lastRequestedPermission != null }
        val request = shadowOf(composeRule.activity).lastRequestedPermission
        assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), request.requestedPermissions.toList())
        if (grant) shadowOf(composeRule.activity.application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        composeRule.runOnIdle {
            composeRule.activity.onRequestPermissionsResult(
                request.requestCode,
                request.requestedPermissions,
                intArrayOf(if (grant) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED),
            )
        }
    }

    private fun withApp(test: (AppServices) -> Unit) {
        val services = AppServices.create(ApiSettings.Mock())
        try {
            composeRule.activityRule.scenario.onActivity { it.setContent { App(services, false) } }
            waitFor("welcome-start")
            composeRule.onNodeWithTag("welcome-start").performScrollTo().performClick()
            waitFor("today-open-settings")
            runBlocking {
                val demo = requireNotNull(services.demo)
                val today = LocalDate.now().toString()
                val medication = demo.createMedication(CreateMedication("Lek codzienny", JsonPrimitive(1), "TABLET", today))
                demo.replaceSchedule(
                    medication.id,
                    ReplaceSchedule(today, (1..7).toSet(), listOf(ScheduleTime("12:00", TimeOfDay.NOON))),
                )
            }
            // The Today card reloads after that write; wait for it so the layout no longer moves under a click.
            composeRule.waitForIdle()
            waitFor("simplified-dose")
            composeRule.waitForIdle()
            test(services)
        } finally {
            composeRule.activityRule.scenario.onActivity { it.setContent {} }
            services.close()
        }
    }

    private fun waitForAlarms(condition: (Int) -> Boolean) {
        composeRule.waitUntil(5_000) { condition(alarms.scheduledAlarms.size) }
    }

    private fun waitFor(tag: String) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }
}
