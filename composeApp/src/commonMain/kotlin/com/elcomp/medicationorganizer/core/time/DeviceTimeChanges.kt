package com.elcomp.medicationorganizer.core.time

import androidx.compose.runtime.Composable

/** Refreshes on entry, on return to the foreground and when the device's wall clock changes. */
@Composable
internal expect fun ObserveDeviceTimeChanges(onChange: () -> Unit)
