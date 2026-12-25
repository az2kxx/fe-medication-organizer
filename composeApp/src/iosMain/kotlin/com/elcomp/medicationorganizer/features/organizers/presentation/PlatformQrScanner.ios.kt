package com.elcomp.medicationorganizer.features.organizers.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.UIKitView
import kotlin.coroutines.resume
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureMetadataOutput
import platform.AVFoundation.AVCaptureMetadataOutputObjectsDelegateProtocol
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataMachineReadableCodeObject
import platform.AVFoundation.AVMetadataObjectTypeQRCode
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIView
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_queue_create

@Composable
internal actual fun PlatformQrScanner(
    onEvent: (QrScanEvent) -> Unit,
    contentDescription: String,
    modifier: Modifier,
) {
    val currentOnEvent by rememberUpdatedState(onEvent)
    val device = remember { AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo) }
    var authorized by remember { mutableStateOf(false) }
    LaunchedEffect(device) {
        if (device == null) {
            currentOnEvent(QrScanEvent.CameraUnavailable)
            return@LaunchedEffect
        }
        authorized = when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
            AVAuthorizationStatusAuthorized -> true
            AVAuthorizationStatusNotDetermined -> suspendCancellableCoroutine { continuation ->
                AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { granted ->
                    dispatch_async(dispatch_get_main_queue()) {
                        if (continuation.isActive) continuation.resume(granted)
                    }
                }
            }
            else -> false
        }
        if (!authorized) currentOnEvent(QrScanEvent.PermissionDenied)
    }

    val previewModifier = modifier.semantics { this.contentDescription = contentDescription }
    if (device != null && authorized) {
        CameraPreview(
            device = device,
            onCode = { currentOnEvent(QrScanEvent.Detected(it)) },
            onFailure = { currentOnEvent(QrScanEvent.CameraUnavailable) },
            modifier = previewModifier,
        )
    } else {
        Box(previewModifier)
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
private fun CameraPreview(
    device: AVCaptureDevice,
    onCode: (String) -> Unit,
    onFailure: () -> Unit,
    modifier: Modifier,
) {
    val currentOnCode by rememberUpdatedState(onCode)
    val currentOnFailure by rememberUpdatedState(onFailure)
    val capture = remember(device) { QrCapture(device) }
    DisposableEffect(capture) {
        capture.start(onCode = { currentOnCode(it) }, onFailure = { currentOnFailure() })
        onDispose(capture::stop)
    }
    UIKitView(factory = { capture.view }, modifier = modifier)
}

@Composable
internal actual fun OnCameraAccessGranted(onGranted: () -> Unit) {
    val notify by rememberUpdatedState(onGranted)
    DisposableEffect(Unit) {
        fun checkAccess() {
            if (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) == AVAuthorizationStatusAuthorized) {
                notify()
            }
        }
        // The app becomes active again when the user returns from the system settings.
        val observer = NSNotificationCenter.defaultCenter.addObserverForName(
            UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue,
        ) { _ -> checkAccess() }
        checkAccess()
        onDispose { NSNotificationCenter.defaultCenter.removeObserver(observer) }
    }
}

/**
 * startRunning and stopRunning block, so they run off the main thread. One serial queue shared by every preview keeps
 * them in call order: leaving the scanner right after opening it cannot stop the session before it starts.
 */
private val cameraQueue = dispatch_queue_create("com.elcomp.medicationorganizer.camera", null)

@OptIn(ExperimentalForeignApi::class)
private class QrCapture(private val device: AVCaptureDevice) {
    private val session = AVCaptureSession()
    private val delegate = MetadataDelegate()
    val view = PreviewView(session)

    /** Reports [onFailure] on the main thread when the camera cannot be attached or does not start. */
    fun start(onCode: (String) -> Unit, onFailure: () -> Unit) {
        if (!configure()) {
            onFailure()
            return
        }
        delegate.onCode = onCode
        dispatch_async(cameraQueue) {
            session.startRunning()
            if (!session.running) {
                dispatch_async(dispatch_get_main_queue()) {
                    // Ignore a failure reported after the preview has already left the screen.
                    if (delegate.onCode != null) onFailure()
                }
            }
        }
    }

    private fun configure(): Boolean {
        val input = AVCaptureDeviceInput.deviceInputWithDevice(device, null) ?: return false
        if (!session.canAddInput(input)) return false
        session.addInput(input)
        val output = AVCaptureMetadataOutput()
        if (!session.canAddOutput(output)) return false
        session.addOutput(output)
        // Supported types are known only after the output joins the session.
        if (AVMetadataObjectTypeQRCode !in output.availableMetadataObjectTypes) return false
        output.setMetadataObjectsDelegate(delegate, dispatch_get_main_queue())
        output.metadataObjectTypes = listOf(AVMetadataObjectTypeQRCode)
        return true
    }

    fun stop() {
        delegate.onCode = null
        dispatch_async(cameraQueue) { session.stopRunning() }
    }
}

private class MetadataDelegate : NSObject(), AVCaptureMetadataOutputObjectsDelegateProtocol {
    var onCode: ((String) -> Unit)? = null

    override fun captureOutput(
        output: AVCaptureOutput,
        didOutputMetadataObjects: List<*>,
        fromConnection: AVCaptureConnection,
    ) {
        val code = didOutputMetadataObjects.firstNotNullOfOrNull {
            (it as? AVMetadataMachineReadableCodeObject)?.stringValue
        } ?: return
        onCode?.invoke(code)
    }
}

@OptIn(ExperimentalForeignApi::class)
private class PreviewView(session: AVCaptureSession) : UIView(frame = CGRectZero.readValue()) {
    private val previewLayer = AVCaptureVideoPreviewLayer(session = session).apply {
        videoGravity = AVLayerVideoGravityResizeAspectFill
    }

    init {
        layer.addSublayer(previewLayer)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        previewLayer.setFrame(bounds)
    }
}
