package com.elcomp.medicationorganizer.core.time

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSSystemTimeZoneDidChangeNotification
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationSignificantTimeChangeNotification

@Composable
internal actual fun ObserveDeviceTimeChanges(onChange: () -> Unit) {
    val notify by rememberUpdatedState(onChange)
    DisposableEffect(Unit) {
        val center = NSNotificationCenter.defaultCenter
        val observers = listOf(
            UIApplicationDidBecomeActiveNotification,
            UIApplicationSignificantTimeChangeNotification,
            NSSystemTimeZoneDidChangeNotification,
        ).map { name ->
            center.addObserverForName(name, null, NSOperationQueue.mainQueue) { notify() }
        }
        notify()
        onDispose { observers.forEach { center.removeObserver(it) } }
    }
}
