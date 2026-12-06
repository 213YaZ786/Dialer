package com.yaz.dialer.feature.call

import com.yaz.dialer.ui.component.GlassWave
import com.yaz.dialer.ui.component.drawGlassWave

import androidx.compose.ui.draw.drawWithContent

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import android.telephony.PhoneNumberUtils
import com.yaz.dialer.core.call.InCallStateListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yaz.dialer.core.call.AudioRoute
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.core.call.NumberCheck
import com.yaz.dialer.core.call.nameIsNumber
import androidx.compose.foundation.layout.width
import com.yaz.dialer.core.network.CellProtection
import com.yaz.dialer.core.network.CellWatch
import com.yaz.dialer.core.network.Protocol
import com.yaz.dialer.ui.component.ContactGridBottomRow
import com.yaz.dialer.ui.component.ContactGridTopRow
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.CompositionLocalProvider
import com.yaz.dialer.core.call.Participant
import com.yaz.dialer.core.dial.T9
import com.yaz.dialer.data.contacts.PhoneBook
import com.yaz.dialer.data.contacts.PhoneIndex
import com.yaz.dialer.ui.component.ContactAvatar
import org.koin.compose.koinInject
import androidx.compose.runtime.collectAsState
import com.yaz.dialer.ui.component.BoldButton
import com.yaz.dialer.ui.component.GlassKeypad
import com.yaz.dialer.ui.component.PageGutter
import com.yaz.dialer.ui.component.keypadKeySide
import androidx.compose.foundation.layout.FlowRow
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.WholeText
import com.yaz.dialer.ui.component.ZoneAlertDialog
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.glass.GlassLook
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassZone
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.theme.ColorRoles
import com.yaz.dialer.ui.theme.customColors
import com.yaz.dialer.ui.theme.zone
import kotlinx.coroutines.delay


@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CallScreen(
    state: CallsState,
    keypadOpen: Boolean,
    onKeypad: (Boolean) -> Unit,
    onAddCall: () -> Unit,
    actions: CallStore,
    // The in-call keypad's presenter: the call activity's, which its hardware keys reach too (DtmfKeyListener).
    dialpadPresenter: DialpadPresenter = remember(actions) { DialpadPresenter(actions) }
) {
    val call = state.primary ?: return
    val wantsCompact = keypadOpen && call.phase != CallPhase.ENDED
    // The name grows back only once the keypad has faded out (the panel's fade through below: 90 ms out,
    // then in), never while the keys still show. Compose's AnimatedContent timing,
    // https://developer.android.com/develop/ui/compose/animation/composables-modifiers#animatedcontent
    var compact by remember { mutableStateOf(wantsCompact) }
    LaunchedEffect(wantsCompact) {
        if (!wantsCompact && call.phase != CallPhase.ENDED) kotlinx.coroutines.delay(90)
        compact = wantsCompact
    }
    val haptics = rememberHaptics()

    // The contact's photo when the number is saved with one: on the
    // caller's drop of glass, and blurred behind the whole screen.
    val book: PhoneBook = koinInject()
    LaunchedEffect(Unit) { book.refresh() }
    val contacts by book.entries.collectAsState()
    val entry = remember(contacts, com.yaz.dialer.core.dial.PrivateNames.version.intValue, call.number, call.isConference) {
        if (call.isConference) null else PhoneIndex(contacts).find(T9.clean(call.number))
    }
    val photo = entry?.photo
    // A saved person: their poster behind the call, as set in the Contacts app.
    // Not for a nameless contact whose "name" is only the number: the round default avatar then, as
    // LineageOS Dialer (CallCardPresenter nameIsNumber, LetterTileDrawable: a letter only for a name starting with one;
    // https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-23.0/java/com/android/incallui/CallCardPresenter.java).
    // A saved contact (a name that is not the number) gets the dark screen and its own ground; the full screen
    // poster only when a poster was chosen in Contacts and the contact has a photo (2026-11-03).
    val saved = entry != null && !nameIsNumber(entry.name)
    val poster = entry != null && !call.video && !nameIsNumber(entry.name) && entry.photo != null && posterChosen(entry.look)

    // Writing back instead of answering: the replies replace Answer and Decline.
    var replying by remember(call.id) { mutableStateOf(false) }
    val silenced by actions.silenced.collectAsState()

    // The other side picked up: felt in the hand as well as seen.
    var lastPhase by remember(call.id) { mutableStateOf(call.phase) }
    LaunchedEffect(call.id, call.phase) {
        if (call.phase == CallPhase.ACTIVE && lastPhase == CallPhase.DIALING) haptics.done()
        if (call.phase == CallPhase.ENDED && lastPhase != CallPhase.ENDED) haptics.firm()
        lastPhase = call.phase
    }

    // The wave of glass let go by Answer or Decline, spread over the whole
    // window. Answering lets it settle away into the call; declining keeps
    // it until the screen closes.
    var wave by remember(call.id) { mutableStateOf<GlassWave?>(null) }
    val waveProgress = remember(call.id) { Animatable(0f) }
    val waveAlpha = remember(call.id) { Animatable(1f) }
    // Material's motion (the theme's expressive scheme): the wave spreads on the default spatial spring and fades on
    // the default effects one.
    // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
    val motionScheme = MaterialTheme.motionScheme
    // At least the screen's height, so the buttons sit at the bottom, and
    // scrolling when two calls and the keypad need more: Hang up is never
    // pushed out of reach.
    // Over a saved contact's ground or poster the call screen is dark, its glass and its words light, whatever the theme.
    PosterTheme(saved) {
    // Answer green and hang up red as the custom colours of the theme the waves are let go in (CustomColors.kt), the
    // waves in their buttons' fill: the answer's wave is told by its colour, read inside PosterTheme as IncomingChoice reads it.
    val custom = customColors()
    LaunchedEffect(wave) {
        val w = wave ?: return@LaunchedEffect
        waveProgress.animateTo(1f, motionScheme.defaultSpatialSpec())
        if (w.color == custom.answerFill.accent) waveAlpha.animateTo(0f, motionScheme.defaultEffectsSpec())
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // Seeing the person: their picture, one line at the top, the controls folded at the bottom right.
    if (call.video && (call.phase == CallPhase.ACTIVE || call.phase == CallPhase.DIALING) && state.secondary == null && !keypadOpen) {
        VideoStage(call, actions)
        VideoCallLayer(state, call, actions, onAddCall = onAddCall, onHangUp = { at ->
            wave = GlassWave(custom.hangUpFill.accent, at)
            actions.hangUp(call.id)
        })
        wave?.let { w ->
            Canvas(Modifier.matchParentSize()) { drawGlassWave(w, waveProgress.value, waveAlpha.value) }
        }
        return@BoxWithConstraints
    }
    // A video call: the pictures behind the glass; otherwise the photo, blurred.
    // With the keypad open the screen behind blurs and dims, as under the long press menu: the keys read over it.
    val behind by animateFloatAsState(if (compact) 1f else 0f, motionScheme.defaultEffectsSpec(), label = "behind")
    Box(
        Modifier.fillMaxSize()
            .then(if (behind > 0f) Modifier.blur((28 * behind).dp) else Modifier)
            .drawWithContent { drawContent(); drawRect(Color.Black.copy(alpha = 0.22f * behind)) }
    ) {
        if (call.video && (call.phase == CallPhase.ACTIVE || call.phase == CallPhase.DIALING)) VideoStage(call, actions)
        else if (poster) PosterStage(entry)
        else CallingCard(photo, tone = if (saved) entry.look?.color?.let { Color(it) } ?: MaterialTheme.colorScheme.primary else null)
    }
    // LineageOS Dialer's in-call layout: the contact grid at the top (marginTop 12dp: avatar, status, name, number,
    // location), the panels below it, the end call apart at the bottom; a poster, the compact keypad and a video
    // keep today's order.
    // https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-22.2/java/com/android/incallui/incall/impl/res/layout/frag_incall_voice.xml#incall_contact_grid
    val contactGrid = !compact && !poster && !(call.video && call.phase == CallPhase.ACTIVE)
    // One status line, as LineageOS's contact grid: the call's marks inline before the time (the bottom row,
    // ContactGridBottomRow), the network after it in words (the top row's Wi-Fi icon and words, ContactGridTopRow), in
    // the line's text; the network in its protection's colour only when old or unprotected, before anything is said.
    // A FlowRow centred, so the network's words go under the time when they do not fit (a long language, the
    // 200 % font): https://developer.android.com/develop/ui/compose/layouts/flow
    val statusRow: @Composable () -> Unit = {
        // In the contact grid: Dialer.Incall.TextAppearance, 18sp in textColorSecondary (styles.xml).
        val style = if (contactGrid) MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurface)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            CallStatus(call, style)
            if (call.encrypted && call.phase != CallPhase.ENDED) {
                // Over the messaging app's encrypted line: the phone network has nothing to do with it.
                EncryptedChip()
            } else if (call.phase != CallPhase.ENDED && !compact) {
                callProtocol(call)?.let { protocol ->
                    ContactGridTopRow(protocol, CellProtection.protectionOf(protocol), style)
                }
            }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = maxHeight)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // incall_window_margin_horizontal 24dp around everything but the sheet, which runs edge to edge.
        Column(Modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
        // The status on top, then the name and the number, the round photo below them (the visual validated
        // 2026-11-06, Google Phone 2025's order): the status row leads the grid, the photo comes after the number.
        Spacer(Modifier.height(if (compact) 12.dp else 24.dp))
        statusRow()
        Spacer(Modifier.height(if (compact) 16.dp else if (contactGrid) 12.dp else 28.dp))
        // A video call: the picture speaks for itself, the caller stays small, plain white text
        // with a soft shadow so it reads over any picture (no zone: it does nothing when touched).
        if (call.video && call.phase == CallPhase.ACTIVE) {
            Box(Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) { Caller(call, photo, compact = true, overVideo = true) }
        } else {
            Caller(call, photo, compact = compact, poster = if (poster) entry.look?.style ?: "classic" else null, posterName = entry?.name)
        }
        if (call.participants.isNotEmpty() && !compact && call.phase != CallPhase.ENDED) {
            Spacer(Modifier.height(16.dp))
            Participants(call.participants, onSplit = actions::split, onHangUp = actions::hangUp)
        }
        state.secondary?.let { other ->
            Spacer(Modifier.height(16.dp))
            // Joining or switching only makes sense once both calls are taken.
            val taken = call.phase != CallPhase.RINGING
            OtherCall(
                other,
                onSwap = { actions.swap(call.id) }.takeIf { taken },
                onMerge = { actions.merge(call.id) }.takeIf { taken && call.canMerge }
            )
        }
        }
        if (contactGrid) {
            // The round photo, 168 dp, centred between the number line and the sheet (the visual validated 2026-11-06);
            // it shrinks with the room left and gives way under 64 dp (LineageOS's incall_avatar_size 64 dp floor).
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val face = minOf(CallFaceSize, maxHeight - 16.dp, maxWidth - 48.dp)
                if (face >= 64.dp) CallerFace(call, photo, face)
            }
        } else {
            Spacer(Modifier.weight(1f))
        }

        // The panels in a bottom sheet, edge to edge: Material 3's BottomSheetDefaults.ExpandedShape in our glass
        // (ZoneSurface), the navigation bar inset below; a readable column of 440dp on a tablet, the whole width on a phone.
        // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/SheetDefaults.kt#ExpandedShape
        val sheetPanel = when {
            call.phase == CallPhase.ENDED -> Panel.ENDED
            call.phase == CallPhase.RINGING && replying -> Panel.REPLY
            call.phase == CallPhase.RINGING -> Panel.RINGING
            call.phase == CallPhase.CHOOSE_SIM -> Panel.SIM
            keypadOpen -> Panel.KEYPAD
            else -> Panel.CONTROLS
        }
        // One set of paddings for every panel, the default panel's (the controls, the visual validated 2026-11-06):
        // 14 dp above, 12 dp at the sides (four pills of 72 dp and 14 dp gaps are 330 dp, a 360 dp phone holds them;
        // the largest of the old values, 24 dp, would not), 40 dp under it. Only the panel's own size changes, on
        // SizeTransform's spec: the theme's default spatial spring.
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/src/commonMain/kotlin/androidx/compose/animation/AnimatedContent.kt#SizeTransform
        // not ported: SizeTransform (Compose's own, called with the scheme's spec), expressive (the theme's MotionScheme.expressive(), Theme.kt)
        // The sheet is the pane the controls' menus open above (MenuAbove), never over its buttons.
        val menuPane = remember { MenuPane() }
        ZoneSurface(shape = BottomSheetDefaults.ExpandedShape, modifier = Modifier.fillMaxWidth().menuPane(menuPane)) {
        CompositionLocalProvider(LocalMenuPane provides menuPane) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(14.dp))
        Box(Modifier.padding(horizontal = 12.dp).widthIn(max = 440.dp).fillMaxWidth()) {
            AnimatedContent(
                targetState = sheetPanel,
                // Fade through, never both at once: the old panel fades out on the theme's fast effects spring, gone
                // within the 90 ms the new one waits; the new one then fades in and grows, each over the time the
                // scheme's own spring takes (the default effects one for the fade, the default spatial one for the
                // scale), so the controls never sit as ghosts behind the keys; the size follows unclipped, so no half
                // buttons, on the default spatial spring. Compose's AnimatedContent sample, its lengths from the
                // theme's motion scheme:
                // https://developer.android.com/develop/ui/compose/animation/composables-modifiers#animatedcontent
                // (fadeIn(tween(220, delayMillis = 90)) + scaleIn(0.92) togetherWith fadeOut(tween(90)), SizeTransform(clip = false)).
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
                transitionSpec = {
                    (fadeIn(tween(motionScheme.defaultEffectsSpec<Float>().getDurationMillis(), delayMillis = PanelFadeThroughDelayMillis)) +
                        scaleIn(initialScale = 0.92f, animationSpec = tween(motionScheme.defaultSpatialSpec<Float>().getDurationMillis(), delayMillis = PanelFadeThroughDelayMillis)))
                        .togetherWith(fadeOut(motionScheme.fastEffectsSpec()))
                        .using(androidx.compose.animation.SizeTransform(clip = false) { _, _ -> motionScheme.defaultSpatialSpec() })
                },
                label = "call panel"
            ) { panel ->
                when (panel) {
                    Panel.RINGING -> IncomingChoice(
                        onAnswer = { answerVideoAsAudio -> actions.onAnswerCallback(call.id, answerVideoAsAudio) },
                        onDecline = { actions.decline(call.id) },
                        onWave = { wave = it },
                        onMessage = { replying = true }.takeIf { call.canReplyByText },
                        onSilence = actions::silence,
                        silenced = silenced,
                        onEndAndAnswer = { actions.endAndAnswer(call.id) }.takeIf {
                            state.calls.any { it.id != call.id && it.phase != CallPhase.ENDED && it.phase != CallPhase.RINGING }
                        },
                        isVideoCall = call.video
                    )
                    Panel.REPLY -> Replies(
                        replies = call.replies,
                        onSend = { text ->
                            haptics.done()
                            actions.reply(call.id, text)
                        },
                        onBack = { replying = false }
                    )
                    Panel.SIM -> SimChooser(call, actions)
                    Panel.KEYPAD -> InCallKeypad(
                        presenter = dialpadPresenter,
                        onHide = { onKeypad(false) },
                        onHangUp = { actions.hangUp(call.id) }
                    )
                    Panel.CONTROLS -> CallControls(
                        state, call, actions,
                        onKeypad = { onKeypad(true) },
                        onAddCall = onAddCall,
                        onHangUp = { at ->
                            wave = GlassWave(custom.hangUpFill.accent, at)
                            actions.hangUp(call.id)
                        }
                    )
                    Panel.ENDED -> Ended(call)
                }
            }
        }
        Spacer(Modifier.height(40.dp))
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
        }
        }
    }
    // The call gone onto 2G: its alert over the top of the screen, outside the column, so the face and the name never
    // shrink or move for it; laid in the screen's whole size, its own height wrapped and aligned at the top.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation-layout/src/commonMain/kotlin/androidx/compose/foundation/layout/Size.kt#wrapContentHeight
    // not ported: wrapContentHeight (foundation-layout's own, called as it is)
    if (!call.encrypted && call.phase != CallPhase.ENDED && !compact) {
        Box(
            Modifier.matchParentSize().wrapContentHeight(align = Alignment.Top).windowInsetsPadding(WindowInsets.statusBars),
            contentAlignment = Alignment.TopCenter
        ) {
            NetworkAlertBanner(call, callProtocol(call))
        }
    }
    // Back closes the keypad, as its Hide does.
    androidx.activity.compose.BackHandler(keypadOpen && call.phase != CallPhase.ENDED && call.phase != CallPhase.RINGING) { onKeypad(false) }
    wave?.let { w ->
        Canvas(Modifier.matchParentSize()) { drawGlassWave(w, waveProgress.value, waveAlpha.value) }
    }
    }
    // A call whose wait ";" holds digits back asks for them over every panel, a video call's too, in the screen's own
    // theme (dark over a saved contact's ground).
    state.calls.firstOrNull { it.postDialWait != null }?.let { waiting ->
        PostCharDialog(waiting.id, waiting.postDialWait.orEmpty(), actions)
    }
    }
}

private enum class Panel { RINGING, REPLY, SIM, KEYPAD, CONTROLS, ENDED }

/**
 * The digits after a wait ";" of the number dialled, which Telecom holds until the user answers, asked as LineageOS
 * InCallUI's PostCharDialogFragment asks them (Apache-2.0, The Android Open Source Project and The LineageOS Project),
 * shown by InCallActivity's showDialogForPostCharWait: its message (wait_prompt_str and postDialStr) the suite's title
 * and one line, its positive button Send (postDialContinue(callId, true)), its negative one Don't send, which cancels
 * the dialog as a tap outside or Back does, and onCancel answers postDialContinue(callId, false): nothing is left
 * waiting. The dialog is the suite's ZoneAlertDialog, Material 3's AlertDialog in glass: its onDismissRequest, title,
 * text, confirmButton and dismissButton slots.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-24.0/java/com/android/incallui/PostCharDialogFragment.java#onCreateDialog
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-24.0/java/com/android/incallui/InCallActivity.java#showDialogForPostCharWait
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AlertDialog.kt#AlertDialog
 * not ported: onCreateDialog (an AlertDialog.Builder's: the dialog is the suite's ZoneAlertDialog, composed here)
 * not ported: showDialogForPostCharWait (a FragmentManager's show: CallScreen composes PostCharDialog while a call
 * holds digits)
 * not ported: AlertDialog (Material's own, drawn in glass by ZoneAlertDialog)
 * not ported: onSaveInstanceState (the digits live in CallStore, which outlives the screen)
 */
@Composable
private fun PostCharDialog(callId: Int, postDialStr: String, actions: CallStore) {
    fun onCancel() = actions.postDialContinue(callId, false)
    ZoneAlertDialog(
        onDismissRequest = { onCancel() },
        title = { Text("Send these tones?") },
        text = { Text(postDialStr) },
        confirmButton = {
            BoldButton(filled = true, onClick = { actions.postDialContinue(callId, true) }) { Text("Send") }
        },
        dismissButton = { QuietButton(onClick = { onCancel() }) { Text("Don't send") } }
    )
}

/**
 * Gets the content of the bottom row, as LineageOS's BottomRow: the timer while the call is active, and before it the
 * work icon on a work call, the HD icon on a call in high definition that is not forwarded, the forward icon on a
 * forwarded call. HD as CallCardPresenter reads it for the bottom row: the call active and Telecom's
 * PROPERTY_HIGH_DEF_AUDIO (CallInfo.hd); its isWorkCall and isForwardedNumber are CallInfo.work and CallInfo.forwarded.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/BottomRow.java#getInfo
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/CallCardPresenter.java#updatePrimaryCallState
 * not ported: updatePrimaryCallState (the presenter's: CallStore builds CallInfo; only its isHdAudioCall line comes over)
 * Left out of Info: label (the status words are CallStatus's, the number stands under the name), isHdAttemptingIconVisible
 * (CallCardPresenter blinks it on Motorola's carriers only, MotorolaUtils), isSpamIconVisible (no online caller lookup,
 * by choice), shouldPopulateAccessibilityEvent (Compose's semantics read the line).
 */
private object BottomRow {

    /** Content of the bottom row. */
    class Info(
        val isTimerVisible: Boolean,
        val isWorkIconVisible: Boolean,
        val isHdIconVisible: Boolean,
        val isForwardIconVisible: Boolean
    )

    fun getInfo(call: CallInfo): Info {
        val isTimerVisible = call.phase == CallPhase.ACTIVE
        val isForwardIconVisible = call.forwarded
        val isWorkIconVisible = call.work
        val isHdAudioCall = call.phase == CallPhase.ACTIVE && call.hd
        val isHdIconVisible = isHdAudioCall && !isForwardIconVisible
        return Info(isTimerVisible, isWorkIconVisible, isHdIconVisible, isForwardIconVisible)
    }
}

/**
 * What is happening, or how long it has lasted, as plain text on the page: it does nothing when
 * touched, so it has no zone. LineageOS Dialer's status line is a bare TextView,
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/res/layout/incall_contactgrid_top_row.xml
 * The call's marks before it, as the bottom row lays them (ContactGridBottomRow, from BottomRow.getInfo above); the
 * timer while the call is active, else the words.
 */
@Composable
private fun CallStatus(call: CallInfo, style: TextStyle) {
    val info = BottomRow.getInfo(call)
    val text = when (call.phase) {
        CallPhase.RINGING -> "Incoming call"
        CallPhase.DIALING -> if (call.connecting) "Connecting" else "Calling"
        CallPhase.CHOOSE_SIM -> "Choose a SIM"
        CallPhase.HOLDING -> "On hold"
        CallPhase.ENDED -> "Call ended"
        CallPhase.ACTIVE -> elapsed(call.connectedAt)
    }
    // On hold, the text breathes, so a call left waiting is not forgotten.
    // A loop, kept on its own clock: the scheme's specs are finite springs, a breath never ends.
    val breathing = rememberInfiniteTransition(label = "hold")
    val breath by breathing.animateFloat(1f, 0.55f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "breath")
    val motionScheme = MaterialTheme.motionScheme
    // At least 48 dp tall, centred, so the network's words beside it stay aligned; the words wrap.
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp)
            .graphicsLayer { alpha = if (call.phase == CallPhase.HOLDING) breath else 1f }
            .animateContentSize(motionScheme.defaultSpatialSpec())
    ) {
        ContactGridBottomRow(
            isWorkIconVisible = info.isWorkIconVisible,
            isHdIconVisible = info.isHdIconVisible,
            isForwardIconVisible = info.isForwardIconVisible,
            style = style
        ) {
            if (info.isTimerVisible) {
                RollingText(text, style)
            } else {
                // A status for another: its width follows on the default spatial spring, as the box's animateContentSize
                // (SizeTransform keeps its clip, only its spec read from the scheme).
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/src/commonMain/kotlin/androidx/compose/animation/AnimatedContent.kt#SizeTransform
                // not ported: expressive (the theme's MotionScheme.expressive(), Theme.kt), SizeTransform (Compose's own, called with the scheme's spec)
                AnimatedContent(
                    targetState = text,
                    transitionSpec = {
                        fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.fastEffectsSpec()) using
                            SizeTransform { _, _ -> motionScheme.defaultSpatialSpec() }
                    },
                    label = "status"
                ) {
                    Text(it, style = style, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** Each character on its own wheel: a digit that changes rolls up into the next one. */
@Composable
internal fun RollingText(text: String, style: androidx.compose.ui.text.TextStyle) {
    // Each digit moves on the scheme's default spatial spring and fades on its effects springs; a digit of another width
    // takes its room on the same spring (SizeTransform keeps its clip, only its spec read from the scheme).
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/src/commonMain/kotlin/androidx/compose/animation/AnimatedContent.kt#SizeTransform
    // not ported: expressive (the theme's MotionScheme.expressive(), Theme.kt), SizeTransform (Compose's own, called with the scheme's spec)
    val motionScheme = MaterialTheme.motionScheme
    Row(Modifier.clipToBounds()) {
        text.forEachIndexed { index, char ->
            // Keyed from the right, so the seconds stay the seconds when a minute digit is added.
            androidx.compose.runtime.key(text.length - index) {
                AnimatedContent(
                    targetState = char,
                    transitionSpec = {
                        (slideInVertically(motionScheme.defaultSpatialSpec()) { it } + fadeIn(motionScheme.defaultEffectsSpec())) togetherWith
                            (slideOutVertically(motionScheme.defaultSpatialSpec()) { -it } + fadeOut(motionScheme.fastEffectsSpec())) using
                            SizeTransform { _, _ -> motionScheme.defaultSpatialSpec() }
                    },
                    label = "digit"
                ) { c -> Text(c.toString(), style = style) }
            }
        }
    }
}

/** Minutes and seconds since [since], ticking once a second. */
@Composable
internal fun elapsed(since: Long): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000L - now % 1000L)
        }
    }
    if (since <= 0) return "Connecting"
    val seconds = ((now - since) / 1000).coerceAtLeast(0)
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** The round photo of the call, the visual validated 2026-11-06: 168 dp. */
private val CallFaceSize = 168.dp

/**
 * The pop of the caller's face: when the other side picks up it grows once and settles back, moved out of Caller:
 * https://github.com/213YaZ786/Dialer/blob/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#Caller
 */
@Composable
private fun rememberCallerPop(call: CallInfo): Animatable<Float, androidx.compose.animation.core.AnimationVector1D> {
    val pop = remember(call.id) { Animatable(1f) }
    var wasDialing by remember(call.id) { mutableStateOf(call.phase == CallPhase.DIALING) }
    // A pop: the scheme's fast spatial spring, out and back.
    val motionScheme = MaterialTheme.motionScheme
    LaunchedEffect(call.phase) {
        if (call.phase == CallPhase.ACTIVE && wasDialing) {
            pop.animateTo(1.12f, motionScheme.fastSpatialSpec())
            pop.animateTo(1f, motionScheme.fastSpatialSpec())
        }
        wasDialing = call.phase == CallPhase.DIALING
    }
    return pop
}

/**
 * The person's photo or initial, flat and round, under the number: while the call goes out the arcs of sound leave
 * it, when the other side picks up it pops once, on hold it fades back (Caller's avatar, moved here):
 * https://github.com/213YaZ786/Dialer/blob/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#Caller
 */
@Composable
private fun CallerFace(call: CallInfo, photo: String?, size: Dp) {
    val accent = MaterialTheme.colorScheme.primary
    val pop = rememberCallerPop(call)
    val dim by animateFloatAsState(if (call.phase == CallPhase.HOLDING) 0.45f else 1f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "dim")
    val dialing = call.phase == CallPhase.DIALING
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
                alpha = dim
            }
            // While dialing, the speaker button's arcs of sound on both sides of the face (CallControls' soundWaves).
            .then(if (dialing) Modifier.soundWaves(accent) else Modifier)
    ) {
        if (call.isConference) {
            // Not a tap, so flat like the face below (ContactAvatar's flat circle): no glass, no shadow of our own.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            ) {
                Icon(AppIcons.Group, contentDescription = null, tint = accent, modifier = Modifier.size(size * 0.47f))
            }
        } else {
            ContactAvatar(call.name, photo, size, look = com.yaz.dialer.ui.component.rememberLook(call.number).value, flat = true)
        }
    }
}

/**
 * The person on the line: the status above, their name, their number; a poster, the name alone, larger and a
 * little lower (the visual validated 2026-11-06). Their round photo is CallerFace, under the number.
 */
@Composable
private fun Caller(call: CallInfo, photo: String?, compact: Boolean, poster: String? = null, posterName: String? = null, overVideo: Boolean = false) {
    if (compact) {
        // With the keypad open, the name alone: the keys need the room, and a number without a name says
        // nothing the user needs while typing (the user, 2026-10-30). Over a video, the title, white with a
        // shadow (VideoControls' VideoTextStyle).
        if (!overVideo && call.name == null && !call.isConference) return
        // The name whole, never cut: the kit's WholeText (ui/component/GroupLabelSize.kt), a word wider than the line
        // shrinking last, then a second line, as the number page's header draws the name.
        WholeText(
            call.title,
            style = if (overVideo) videoTextStyle(MaterialTheme.typography.titleMedium) else MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        return
    }
    // The pop and the hold dim reach the poster's name (the round photo has them in CallerFace).
    val pop = rememberCallerPop(call)
    val dim by animateFloatAsState(if (call.phase == CallPhase.HOLDING) 0.45f else 1f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "dim")

    // Over a poster the photo is the screen itself: the name alone, large, white, in its style.
    if (poster != null) {
        // A little lower than the plain name (the visual validated 2026-11-06: name 40 sp, 62 dp lower).
        Spacer(Modifier.height(46.dp))
        val shownName = call.name ?: posterName ?: call.title
        // The name whole on the lines it needs, never cut (WholeText, as the plain name below).
        WholeText(
            posterName(shownName, poster),
            style = posterNameStyle(MaterialTheme.typography.displayMedium.copy(fontSize = 40.sp, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified), poster),
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = dim }
        )
        // The number under the name only when the name is not the number (TopRow.shouldShowNumber, LineageOS Dialer:
        // https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-23.0/java/com/android/incallui/contactgrid/TopRow.java).
        if (!nameIsNumber(shownName)) {
            Spacer(Modifier.height(6.dp))
            Text(call.number, style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.8f))
        }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) {
            com.yaz.dialer.ui.component.PlaceLine(call.number, known = true, modifier = Modifier.padding(top = 6.dp))
        }
        return
    }

    // The contact grid in LineageOS's order (frag_incall_voice.xml, incall_contact_grid), the status row lifted above it
    // by CallScreen: the name, the bottom row (the number), the location holder; the face is CallerFace, under them.
    // The name: Dialer.Incall.TextAppearance.Large (styles.xml, 36sp, textColorPrimary), marginBottom 4dp, whole on the
    // lines it needs and never cut (ui-rules 7): the kit's WholeText (ui/component/GroupLabelSize.kt), a word wider than
    // the line shrinking last, then a second line, as the number page's header draws the name.
    val style = MaterialTheme.typography.displaySmall.copy(
        fontSize = 36.sp,
        lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center
    )
    WholeText(call.title, style = style, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(4.dp))
    // The bottom row: the number, Dialer.Incall.TextAppearance (18sp, textColorSecondary), only when the name is not it.
    if (call.name != null && !call.isConference) {
        Text(call.number, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    // Where the caller is and the time there: abroad, or a landline's city for a stranger.
    if (!call.isConference) com.yaz.dialer.ui.component.PlaceLine(call.number, known = call.name != null, modifier = Modifier.padding(top = 6.dp))
    // What the network says of the number: checked, or likely faked.
    when (call.numberCheck) {
        NumberCheck.VERIFIED -> {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val answer = customColors().answer.accent
                Icon(AppIcons.CheckCircle, contentDescription = null, tint = answer, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Number checked by your carrier", style = MaterialTheme.typography.labelLarge, color = answer)
            }
        }
        NumberCheck.FAILED -> {
            Spacer(Modifier.height(6.dp))
            Text(
                "This number may be faked: don't give any code or bank detail",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center
            )
        }
        NumberCheck.NONE -> Unit
    }
}

/**
 * The contact's photo behind the whole call screen, blurred to light and
 * colour, fading into the page towards the controls so the glass reads.
 */
@Composable
private fun CallingCard(photo: String?, tone: Color? = null) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, photo) {
        value = photo?.let { uri ->
            withContext(Dispatchers.IO) {
                // The thumbnail is enough: it is blurred anyway.
                runCatching {
                    context.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { android.graphics.BitmapFactory.decodeStream(it) }?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    val show = remember { Animatable(0f) }
    // The photo fades in on the scheme's default effects spring.
    val motionScheme = MaterialTheme.motionScheme
    LaunchedEffect(image) { if (image != null) show.animateTo(1f, motionScheme.defaultEffectsSpec()) }
    // A saved contact: its ground, and over it the photo blurred 36 dp at 0.85, under a scrim of black 0.25 to 0.55
    // so the white words read (moved from the drawing below, CallingCard):
    // https://github.com/213YaZ786/Dialer/blob/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallingCard
    if (tone != null) {
        Box(Modifier.fillMaxSize()) {
            ContactGround(tone)
            image?.let { bitmap ->
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = show.value }) {
                    androidx.compose.foundation.Image(
                        bitmap,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().blur(36.dp).graphicsLayer { alpha = 0.85f }
                    )
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.55f)))))
                }
            }
        }
        return
    }
    val bitmap = image ?: return
    val ground = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = show.value }) {
        androidx.compose.foundation.Image(
            bitmap,
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize().blur(36.dp).graphicsLayer { alpha = 0.55f }
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to ground.copy(alpha = 0.25f), 0.45f to ground.copy(alpha = 0.35f), 0.8f to ground.copy(alpha = 0.85f), 1f to ground)
            )
        )
    }
}

/**
 * The people of a conference, one line each: Private takes one out to talk
 * to them alone while the others wait, the red phone lets one go.
 */
@Composable
private fun Participants(people: List<Participant>, onSplit: (Int) -> Unit, onHangUp: (Int) -> Unit) {
    val haptics = rememberHaptics()
    ZoneSurface(shape = ShapeDefaults.ExtraLarge, modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
        Column(Modifier.padding(vertical = 6.dp)) {
            people.forEach { person ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)
                ) {
                    // The name whole on the lines it needs (WholeText, as the caller's name above).
                    WholeText(person.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (person.canSplit) {
                        QuietButton(onClick = {
                            haptics.tick()
                            onSplit(person.id)
                        }, modifier = Modifier.padding(start = 8.dp)) { Text("Private") }
                    }
                    if (person.canHangUp) {
                        ZoneSurface(
                            shape = CircleShape,
                            onClick = {
                                haptics.firm()
                                onHangUp(person.id)
                            },
                            // As large as Material's minimum target, the whole target the circle's own.
                            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/InteractiveComponentSize.kt#LocalMinimumInteractiveComponentSize
                            modifier = Modifier.padding(start = 8.dp).size(LocalMinimumInteractiveComponentSize.current)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(AppIcons.CallEnd, contentDescription = "Hang up on ${person.title}", tint = customColors().hangUp.accent)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The other call, still going on or on hold, with the way to switch to it. */
@Composable
private fun OtherCall(call: CallInfo, onSwap: (() -> Unit)?, onMerge: (() -> Unit)?) {
    ZoneSurface(shape = ShapeDefaults.ExtraLarge, modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (call.phase == CallPhase.HOLDING) "On hold" else "In call",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // The name whole on the lines it needs (WholeText, as the caller's name above).
                WholeText(call.title, style = MaterialTheme.typography.titleMedium)
            }
            if (onMerge != null) QuietButton(onClick = onMerge, modifier = Modifier.padding(start = 8.dp)) { Text("Merge") }
            if (onSwap != null) BoldButton(onClick = onSwap, modifier = Modifier.padding(start = 8.dp)) { Text("Switch") }
        }
    }
}

/** The SIMs Telecom offers for this call, when no default is set. */
@Composable
private fun SimChooser(call: CallInfo, actions: CallStore) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        ZoneSurface(shape = ShapeDefaults.ExtraLarge, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 8.dp)) {
                call.sims.forEach { sim ->
                    Text(
                        sim.label,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { actions.chooseSim(call.id, sim) }
                            .padding(horizontal = 24.dp, vertical = 16.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        BigButton(AppIcons.CallEnd, "Cancel", customColors().hangUpFill) {
            actions.hangUp(call.id)
        }
    }
}

@Composable
private fun Ended(call: CallInfo) {
    Text(
        call.endedReason ?: "",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(bottom = 96.dp)
    )
}

/**
 * The in-call keypad's logic, LineageOS InCallUI's DialpadPresenter: the call its tones go to (CallList's
 * getOutgoingOrActive, kept at each change of the calls while its UI is ready), a key processed as a DTMF key (its digit
 * appended to the keypad's line, its tone played through Telecom) and the tone stopped. TelecomAdapter's playDtmfTone
 * and stopDtmfTone are Telecom's Call's own, the call kept here being Telecom's.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/DialpadPresenter.java#DialpadPresenter
 * not ported: the Log.d lines (the app logs nothing of a call), Presenter and Ui (baseui's: [ui] is its getUi)
 */
class DialpadPresenter(private val callList: CallStore) : InCallStateListener {

    private var call: android.telecom.Call? = null
    var ui: DialpadUi? = null
        private set

    fun onUiReady(ui: DialpadUi) {
        this.ui = ui
        callList.addListener(this)
        call = callList.getOutgoingOrActive()
    }

    fun onUiUnready(ui: DialpadUi) {
        if (this.ui === ui) this.ui = null
        callList.removeListener(this)
    }

    override fun onStateChange(callList: CallStore) {
        call = callList.getOutgoingOrActive()
    }

    /**
     * Processes the specified digit as a DTMF key, by playing the appropriate DTMF tone, and appending the digit to
     * the EditText field that displays the DTMF digits sent so far.
     */
    fun processDtmf(c: Char) {
        // if it is a valid key, then update the display and send the dtmf tone.
        val call = call
        if (PhoneNumberUtils.is12Key(c) && call != null) {
            // Append this key to the "digits" widget.
            val dialpadUi = ui
            dialpadUi?.appendDigitsToField(c)
            // Plays the tone through Telecom.
            call.playDtmfTone(c)
        }
    }

    /** Stops the local tone based on the phone type. */
    fun stopDtmf() {
        call?.stopDtmfTone()
    }

    interface DialpadUi {
        fun appendDigitsToField(digit: Char)
    }
}

/**
 * The keypad during a call: each key its own pane of glass, sending its tone while held. LineageOS InCallUI's
 * DialpadFragment is the presenter's UI: ready while the keypad shows (BaseFragment's onUiReady and onUiUnready), its
 * appendDigitsToField the tones' line, its onPressed a key's press and release sent to the presenter.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/DialpadFragment.java#appendDigitsToField
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/DialpadFragment.java#onPressed
 * not ported: the Log.d lines (the app logs nothing of a call)
 */
@Composable
private fun InCallKeypad(presenter: DialpadPresenter, onHide: () -> Unit, onHangUp: () -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    DisposableEffect(presenter) {
        val dialpadUi = object : DialpadPresenter.DialpadUi {
            override fun appendDigitsToField(digit: Char) {
                typed += digit
            }
        }
        presenter.onUiReady(dialpadUi)
        onDispose { presenter.onUiUnready(dialpadUi) }
    }
    // The model's displayMap's characters: GlassKeypad's keys are known by them, its release by none.
    fun onPressed(view: Char?, pressed: Boolean) {
        if (pressed && view != null && view in "1234567890#*") {
            presenter.processDtmf(view)
        }
        if (!pressed) {
            presenter.stopDtmf()
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // The tones typed, one line: headlineSmall is already 24 sp, LineageOS Dialer's dialpad_digits_text_min_size,
        // so androidx's TextAutoSize.StepBased would have nothing left to shrink; a long code keeps its last digits
        // inside the sheet, its start cut, as the dialpad's number does.
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/text/TextAutoSize.kt#StepBased
        Text(
            typed.ifEmpty { " " },
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
            overflow = TextOverflow.StartEllipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(start = PageGutter, end = PageGutter, bottom = 16.dp)
        )
        GlassKeypad(
            onPress = { key -> onPressed(key, true) },
            onRelease = { onPressed(null, false) }
        )
        Spacer(Modifier.height(28.dp))
        // In the keys' own columns: Hang up under 0, Hide under #.
        val keySide = keypadKeySide()
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.Top) {
            Spacer(Modifier.width(keySide))
            Box(Modifier.width(keySide).wrapContentWidth(unbounded = true)) { BigButton(AppIcons.CallEnd, "Hang up", customColors().hangUpFill, size = keySide, onClick = onHangUp) }
            Box(Modifier.width(keySide).wrapContentWidth(unbounded = true)) { CallControl(AppIcons.Dialpad, "Hide", on = true, onClick = onHide) }
        }
    }
}

/** Hang up and cancel: the same deep glass as the incoming call's buttons, no halo around it; filled, a custom colour's accent under its onAccent. */
@Composable
private fun BigButton(icon: ImageVector, label: String, roles: ColorRoles, size: Dp = 80.dp, onClick: () -> Unit) {
    GlassCallButton(icon = icon, label = label, color = roles.accent, contentColor = roles.onAccent, size = size, onClick = onClick)
}

/**
 * Declining with a message: the usual replies as panes of glass, and one's
 * own words. The caller gets it as a text; Telecom sends it.
 */
@Composable
private fun Replies(replies: List<String>, onSend: (String) -> Unit, onBack: () -> Unit) {
    val haptics = rememberHaptics()
    var own by rememberSaveable { mutableStateOf("") }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        replies.forEachIndexed { index, reply ->
            Appear(order = index) {
                ZoneSurface(
                    shape = ShapeDefaults.ExtraLarge,
                    onClick = { onSend(reply) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(reply, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp))
                }
            }
        }
        Appear(order = replies.size) {
            ZoneSurface(shape = ShapeDefaults.ExtraLarge, modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 20.dp, end = 6.dp)) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = own,
                        onValueChange = { own = it },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.weight(1f).padding(vertical = 14.dp),
                        decorationBox = { field ->
                            if (own.isEmpty()) Text("Write your own…", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            field()
                        }
                    )
                    TextButton(enabled = own.isNotBlank(), onClick = { onSend(own.trim()) }) { Text("Send") }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        QuietButton(onClick = {
            haptics.tick()
            onBack()
        }) { Text("Back") }
    }
}

/** The mark of a call over the messaging app's end-to-end encrypted line: plain text, no zone, as it does nothing. */
@Composable
private fun EncryptedChip() {
    // At least as tall as the time beside it (48 dp); the words wrap between words.
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp)) {
        Icon(AppIcons.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text("End-to-end encrypted", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f, fill = false))
    }
}

/** How long the new panel of the call's sheet waits for the old one to fade out: the fade through's 90 ms. */
internal const val PanelFadeThroughDelayMillis = 90

/**
 * How long a finite spec takes from 0 to 1 at rest, in milliseconds: animation-core's getDurationMillis (internal there)
 * on the spec vectorized for a Float, getDurationNanos over MillisToNanos.
 * https://github.com/androidx/androidx/blob/androidx-main/compose/animation/animation-core/src/commonMain/kotlin/androidx/compose/animation/core/VectorizedAnimationSpec.kt#L132-L136
 */
internal fun FiniteAnimationSpec<Float>.getDurationMillis(): Int =
    (vectorize(Float.VectorConverter).getDurationNanos(
        initialValue = AnimationVector1D(0f),
        targetValue = AnimationVector1D(1f),
        initialVelocity = AnimationVector1D(0f)
    ) / MillisToNanos).toInt()

private const val MillisToNanos: Long = 1_000_000L
