package com.yaz.dialer.feature.call

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ShapeDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import android.telecom.VideoProfile
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.dial.ContactLook
import com.yaz.dialer.ui.component.ContactAvatar
import com.yaz.dialer.ui.icon.AppIcons
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * A video call's pictures, under the glass of the call screen: the other
 * side on the whole screen, oneself in a small rounded picture the finger
 * moves anywhere. The line that carries the call (the messaging app)
 * draws into these surfaces; this screen only lends them and picks the
 * camera, which Android lets only the phone app holding the camera do.
 */
@Composable
fun VideoStage(call: CallInfo, actions: CallStore, photo: String? = null, look: ContactLook.Look? = null) {
    val context = LocalContext.current
    val camera by actions.camera.collectAsState()
    var allowed by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    LaunchedEffect(call.id) { if (!allowed) ask.launch(Manifest.permission.CAMERA) }
    LaunchedEffect(call.id, allowed) { if (allowed) actions.camera(call.id, camera) }
    // The pictures' real sizes, from the line, to frame them without stretching.
    var remoteSize by remember { mutableStateOf(0 to 0) }
    var localSize by remember { mutableStateOf(0 to 0) }
    DisposableEffect(call.id) {
        val video = actions.videoCall(call.id)
        val sizes = object : android.telecom.InCallService.VideoCall.Callback() {
            override fun onPeerDimensionsChanged(width: Int, height: Int) { remoteSize = width to height }
            override fun onCameraCapabilitiesChanged(capabilities: android.telecom.VideoProfile.CameraCapabilities?) {
                capabilities?.let { localSize = it.width to it.height }
            }
            override fun onSessionModifyRequestReceived(videoProfile: android.telecom.VideoProfile?) = Unit
            override fun onSessionModifyResponseReceived(status: Int, requestedProfile: android.telecom.VideoProfile?, responseProfile: android.telecom.VideoProfile?) = Unit
            override fun onCallSessionEvent(event: Int) = Unit
            override fun onCallDataUsageChanged(dataUsage: Long) = Unit
            override fun onVideoQualityChanged(videoQuality: Int) = Unit
        }
        runCatching { video?.registerCallback(sizes) }
        onDispose {
            runCatching { video?.setCamera(null) }
            runCatching { video?.unregisterCallback(sizes) }
        }
    }

    val haptics = com.yaz.dialer.ui.component.rememberHaptics()
    // The other side large by default; a tap on the small picture swaps the two.
    var swapped by remember(call.id) { mutableStateOf(false) }
    val mine = showOutgoingVideo(allowed, camera.on, call.videoState)
    if (!mine) swapped = false
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val width = 112.dp
        val height = 150.dp
        val margin = with(density) { 16.dp.toPx() }
        val maxX = with(density) { maxWidth.toPx() - width.toPx() } - margin
        val maxY = with(density) { maxHeight.toPx() - height.toPx() } - margin
        var at by remember { mutableStateOf(Offset(maxX, with(density) { 230.dp.toPx() })) }
        // The small picture kept inside the window at each layout, with the drag's own bounds (coerceIn margin..max), so
        // a turn of the phone or a smaller window never leaves it off screen; the bounds never cross on a tiny window.
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/VideoStage.kt#VideoStage
        // not ported: VideoStage (the stage above, kept as it is; only its drag's coerceIn comes here)
        fun inWindow(point: Offset) = Offset(point.x.coerceIn(margin, maxOf(margin, maxX)), point.y.coerceIn(margin, maxOf(margin, maxY)))
        // The small picture: moved by the finger anywhere, a tap makes it the large one.
        val small = Modifier
            .zIndex(1f)
            .offset { inWindow(at).let { shown -> IntOffset(shown.x.roundToInt(), shown.y.roundToInt()) } }
            .size(width, height)
            .testTag(SMALL_PICTURE_TAG)
            // A picture: Material 3's large corner (ShapeDefaults,
            // https://developer.android.com/reference/kotlin/androidx/compose/material3/ShapeDefaults).
            .clip(ShapeDefaults.Large)
            .pointerInput(maxX, maxY) {
                detectDragGestures { change, drag ->
                    change.consume()
                    at = inWindow(inWindow(at) + drag)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures {
                    haptics.tick()
                    swapped = !swapped
                }
            }
        val large = Modifier.fillMaxSize()
        // The pictures as the stage drew them, the other side's now in a box with its off view over it
        // (updateRemoteOffView), one's own off in the small picture's place (updatePreviewOffView), moved by the finger
        // as the small picture is.
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/VideoStage.kt#VideoStage
        // not ported: VideoStage, onPeerDimensionsChanged, onCameraCapabilitiesChanged (the stage above, kept as it is)
        // not ported: onSessionModifyRequestReceived, onSessionModifyResponseReceived (the stage above, kept as it is)
        // not ported: onCallSessionEvent, onCallDataUsageChanged, onVideoQualityChanged (the stage above, kept as it is)
        Box(if (swapped) small else large) {
            Picture(Modifier.fillMaxSize(), remoteSize) { surface -> actions.videoCall(call.id)?.setDisplaySurface(surface) }
            updateRemoteOffView(call, photo, look, compact = swapped)
        }
        if (mine) {
            Picture(if (swapped) large else small, localSize) { surface -> actions.videoCall(call.id)?.setPreviewSurface(surface) }
        } else {
            // One's own picture off: its place kept, the camera off mark in it; a touch asks for the camera when it is
            // refused, as the model's previewOffOverlay checks the permission (checkCameraPermission).
            updatePreviewOffView(
                Modifier
                    .zIndex(1f)
                    .offset { inWindow(at).let { shown -> IntOffset(shown.x.roundToInt(), shown.y.roundToInt()) } }
                    .size(width, height)
                    .testTag(SMALL_PICTURE_TAG)
                    .clip(ShapeDefaults.Large)
                    .pointerInput(maxX, maxY) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            at = inWindow(inWindow(at) + drag)
                        }
                    }
                    .pointerInput(allowed) {
                        detectTapGestures { if (!allowed) ask.launch(Manifest.permission.CAMERA) }
                    }
            )
        }
    }
}

/** The small picture's tag, for the tests that read where it lies. */
internal const val SMALL_PICTURE_TAG = "video_small_picture"

/**
 * Whether the other side's picture is shown, as the model's presenter decides it: not paused, the call active or
 * still being placed (early media), and Telecom's video state receiving.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/VideoCallPresenter.java#L167-L178
 */
internal fun showIncomingVideo(videoState: Int, callState: CallPhase): Boolean {
    val isPaused = VideoProfile.isPaused(videoState)
    val isCallActive = callState == CallPhase.ACTIVE
    // Show incoming Video for dialing calls to support early media
    val isCallOutgoingPending = callState == CallPhase.DIALING
    return !isPaused && (isCallActive || isCallOutgoingPending) && VideoProfile.isReceptionEnabled(videoState)
}

/**
 * Whether one's own picture is shown, as the model's presenter decides it: the camera permission given and Telecom's
 * video state transmitting; here also the camera the user left on (CallStore's camera).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/VideoCallPresenter.java#L187-L196
 * not ported: isVideoUpgrade, sessionModificationState (no upgrade to video is offered here)
 * not ported: VideoUtils, hasCameraPermissionAndShownPrivacyToast (the stage's own permission check, ContextCompat)
 * not ported: LogUtil (nothing logged)
 */
internal fun showOutgoingVideo(hasCameraPermission: Boolean, cameraOn: Boolean, videoState: Int): Boolean {
    if (!hasCameraPermission) return false
    return VideoProfile.isTransmissionEnabled(videoState) && cameraOn
}

/**
 * The other side's picture off, as the model's VideoCallFragment shows it (Apache-2.0, The Android Open Source
 * Project): while they send no video, remoteVideoOff in the middle, the camera off icon over the words "Their video is
 * off" (videocall_remote_video_off, the call's 18 sp text, 8 dp between, 64 dp around); once their video comes back,
 * "Their video is on" (videocall_remote_video_on) for VIDEO_OFF_VIEW_FADE_OUT_DELAY_IN_MILLIS, then gone. A live
 * region, so TalkBack says each change. Behind the words, in place of the model's blurred last frame, the person: their
 * photo, else their face or initial (ContactAvatar, the app's avatar and look). Small (the pictures swapped), the
 * icon alone.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/video/impl/VideoCallFragment.java#updateRemoteOffView
 * not ported: isRemotelyHeld, videocall_remotely_held, videocall_remotely_resumed (Telecom's remote hold is not followed by CallStore)
 * not ported: isInGreenScreenMode (no green screen mode here)
 * not ported: updateBlurredImageView, remoteTextureView, remoteOffBlurredImageView (no last frame blurred: the person's photo instead)
 * not ported: BLUR_REMOTE_RADIUS, BLUR_REMOTE_SCALE_FACTOR (no blur, as above)
 * not ported: LogUtil (nothing logged), TextUtils (the text is a state here), postDelayed (a coroutine's delay)
 */
@Composable
private fun updateRemoteOffView(call: CallInfo, photo: String?, look: ContactLook.Look?, compact: Boolean) {
    val shouldShowRemote = showIncomingVideo(call.videoState, call.phase)
    val remoteEnabled = shouldShowRemote
    var wasRemoteVideoOff by remember(call.id) { mutableStateOf(false) }
    var isResumed by remember(call.id) { mutableStateOf(false) }
    LaunchedEffect(remoteEnabled) {
        if (remoteEnabled) {
            // The text needs to be updated and hidden after enough delay in order to be announced by talkback.
            if (wasRemoteVideoOff) {
                isResumed = true
                delay(VIDEO_OFF_VIEW_FADE_OUT_DELAY_IN_MILLIS)
                isResumed = false
            }
            wasRemoteVideoOff = false
        } else {
            wasRemoteVideoOff = true
            isResumed = false
        }
    }
    if (remoteEnabled && !isResumed) return
    val remoteVideoOff = if (remoteEnabled) "Their video is on" else "Their video is off"
    val textAppearance = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurface)
    Box(
        Modifier.fillMaxSize().then(if (!remoteEnabled) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (compact) {
            if (!remoteEnabled) Icon(AppIcons.VideocamOff, contentDescription = remoteVideoOff, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Box
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(64.dp).semantics { liveRegion = LiveRegionMode.Polite }
        ) {
            if (!remoteEnabled) {
                ContactAvatar(call.name, photo, 168.dp, look = look)
                Spacer(Modifier.height(24.dp))
                Icon(AppIcons.VideocamOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
            }
            Text(remoteVideoOff, style = textAppearance, textAlign = TextAlign.Center)
        }
    }
}

/**
 * One's own picture off, as the model's VideoCallFragment shows it: previewOffOverlay over the preview's place, the
 * camera off icon centred in it, unread by TalkBack (the controls say the camera is off). The place is the stage's
 * small picture's.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/video/impl/VideoCallFragment.java#updatePreviewOffView
 * not ported: isInGreenScreenMode (no green screen mode here)
 * not ported: updateBlurredImageView, previewTextureView, previewOffBlurredImageView (no last frame: the preview's surface is released)
 * not ported: BLUR_PREVIEW_RADIUS, BLUR_PREVIEW_SCALE_FACTOR (no blur, as above)
 * not ported: LogUtil (nothing logged), videocall_video_preview_mute_overlay (the mute state is the controls')
 */
@Composable
private fun updatePreviewOffView(modifier: Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        Icon(AppIcons.VideocamOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** How long "Their video is on" stays, VideoCallFragment's VIDEO_OFF_VIEW_FADE_OUT_DELAY_IN_MILLIS. */
private const val VIDEO_OFF_VIEW_FADE_OUT_DELAY_IN_MILLIS = 2000L

/**
 * A surface to draw a picture in, handed over while it exists; the
 * picture of [content] size fills it, cut at the edges, never stretched.
 */
@Composable
private fun Picture(modifier: Modifier, content: Pair<Int, Int>, onSurface: (Surface?) -> Unit) {
    AndroidView(
        factory = { context ->
            TextureView(context).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    var surface: Surface? = null
                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                        surface = Surface(texture).also { runCatching { onSurface(it) } }
                    }
                    // Swapped large for small or back: framed again for the new size.
                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
                        @Suppress("UNCHECKED_CAST")
                        (tag as? Pair<Int, Int>)?.let { crop(this@apply, it) }
                    }
                    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                        runCatching { onSurface(null) }
                        surface?.release()
                        surface = null
                        return true
                    }
                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                }
            }
        },
        update = { view ->
            view.tag = content
            view.post { crop(view, content) }
        },
        modifier = modifier
    )
}

/** Fills the view with the picture, cutting what is beyond its edges, never stretching it. */
private fun crop(view: TextureView, content: Pair<Int, Int>) {
    val (cw, ch) = content
    val vw = view.width.toFloat()
    val vh = view.height.toFloat()
    if (cw <= 0 || ch <= 0 || vw <= 0f || vh <= 0f) return
    val contentAspect = cw.toFloat() / ch
    val viewAspect = vw / vh
    val matrix = android.graphics.Matrix()
    if (contentAspect > viewAspect) matrix.setScale(contentAspect / viewAspect, 1f, vw / 2, vh / 2)
    else matrix.setScale(1f, viewAspect / contentAspect, vw / 2, vh / 2)
    view.setTransform(matrix)
}
