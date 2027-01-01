package com.elcomp.medicationorganizer.core.reminders

import androidx.compose.runtime.Composable

/** The platform's notification scheduler, bound to the current app context. */
@Composable
internal expect fun rememberReminderPlatform(): ReminderPlatform

/** Calls [onResume] on entry and whenever the app returns to the foreground. */
@Composable
internal expect fun OnAppResumed(onResume: () -> Unit)

/** The device's local minute as `YYYY-MM-DDTHH:MM`. */
internal expect fun currentLocalMinute(): String
