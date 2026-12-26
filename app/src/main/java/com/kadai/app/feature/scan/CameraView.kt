package com.kadai.app.feature.scan

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Size
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState as CameraStateX
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Why there is no picture. ASK: not allowed yet. BLOCKED: only the phone's settings can allow it now. */
enum class Trouble { ASK, BLOCKED, BROKEN }

/** What the controls over the picture need to know. [light] is null when the phone has no torch. */
data class Lens(val trouble: Trouble? = null, val light: Boolean? = null, val near: Boolean? = null)

/** The phone's camera: permission, torch and zoom. Torch and zoom always show what the camera reports. */
class CameraState internal constructor() {
    var lens by mutableStateOf(Lens(Trouble.ASK))
        internal set
    var allowed by mutableStateOf(false)
        internal set
    internal var camera: Camera? = null
    internal var ask: () -> Unit = {}
    internal var openSettings: () -> Unit = {}

    fun toggleLight() { camera?.cameraControl?.enableTorch(lens.light != true) }
    fun toggleNear() = zoomTo(if (lens.near == true) 1f else 2f)
    fun fix() = if (lens.trouble == Trouble.BLOCKED) openSettings() else ask()

    internal fun zoomBy(change: Float) = zoomTo((camera?.cameraInfo?.zoomState?.value?.zoomRatio ?: 1f) * change)
    private fun zoomTo(ratio: Float) {
        val zoom = camera?.cameraInfo?.zoomState?.value ?: return
        camera?.cameraControl?.setZoomRatio(ratio.coerceIn(zoom.minZoomRatio, zoom.maxZoomRatio))
    }
}

/** Asks for the camera as soon as the screen opens, and notices when it is allowed later in the phone's settings. */
@Composable
fun rememberCamera(): CameraState {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val state = remember { CameraState().apply { if (context.mayUseCamera()) { allowed = true; lens = Lens() } } }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        state.allowed = yes
        val mayAskAgain = activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == true
        state.lens = Lens(if (yes) null else if (mayAskAgain) Trouble.ASK else Trouble.BLOCKED)
    }
    state.ask = { launcher.launch(Manifest.permission.CAMERA) }
    state.openSettings = {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
    }
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!state.allowed && !asked) { asked = true; state.ask() } }
    LifecycleResumeEffect(Unit) {
        if (!state.allowed && context.mayUseCamera()) { state.allowed = true; state.lens = Lens() }
        onPauseOrDispose { }
    }
    return state
}

private fun Context.mayUseCamera() = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

/**
 * The live picture. Tap to focus, pinch to zoom. While [reading], [onFrame] gets the newest frame on a
 * background thread and must call its second argument when finished with it; frames in between are skipped.
 */
@OptIn(ExperimentalGetImage::class)
@Composable
fun CameraView(state: CameraState, reading: Boolean, onFrame: (InputImage, () -> Unit) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(context) }
    val isReading by rememberUpdatedState(reading)
    val latest by rememberUpdatedState(onFrame)

    DisposableEffect(owner) {
        val worker = Executors.newSingleThreadExecutor()
        val ratio = AspectRatioStrategy(AspectRatio.RATIO_16_9, AspectRatioStrategy.FALLBACK_RULE_AUTO)
        val preview = Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(ratio).build()).build()
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(
                ResolutionSelector.Builder().setAspectRatioStrategy(ratio)
                    .setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build(),
            ).build()
        analysis.setAnalyzer(worker) { frame ->
            val image = frame.image
            if (!isReading || image == null) frame.close()
            else try {
                latest(InputImage.fromMediaImage(image, frame.imageInfo.rotationDegrees)) { frame.close() }
            } catch (_: Exception) {
                // The reader was closed while the screen was going away.
                frame.close()
            }
        }

        var gone = false
        var provider: ProcessCameraProvider? = null
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (gone) return@addListener
            try {
                val cameras = future.get().also { provider = it }
                val side = if (cameras.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                preview.surfaceProvider = view.surfaceProvider
                val camera = cameras.bindToLifecycle(owner, side, preview, analysis)
                state.camera = camera
                val info = camera.cameraInfo
                info.cameraState.observe(owner) { state.lens = state.lens.copy(trouble = if (it.error != null && it.type != CameraStateX.Type.OPENING) Trouble.BROKEN else null) }
                if (info.hasFlashUnit()) info.torchState.observe(owner) { state.lens = state.lens.copy(light = it == TorchState.ON) }
                info.zoomState.observe(owner) { state.lens = state.lens.copy(near = if (it.maxZoomRatio < 1.5f) null else it.zoomRatio > 1.4f) }
            } catch (_: ExecutionException) {
                state.lens = Lens(Trouble.BROKEN)
            } catch (_: IllegalArgumentException) {
                state.lens = Lens(Trouble.BROKEN)
            } catch (_: IllegalStateException) {
                state.lens = Lens(Trouble.BROKEN)
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            gone = true
            state.camera?.cameraInfo?.run { cameraState.removeObservers(owner); torchState.removeObservers(owner); zoomState.removeObservers(owner) }
            state.camera = null
            analysis.clearAnalyzer()
            provider?.unbind(preview, analysis)
            worker.shutdown()
        }
    }

    var touched by remember { mutableStateOf(Offset.Zero) }
    val ring = remember { Animatable(0f) }
    var touches by remember { mutableStateOf(0) }
    LaunchedEffect(touches) { if (touches > 0) { ring.snapTo(1f); ring.animateTo(0f, tween(440)) } }
    Box(
        modifier
            .pointerInput(state) {
                detectTapGestures {
                    touched = it; touches++
                    val point = view.meteringPointFactory.createPoint(it.x, it.y)
                    state.camera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(point).setAutoCancelDuration(4, TimeUnit.SECONDS).build())
                }
            }
            .pointerInput(state) { detectTransformGestures { _, _, zoom, _ -> if (zoom != 1f) state.zoomBy(zoom) } },
    ) {
        AndroidView({ view }, Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) {
            if (ring.value > 0f) drawCircle(Color.White.copy(alpha = ring.value), (24 + 12 * ring.value).dp.toPx(), touched, style = Stroke(2.dp.toPx()))
        }
    }
}

/** A short buzz that needs no permission. */
fun View.buzz() { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
