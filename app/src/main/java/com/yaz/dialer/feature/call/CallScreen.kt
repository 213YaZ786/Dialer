/*
 * Parts of this file (TopRow, BottomRow, PrimaryInfo, updateTopRow, updateBottomRow, updatePrimaryNameAndPhoto,
 * OnHoldFragment, InCallKeypad, DialpadPresenter) are ported from LineageOS Dialer:
 * Copyright (C) 2013-2017 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License
 */

package com.yaz.dialer.feature.call

import android.text.TextUtils
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDirection
import com.yaz.dialer.ui.component.placeWords
import com.yaz.dialer.ui.component.softTopEdge
import androidx.compose.foundation.layout.asPaddingValues
import com.yaz.dialer.ui.component.rememberPlace
import com.yaz.dialer.ui.component.GlassWave
import com.yaz.dialer.ui.component.drawGlassWave

import androidx.compose.ui.draw.drawWithContent

import androidx.compose.animation.AnimatedContent
import com.yaz.dialer.core.network.NetworkAlert
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.ColorScheme
import com.yaz.dialer.ui.component.groundSide
import com.yaz.dialer.ui.glass.GlassLook
import com.yaz.dialer.ui.glass.Halo
import com.yaz.dialer.ui.theme.getColorRoles
import com.yaz.dialer.ui.theme.isLightTheme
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.yaz.dialer.R
import com.yaz.dialer.ui.component.GlassCheck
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import android.app.KeyguardManager
import android.app.KeyguardManager.KeyguardDismissCallback
import android.view.WindowManager.LayoutParams
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import com.yaz.dialer.core.call.KeysActions
import com.yaz.dialer.ui.component.PersonBadge
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.core.call.NumberCheck
import com.yaz.dialer.core.call.nameIsNumber
import androidx.compose.foundation.layout.width
import com.yaz.dialer.core.network.CellProtection
import com.yaz.dialer.ui.component.ContactGridBottomRow
import com.yaz.dialer.ui.component.ContactGridTopRow
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.foundation.layout.FlowRow
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.WholeText
import com.yaz.dialer.ui.component.ZoneAlertDialog
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.FloatingPane
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.LocalGlassBackdrop
import com.yaz.dialer.ui.glass.glassSource
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.glassLookOf
import com.yaz.dialer.ui.glass.rememberGlassBackdrop
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.component.OneHandedMode
import com.yaz.dialer.ui.theme.ColorRoles
import com.yaz.dialer.ui.component.LocalLeftHanded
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
    dialpadPresenter: DialpadPresenter = remember(actions) { DialpadPresenter(actions) },
    // Whether our SMS is there to show the encrypted chat's keys (KeysActions); a screenshot test sets it, the JVM
    // having no SMS.
    canShowKeys: Boolean = androidx.compose.ui.platform.LocalContext.current.let { remember(it) { KeysActions.canShowKeys(it) } },
    // Whether the replies of a ringing call show, told to the activity's onBackPressed (the model's sheet shown).
    onReplying: (Boolean) -> Unit = {}
) {
    val keysContext = androidx.compose.ui.platform.LocalContext.current
    val call = state.primary ?: return
    // The keypad shown or hidden at once, as showDialpadFragment(show, animate) changes it in the tap: the caller's large
    // block and its compact line trade places in the same frame as the keypad's panel, each through the panel's own
    // fade through (the old one fading out, the new one fading in after it), so neither is cut on the way in nor
    // kept on the way out (point 151).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#showDialpadFragment
    val compact = keypadOpen && call.phase != CallPhase.ENDED
    val haptics = rememberHaptics()
    // The call's network watched by the screen, once per call, whatever shows: the 2G notice is felt once per change,
    // never again when the keypad closes or the video gives way to the voice layout (point 152). As the banner felt it.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallNetwork.kt#NetworkAlertBanner
    // not ported: NetworkAlertBanner's AnimatedVisibility and Alert (in app/src/main/java/com/yaz/dialer/feature/call/CallNetwork.kt#NetworkAlertBanner)
    val protocol = callProtocol(call)
    rememberNetworkChange(call, protocol) {
        if (it == NetworkAlert.Change.DOWN) haptics.reject() else haptics.done()
    }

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

    // LineageOS InCallActivity#showDialpadFragment shows and hides one DialpadFragment, which keeps its field's text
    // between a hide and the next show; the activity saves it (DIALPAD_TEXT from getDtmfText in onSaveInstanceState) and
    // gives it back (setDtmfText with dtmfTextToPrepopulate). Here the text is held by the screen, above the keypad's
    // page, saved with it and keyed by the primary call's id: a new primary call, or the call ended and another one
    // shown, starts empty, as the model's in-call screen made anew for it.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#showDialpadFragment
    // not ported: getDialpadFragmentManager, beginTransaction, commitAllowingStateLoss, executePendingTransactions,
    // setUserVisibleHint (platform: Compose has no fragment transactions)
    // not ported: animateShowDialpad, dialpadSlideInAnimation, dialpadSlideOutAnimation (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallScreen)
    // not ported: setShouldShowEndCallSpace (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#InCallKeypad)
    // not ported: onInCallScreenDialpadVisibilityChange (in app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#CallControls)
    // not ported: ProximitySensor.onDialpadVisible (in app/src/main/java/com/yaz/dialer/feature/call/CallActivity.kt#CallActivity)
    val dtmfText = rememberSaveable(call.id) { mutableStateOf("") }

    // Writing back instead of answering: the replies replace Answer and Decline.
    var replying by remember(call.id) { mutableStateOf(false) }
    val smsBottomSheetShown = replying && call.phase == CallPhase.RINGING
    LaunchedEffect(smsBottomSheetShown) { onReplying(smsBottomSheetShown) }
    // Back closes the replies as it dismisses the model's SmsBottomSheetFragment, a dialog over the answer screen
    // (InCallActivity#onBackPressed passes it here while the call rings).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answer/impl/SmsBottomSheetFragment.java#onCreateDialog
    androidx.activity.compose.BackHandler(smsBottomSheetShown) { replying = false }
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
    // Over a poster chosen in Contacts the call screen is dark, its glass and its words light; a saved contact without
    // one keeps the app's theme (point 184).
    PosterTheme(poster) {
    // Answer green and decline red as the custom colours of the theme the waves are let go in (CustomColors.kt), the
    // waves in their buttons' fill: the answer's wave is told by its colour, read inside PosterTheme as IncomingChoice reads it.
    // Hang up lets no wave go: the model's end is still (requests.md point 171).
    val custom = customColors()
    // Each new wave starts from rest, as the island starts its own: progress snapped to 0, alpha to 1, then played.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallIsland.kt#CallIsland
    // not ported: WaveKind, IslandWave, RIPPLE (in app/src/main/java/com/yaz/dialer/feature/call/CallIsland.kt#CallIsland)
    LaunchedEffect(wave) {
        val w = wave ?: return@LaunchedEffect
        waveProgress.snapTo(0f)
        waveAlpha.snapTo(1f)
        waveProgress.animateTo(1f, motionScheme.defaultSpatialSpec())
        if (w.color == custom.answerFill.accent) waveAlpha.animateTo(0f, motionScheme.defaultEffectsSpec())
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // The video call's layer and the voice layout trade places through the screen's own fade through, the one its
    // panels use (the old one fading out on the fast effects spec, the new one fading in after it on the default
    // effects spec), never both drawn at once: at a video call's end the picture fades out before the voice layout and
    // "Call ended" fade in (point 150). Only the end swaps the content (contentKey: a video call ended); the keypad or a
    // second call over a live video call change it in place in one frame as before, so two VideoStages never hold the
    // call's surfaces at once (the one leaving would hand them back null).
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallScreen
    // not ported: scaleIn, SizeTransform (platform: the whole window never resizes)
    // The window's height read here: BoxWithConstraints' scope is not the fade's.
    val maxHeight = this.maxHeight
    val videoCallShown = call.video && (call.phase == CallPhase.ACTIVE || call.phase == CallPhase.DIALING) && state.secondary == null && !keypadOpen
    AnimatedContent(
        targetState = videoCallShown to (call.video && call.phase == CallPhase.ENDED),
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            fadeIn(tween(motionScheme.defaultEffectsSpec<Float>().getDurationMillis(), delayMillis = PanelFadeThroughDelayMillis))
                .togetherWith(fadeOut(motionScheme.fastEffectsSpec()))
        },
        contentKey = { it.second },
        label = "video call"
    ) { (videoShown, _) ->
    Box(Modifier.fillMaxSize()) {
    // Seeing the person: their picture, one line at the top, the controls folded at the bottom right.
    if (videoShown) {
        VideoStage(call, actions, photo = photo, look = entry?.look)
        // Its buttons rise once per call too (Appear, kept in the call's store).
        CompositionLocalProvider(LocalAppearPanel provides Triple(actions, call.id, "VIDEO")) {
            VideoCallLayer(state, call, actions, onAddCall = onAddCall, onHangUp = { actions.hangUp(call.id) })
        }
        wave?.let { w ->
            Canvas(Modifier.matchParentSize()) { drawGlassWave(w, waveProgress.value, waveAlpha.value) }
        }
    } else {
    // A video call: the pictures behind the glass; otherwise the photo, blurred.
    // With the keypad open the screen behind blurs and dims, as under the long press menu: the keys read over it.
    val behind by animateFloatAsState(if (compact) 1f else 0f, motionScheme.defaultEffectsSpec(), label = "behind")
    // The dimming in the theme's scrim role, no fixed black.
    val scrim = MaterialTheme.colorScheme.scrim
    // The call's ground recorded for the sheet's glass, as FloatingFrame records its content: one backdrop, glassSource
    // on what lies behind the sheet only (this ground: the page's wash, in a saved contact's colour, a poster, a
    // video), never on the sheet or its buttons; the sheet reads it through LocalGlassBackdrop, given only while glass
    // is on (glassBackdrop). Inside PosterTheme, so a poster is recorded under the look it provides. The blur and the
    // dimming of an open keypad stay outside glassSource, as FloatingFrame
    // keeps its fade outside: the backdrop records the ground whole.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/FloatingPane.kt#FloatingFrame
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/glass/GlassBackdrop.kt#glassSource
    // not ported: glassSource (the kit's own modifier, called as it is), FloatingPane (the kit's own pane, called as it is)
    // not ported: onPostScroll, calculateLeftPadding, calculateTopPadding, calculateRightPadding, calculateBottomPadding (FloatingFrame's scroll sum and Scaffold padding: the call column has no header over it)
    // not ported: topBar, body, floating, SubcomposeLayout (FloatingFrame's three slots: the ground and the column are the call screen's own Box children)
    // A saved contact without a poster: the window's ground, its wash in the colours of the contact's picture (point
    // 193), else in the colour chosen in Contacts (point 184). While the picture is being read the ground stays plain,
    // then the tints come in on the theme's effects spring. With glass off the tints alone are drawn, by the kit's own
    // glassGround, and everything glass stays off.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallScreen
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation-core/src/commonMain/kotlin/androidx/compose/animation/core/AnimateAsState.kt#animateFloatAsState
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/glass/Glass.kt#Halo
    // https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/color/MaterialColors.java#getColorRoles
    // not ported: getColorRoles (in app/src/main/java/com/yaz/dialer/ui/theme/CustomColors.kt#getColorRoles)
    // not ported: animateFloatAsState (platform: Compose's own, called)
    // not ported: CallScreen (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallScreen)
    val window = LocalGlass.current
    val picture = rememberPhotoTints(photo.takeIf { saved && !poster })
    val tone = entry?.look?.color?.takeIf { saved && !poster && picture != null }
    val arrivalSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val arrival by androidx.compose.runtime.key(photo) {
        animateFloatAsState(if (picture.isNullOrEmpty()) 0f else 1f, arrivalSpec, label = "tints")
    }
    val scheme = MaterialTheme.colorScheme
    val look = remember(window, tone, scheme, picture, arrival) {
        contactWash(window, tone, scheme, picture.orEmpty(), arrival.coerceIn(0f, 1f))
    }
    val backdrop = rememberGlassBackdrop()
    val glassBackdrop = backdrop.takeIf { window != null }
    Box(
        Modifier.fillMaxSize()
            .then(if (behind > 0f) Modifier.blur((28 * behind).dp) else Modifier)
            .drawWithContent { drawContent(); drawRect(scrim.copy(alpha = 0.22f * behind)) }
            .then(
                when {
                    look == null -> Modifier
                    window == null -> Modifier.glassGround(look, look.ground)
                    else -> Modifier.glassSource(backdrop, look)
                }
            )
    ) {
        if (call.video && (call.phase == CallPhase.ACTIVE || call.phase == CallPhase.DIALING)) VideoStage(call, actions, photo = photo, look = entry?.look)
        else if (poster) PosterStage(entry)
    }
    // What the rows know of the person (PrimaryInfo): the name or the number, whether the name is only the number, the
    // place the number belongs to as the location (a landline's city for a stranger, the country of a number from
    // abroad), spam when the network's STIR/SHAKEN check failed, a saved contact.
    val location = if (call.isConference) null else placeWords(rememberPlace(call.number), known = call.name != null)?.name
    val primaryInfo = PrimaryInfo(
        number = call.number.takeUnless { call.isConference },
        name = call.title,
        nameIsNumber = call.name == null && !call.isConference,
        label = null,
        location = location,
        isSpam = call.numberCheck == NumberCheck.FAILED,
        isLocalContact = saved
    )
    // Dialer.Incall.TextAppearance, 18sp in textColorSecondary (styles.xml): the top and bottom rows.
    val rowStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    // LineageOS's frag_incall_voice.xml: the on hold banner at the top; the contact grid (marginTop 12dp) inside the
    // window's horizontal margins: the top row, the name, the bottom row, then the photo in the room left; the panel
    // (the button grid, the keypad in its place, the incoming choice); End call alone at the bottom, centred,
    // marginTop and marginBottom 36dp above the navigation bar, always at the same place under the grid and the
    // keypad. No sheet behind the panels: the buttons stand on the page.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/res/layout/frag_incall_voice.xml
    // The column and its panels as the screen laid them, the sheet left out:
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#L242-L409
    // not ported: CallStatus, RollingText, elapsed, Panel (the range's calls: CallStatus gave way to updateTopRow and updateBottomRow; the others stay below)
    // not ported: incall_paginator, incall_pager, LockableViewPager, InCallPaginator (one page of buttons: the rest in More)
    // not ported: device_number_row (the phone's own number: Telecom does not give it to an app)
    // not ported: incall_location_holder (the location is the bottom row's label, BottomRow.getLabelForPhoneNumber)
    // Rows that scroll up under the status bar fade down to its bottom edge, never a hard clip (point 170).
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/FloatingPane.kt#softTopEdge
    val columnScroll = rememberScrollState()
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = maxHeight)
            .softTopEdge({ statusBarHeight }, { if (columnScroll.canScrollBackward) 1f else 0f })
            .verticalScroll(columnScroll),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
        // The call's network is on the number line, else on the status line (networkOnNumberLine).
        // The call on 2G: its notice first in the column, under the status bar, so what follows moves down and nothing
        // is covered; none on an encrypted call (callProtocol null). Kept in the column all call: hidden while the keypad
        // is open (its room is the keys'), its own exit when the call ends (callProtocol null then), the watcher above
        // (point 152).
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallNetwork.kt#NetworkAlertBanner
        NetworkAlertBanner(call, protocol, visible = !compact)
        // incall_on_hold_banner: the call behind, at the top. While the primary call rings this is the model's answer
        // screen, whose setSecondary is empty: no banner over a call that is still live. On the in-call screen,
        // InCallFragment#setSecondary puts OnHoldFragment in the banner only when secondaryInfo.shouldShow(), which
        // CallCardPresenter gives a secondary call that is held, and takes the old banner away otherwise.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answer/impl/AnswerFragment.java#setSecondary
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/InCallFragment.java#setSecondary
        // not ported: updateButtonStates (in app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#CallControls)
        // not ported: isAdded, savedSecondaryInfo, getChildFragmentManager, commitNowAllowingStateLoss (platform: Compose has no fragment transactions)
        // not ported: setCustomAnimations, abc_slide_in_top, abc_slide_out_top (platform: Compose has no fragment transactions)
        // not ported: LogUtil (platform: the app logs nothing of a call)
        val secondaryInfo = state.secondary.takeIf { call.phase != CallPhase.RINGING }
        if (secondaryInfo != null && secondaryInfo.phase == CallPhase.HOLDING) {
            OnHoldFragment(secondaryInfo, rowStyle.copy(color = MaterialTheme.colorScheme.onSurface))
        }
        // The caller's large block and its compact line in one room, the room the grid had, trading places through the
        // panel's fade through in the same frame as the keypad's panel (showDialpadFragment's show): the old one fades
        // out on the fast effects spec, the new one fades in after it, both ways (point 151).
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#showDialpadFragment
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallScreen
        // not ported: getDialpadFragmentManager, beginTransaction, commitAllowingStateLoss, executePendingTransactions, setUserVisibleHint (platform: Compose has no fragment transactions)
        // not ported: hideDialpadFragment, isDialpadVisible, getDialpadFragment (platform: Compose has no fragment transactions)
        // not ported: animateShowDialpad, setShouldShowEndCallSpace (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#InCallKeypad)
        // not ported: onInCallScreenDialpadVisibilityChange (in app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#CallControls)
        // not ported: onDialpadVisible (in app/src/main/java/com/yaz/dialer/feature/call/CallActivity.kt#CallActivity)
        // not ported: scaleIn, SizeTransform (platform: both fill one room)
        AnimatedContent(
            targetState = compact || (call.video && call.phase == CallPhase.ACTIVE),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                fadeIn(tween(motionScheme.defaultEffectsSpec<Float>().getDurationMillis(), delayMillis = PanelFadeThroughDelayMillis))
                    .togetherWith(fadeOut(motionScheme.fastEffectsSpec()))
            },
            label = "caller"
        ) { show ->
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (show) {
            Column(Modifier.padding(horizontal = IncallWindowMarginHorizontal), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(12.dp))
            // A video call: the picture speaks for itself, the caller stays small (no zone: it does nothing when touched).
            if (call.video && call.phase == CallPhase.ACTIVE) {
                Box(Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) { Caller(call, primaryInfo, rowStyle, compact = true, overVideo = true) }
            } else {
                // With the keypad open, the name and the timer, small: the keys need the room. Over the dimmed ground
                // the timer and the network's words take onSurface, onSurfaceVariant reads too pale there.
                Caller(call, primaryInfo, rowStyle, compact = true)
                updateBottomRow(call, primaryInfo, MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurface))
            }
            }
            Spacer(Modifier.weight(1f))
        } else {
            ContactGrid(
                call, primaryInfo, rowStyle, photo,
                poster = if (poster) entry.look?.style ?: "classic" else null,
                posterName = entry?.name,
                actions = actions,
                // The chat's keys, shown by our SMS, as the number page's Encrypted capsule opens them; started as Add
                // call starts the dialpad, over the lock screen too (no keyguard dismissal: none of the screen's
                // handoffs asks one).
                onShowKeys = if (canShowKeys) { { KeysActions.showKeys(keysContext, call.number) } } else null
            )
        }
        }
        }

        val sheetPanel = when {
            call.phase == CallPhase.ENDED -> Panel.ENDED
            call.phase == CallPhase.RINGING && replying -> Panel.REPLY
            call.phase == CallPhase.RINGING -> Panel.RINGING
            call.phase == CallPhase.CHOOSE_SIM -> Panel.SIM
            keypadOpen -> Panel.KEYPAD
            else -> Panel.CONTROLS
        }
        // The panels in a bottom sheet, edge to edge, as the screen had it before (the user, 2026-12-13: "la capsule en
        // bas était très bien"): Material 3's BottomSheetDefaults.ExpandedShape in our glass (ZoneSurface), 14 dp above
        // the panel, 12 dp at its sides, a readable column of 440 dp on a tablet; Hang up alone under the panel, 28 dp
        // below it, then 40 dp and the navigation bar. The sheet is the pane the controls' menus open above (MenuAbove).
        // Only the panel's own size changes, on SizeTransform's spec: the theme's default spatial spring.
        // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/SheetDefaults.kt#ExpandedShape
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/src/commonMain/kotlin/androidx/compose/animation/AnimatedContent.kt#SizeTransform
        // not ported: SizeTransform (Compose's own, called with the scheme's spec), expressive (the theme's MotionScheme.expressive(), Theme.kt)
        val menuPane = remember { MenuPane() }
        // Once the call has ended, the sheet stays still, where it was, as the model's (requests.md point 171,
        // 2026-12-18): no slide, no fade, no wave. It keeps the last panel of the live call, never an empty one (the
        // user, 2026-12-13: "la zone en bas reste mais sans les boutons c'est bizarre", against a zone left empty): the
        // button grid stays drawn, every button disabled (CallButtonPresenter.updateUi's setEnabled(false), its isEnabled
        // false for DISCONNECTED, InCallFragment#setEnabled on each controller), and End call stays in its place
        // (CallCardPresenter's shouldShowEndCallButton true for DISCONNECTED, InCallFragment#setEndCallButtonEnabled).
        // A declined call keeps its answer panel, as getShouldShowAnswerUi keeps the answer screen of a disconnected
        // incoming call. So the photo, the name and the reason keep the places they had during the call.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/InCallFragment.java#setEnabled
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/InCallFragment.java#setEndCallButtonEnabled
        // not ported: setCallState (the contact grid's state is the rows above; the button chooser is CallControls')
        // not ported: LogUtil (platform: the app logs nothing of a call)
        val ended = sheetPanel == Panel.ENDED
        val livePanel = remember(call.id) { mutableStateOf(sheetPanel) }
        if (!ended && livePanel.value != sheetPanel) livePanel.value = sheetPanel
        // ContactGridManager#setCallState: a new state changes the rows' words (updatePrimaryNameAndPhoto,
        // updateBottomRow, updateTopRow), never where the grid stands. So the bottom keeps one room in every phase of
        // the call, the taller panel's: the controls' sheet (its handle's padding, the six buttons, the gap, Hang up,
        // the bottom, as the sheet below lays them), measured unseen in the same pass as the sheet of the phase, which
        // is laid at its bottom, while another panel shows (once the controls show, they are measured themselves),
        // the tallest room of the call kept so the panels' change of size moves nothing. The caller's face and name
        // then stand at one place ringing, during the call and once it has ended.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/ContactGridManager.java#setCallState
        // not ported: updateDeviceNumberRow (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#ContactGrid)
        // not ported: updatePrimaryNameAndPhoto, updateBottomRow, updateTopRow (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#ContactGrid)
        // The controls' sheet as the screen lays it:
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#L408-L410
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#L456-L460
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#L469-L476
        // not ported: Panel, CONTROLS, onCenter, hangUpAt, wave, GlassWave, custom, hangUpFill, accent, hangUp (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallScreen)
        val primaryCallState = call
        val tallest = remember(call.id) { IntArray(1) }
        androidx.compose.ui.layout.Layout(
            contents = listOf(
                {
                    // The controls' sheet, unseen: never placed, nothing for TalkBack, its entrance not counted as
                    // played (no LocalAppearPanel); only while another panel shows.
                    if (livePanel.value != Panel.CONTROLS && livePanel.value != Panel.KEYPAD) Column(
                        Modifier.fillMaxWidth().clearAndSetSemantics {},
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Spacer(Modifier.height(DragHandleVerticalPadding))
                        Box(Modifier.padding(horizontal = 12.dp).widthIn(max = 440.dp).fillMaxWidth()) {
                            CallControls(state, primaryCallState, actions, onKeypad = {}, onAddCall = {})
                        }
                        Spacer(Modifier.height(28.dp))
                        EndCallButton {}
                        Spacer(Modifier.height(40.dp))
                        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                    }
                },
                {
        Box(Modifier.fillMaxWidth()) {
        // The sheet floats over the recorded ground as FloatingFrame's panes do (LocalGlassBackdrop provided around
        // them): the kit's FloatingPane, its glass the ground blurred, colour-controlled and lensed inside the shape,
        // in the look's floatTint; without glass, ZoneSurface's Material surface.
        CompositionLocalProvider(LocalGlassBackdrop provides glassBackdrop) {
        FloatingPane(
            shape = BottomSheetDefaults.ExpandedShape,
            modifier = Modifier.fillMaxWidth().menuPane(menuPane)
        ) {
        CompositionLocalProvider(LocalMenuPane provides menuPane) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(DragHandleVerticalPadding))
        Box(Modifier.padding(horizontal = 12.dp).widthIn(max = 440.dp).fillMaxWidth()) {
            AnimatedContent(
                targetState = livePanel.value,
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
                // Each panel's buttons rise once per call (Appear, kept in the call's store).
                CompositionLocalProvider(LocalAppearPanel provides Triple(actions, call.id, panel.name)) {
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
                        getDtmfText = { dtmfText.value },
                        setDtmfText = { dtmfText.value = it },
                        onHide = { onKeypad(false) }
                    )
                    Panel.CONTROLS -> CallControls(
                        state, call, actions,
                        onKeypad = { onKeypad(true) },
                        onAddCall = onAddCall,
                        enabled = !ended
                    )
                    // Never shown: the sheet keeps the live call's last panel once the call has ended (livePanel).
                    Panel.ENDED -> Spacer(Modifier.fillMaxWidth())
                }
                }
            }
        }
        // Hang up alone under the grid and the keypad, at the same place for both (incall_end_call, apart from the
        // buttons); once the call has ended it stays in its place (shouldShowEndCallButton), nothing let go.
        if (livePanel.value == Panel.CONTROLS || livePanel.value == Panel.KEYPAD) {
            Spacer(Modifier.height(28.dp))
            EndCallButton { actions.hangUp(call.id) }
        }
        Spacer(Modifier.height(40.dp))
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
        }
        }
        }
        }
                }
            )
        ) { (unseen, shown), constraints ->
            // Both measured as the column offers (no least height), the room the taller one's and the tallest the
            // call has had, the phase's sheet at its bottom; the unseen sheet is never placed, so never drawn nor
            // touched.
            val loose = constraints.copy(minHeight = 0)
            unseen.firstOrNull()?.measure(loose)?.let { tallest[0] = maxOf(tallest[0], it.height) }
            val placeable = shown.first().measure(loose)
            val height = maxOf(tallest[0], placeable.height, constraints.minHeight)
            layout(placeable.width, height) { placeable.place(0, height - placeable.height) }
        }
    }
    // Back closes the keypad, as its Hide does.
    androidx.activity.compose.BackHandler(keypadOpen && call.phase != CallPhase.ENDED && call.phase != CallPhase.RINGING) { onKeypad(false) }
    wave?.let { w ->
        Canvas(Modifier.matchParentSize()) { drawGlassWave(w, waveProgress.value, waveAlpha.value) }
    }
    }
    }
    }
    }
    // A call whose wait ";" holds digits back asks for them over every panel, a video call's too, in the screen's own
    // theme (dark over a saved contact's ground).
    state.calls.firstOrNull { it.postDialWait != null }?.let { waiting ->
        PostCharDialog(waiting.id, waiting.postDialWait.orEmpty(), actions)
    }
    // Why a call failed, a video call's move to Wi-Fi that failed, an international call over Wi-Fi: the store's
    // dialog over the screen (CallDialogs.kt).
    val callDialog by actions.dialog.collectAsState()
    callDialog?.let { CallDialogs(it, actions) }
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
 * What the contact grid knows of the person on the line, LineageOS's PrimaryInfo (Apache-2.0, The Android Open Source
 * Project): the number, the name, whether the name is only the number, the number's label, the location, spam, and
 * whether the person is a saved contact. CallScreen fills it from CallInfo, the phone book and the number's place.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/protocol/PrimaryInfo.java#PrimaryInfo
 * not ported: photo, photoUri, photoType, isContactPhotoShown (CallerFace draws the face from the phone book)
 * not ported: isSipCall, answeringDisconnectsOngoingCall, contactInfoLookupKey, multimediaData, showInCallButtonGrid, numberPresentation (the rows never read them)
 * not ported: isWorkCall (CallInfo.work, read from the call)
 * not ported: builder, Builder, build, empty, toString (a Kotlin data class's constructor, copy and toString)
 * not ported: setNumber, setName, setNameIsNumber, setLabel, setLocation, setIsSpam, setIsLocalContact, setIsWorkCall (the constructor's parameters)
 * not ported: setPhoto, setPhotoUri, setPhotoType, setIsContactPhotoShown, setIsSipCall, setAnsweringDisconnectsOngoingCall (fields not ported above)
 * not ported: setContactInfoLookupKey, setMultimediaData, setShowInCallButtonGrid, setNumberPresentation (fields not ported above)
 */
private data class PrimaryInfo(
    val number: String?,
    val name: String?,
    val nameIsNumber: Boolean,
    val label: String?,
    val location: String?,
    val isSpam: Boolean,
    val isLocalContact: Boolean
)

/**
 * Gets the content of the top row, LineageOS's TopRow (Apache-2.0, The Android Open Source Project): the words over
 * the name, "Incoming call", "Incoming via <SIM>" with the SIM's name in the primary colour, "Calling via <SIM>",
 * "Calling", the number when it is said nowhere else, the connection's label. The model's words, shortened to the
 * suite's plain form (no "…", "from" at the end).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/TopRow.java#getInfo
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/TopRow.java#shouldShowNumber
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/TopRow.java#getLabelForIncoming
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/TopRow.java#getColoredConnectionLabel
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/TopRow.java#getLabelForIncomingVideo
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/TopRow.java#getLabelForDialing
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/TopRow.java#getCallingViaLabel
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/TopRow.java#getConnectionLabel
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/TopRow.java#isAccount
 * not ported: getLabelForVideoRequest, hasSentVideoUpgradeRequest, hasReceivedVideoUpgradeRequest, REQUEST_FAILED (no upgrade to video from the voice screen)
 * not ported: PULLING, CALL_PENDING, customLabel, isRemotelyHeld (Telecom gives an app none of them)
 * not ported: simSuggestionReason, FREQUENT, INTRA_CARRIER (the SIM suggestion is Dialer's own preference service)
 * not ported: isAssistedDialed, assistedDialingExtras (the model's assisted dialing is a stub, none here)
 * not ported: gatewayNumber (Telecom's gateway is a system dialer's)
 * not ported: connectionIcon (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#updateNumberRow)
 * not ported: labelIsSingleLine (platform: Compose text wraps whole words)
 * not ported: spanDisplayNumber, createTtsSpannable, unicodeWrap (the number's text direction is set LTR where it is drawn)
 * HOLDING and CHOOSE_SIM, which Telecom tells an app and the model's grid never sees, keep the words they had:
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallStatus
 * not ported: CallStatus (its timer moved to the bottom row, its marks with it; only its held and SIM words here)
 */
private object TopRow {

    /** Content of the top row. */
    class Info(val label: AnnotatedString?)

    fun getInfo(state: CallInfo, primaryInfo: PrimaryInfo, primaryColor: Color): Info {
        var label: AnnotatedString? = null

        if (state.phase == CallPhase.RINGING) {
            // Call from
            // [Wi-Fi icon] Video call from
            // Hey Jake, pick up!
            // The subject in place of the words when there is one, plain text wrapping whole as the model's
            // labelIsSingleLine = false; shown under the notification's test (CallInfo's shownCallSubject: the
            // account's isCallSubjectSupported, the number shown), wrapped by BidiFormatter.
            val callSubject = state.shownCallSubject()
            if (!TextUtils.isEmpty(callSubject)) {
                label = AnnotatedString(callSubject!!)
            } else {
                label = getLabelForIncoming(state, primaryColor)
                // Show phone number if it's not displayed in name (center row) or location field (bottom row).
                if (shouldShowNumber(primaryInfo, isIncoming = true)) {
                    label = label + AnnotatedString(" " + primaryInfo.number.orEmpty())
                }
            }
        } else if (state.phase == CallPhase.DIALING) {
            label = AnnotatedString(getLabelForDialing(state))
        } else if (state.phase == CallPhase.HOLDING) {
            label = AnnotatedString("On hold")
        } else if (state.phase == CallPhase.CHOOSE_SIM) {
            label = AnnotatedString("Choose a SIM")
        } else if (state.phase == CallPhase.ACTIVE && shouldShowNumber(primaryInfo, isIncoming = false)) {
            label = AnnotatedString(primaryInfo.number.orEmpty())
        } else {
            label = getConnectionLabel(state)?.let(::AnnotatedString)
        }

        return Info(label)
    }

    private fun shouldShowNumber(primaryInfo: PrimaryInfo, isIncoming: Boolean): Boolean {
        if (primaryInfo.nameIsNumber) {
            return false
        }
        // Don't show number since it's already shown in bottom row of incoming screen if there is no location info.
        if (primaryInfo.location == null && isIncoming) {
            return false
        }
        if (primaryInfo.isLocalContact && !isIncoming) {
            return false
        }
        if (primaryInfo.number.isNullOrEmpty()) {
            return false
        }
        return true
    }

    private fun getLabelForIncoming(state: CallInfo, primaryColor: Color): AnnotatedString {
        return if (state.video) {
            AnnotatedString(getLabelForIncomingVideo(state.wifi))
        } else if (state.wifi && !state.connectionLabel.isNullOrEmpty()) {
            AnnotatedString(state.connectionLabel)
        } else if (isAccount(state)) {
            getColoredConnectionLabel(state, primaryColor)
        } else if (state.work) {
            AnnotatedString("Incoming work call")
        } else {
            AnnotatedString("Incoming call")
        }
    }

    private fun getColoredConnectionLabel(state: CallInfo, primaryColor: Color): AnnotatedString {
        val connectionLabel = state.connectionLabel.orEmpty()
        val label = "Incoming via $connectionLabel"
        val start = label.indexOf(connectionLabel)
        val end = start + connectionLabel.length
        return buildAnnotatedString {
            append(label)
            addStyle(SpanStyle(color = primaryColor), start, end)
        }
    }

    private fun getLabelForIncomingVideo(isWifi: Boolean): String =
        if (isWifi) "Incoming Wi-Fi video call" else "Incoming video call"

    private fun getLabelForDialing(state: CallInfo): String {
        if (!state.connectionLabel.isNullOrEmpty() && !state.wifi) {
            return getCallingViaLabel(state)
        } else {
            if (state.video) {
                return if (state.wifi) "Wi-Fi video calling" else "Video calling"
            }
            return "Calling"
        }
    }

    private fun getCallingViaLabel(state: CallInfo): String = "Calling via ${state.connectionLabel}"

    private fun getConnectionLabel(state: CallInfo): String? {
        return if (!state.connectionLabel.isNullOrEmpty() && (isAccount(state) || state.wifi || state.isConference)) {
            // We normally don't show a "call state label" at all when active
            // (but we can use the call state label to display the provider name).
            state.connectionLabel
        } else {
            null
        }
    }

    private fun isAccount(state: CallInfo): Boolean = !state.connectionLabel.isNullOrEmpty()
}

/**
 * Gets the content of the bottom row, LineageOS's BottomRow (Apache-2.0, The Android Open Source Project): its label
 * (a spam caller's warning, the call's end and why, else the location or the number's label and number), the timer
 * while the call is active, the work icon on a work call, the HD icon on a call in high definition that is not
 * forwarded, the forward icon on a forwarded call. HD as CallCardPresenter reads it: the call active and Telecom's
 * PROPERTY_HIGH_DEF_AUDIO (CallInfo.hd). Spam is a number whose STIR/SHAKEN check failed (the network's own answer: no
 * online caller lookup, by choice).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/BottomRow.java#getInfo
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/BottomRow.java#getLabelForPhoneNumber
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/BottomRow.java#isIncoming
 * not ported: isHdAttemptingIconVisible (CallCardPresenter blinks it on Motorola's carriers only, MotorolaUtils)
 * not ported: shouldPopulateAccessibilityEvent (Compose's semantics read the line)
 * not ported: DISCONNECTING, incall_hanging_up (Telecom's DISCONNECTING is shown as the call ended by CallStore)
 */
private object BottomRow {

    /** Content of the bottom row. */
    class Info(
        val label: String?,
        val isTimerVisible: Boolean,
        val isWorkIconVisible: Boolean,
        val isHdIconVisible: Boolean,
        val isForwardIconVisible: Boolean,
        val isSpamIconVisible: Boolean
    )

    fun getInfo(state: CallInfo, primaryInfo: PrimaryInfo): Info {
        val label: String?
        val isTimerVisible = state.phase == CallPhase.ACTIVE
        val isForwardIconVisible = state.forwarded
        val isWorkIconVisible = state.work
        val isHdAudioCall = state.phase == CallPhase.ACTIVE && state.hd
        var isHdIconVisible = isHdAudioCall && !isForwardIconVisible
        var isSpamIconVisible = false

        if (isIncoming(state) && primaryInfo.isSpam) {
            label = "Suspected spam caller"
            isSpamIconVisible = true
            isHdIconVisible = false
        } else if (state.phase == CallPhase.ENDED) {
            label = state.endedReason?.takeIf { it.isNotEmpty() } ?: "Call ended"
        } else {
            label = getLabelForPhoneNumber(primaryInfo)
        }

        return Info(label, isTimerVisible, isWorkIconVisible, isHdIconVisible, isForwardIconVisible, isSpamIconVisible)
    }

    private fun getLabelForPhoneNumber(primaryInfo: PrimaryInfo): String? {
        if (primaryInfo.location != null) {
            return primaryInfo.location
        }
        if (!primaryInfo.nameIsNumber && !primaryInfo.number.isNullOrEmpty()) {
            return if (primaryInfo.label == null) primaryInfo.number else primaryInfo.label + " " + primaryInfo.number
        }
        return null
    }

    private fun isIncoming(state: CallInfo): Boolean = state.phase == CallPhase.RINGING
}

/**
 * The contact grid in Fossify Phone's order (its activity_call.xml, the idea only: GPL-3.0, no code taken; the user's
 * choice, 2026-12-13), in the screen's column, every line centred inside the window's margins, one colour each, 12 dp
 * apart (normal_margin): activity_margin (16 dp) under the status bar, caller_avatar as large as the room allows (168 dp
 * at most, shrinking, gone under 64 dp), caller_name_label 16 dp below it, caller_number with the marks beside it,
 * call_status_label, then the SIM (call_sim_image, call_sim_id); the network beside the number, else beside the status
 * (networkOnNumberLine); 16 dp above the sheet. The grid is
 * LineageOS's incall_contact_grid of fragment_incoming_call.xml: the whole room above the answer method (match_parent),
 * its rows in this order, incall_data_container's room for the face; the group, face and rows together, centred in that
 * room in every phase (ringing, dialing, active, held, ended), so it never jumps when the call is answered. A poster
 * keeps the order without the avatar, the name block alone centred: the poster is the photo. The pieces (Caller,
 * CallerFace and its shrinking rule, Participants) as the screen's column laid them:
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answer/impl/res/layout/fragment_incoming_call.xml#incall_contact_grid
 * not ported: incall_contact_grid's gravity top|center_horizontal and incall_data_container holding the avatar alone
 * under the rows (the user chose the group centred, face above, 2026-12-16)
 * not ported: incoming_preview_texture_view, incoming_preview_surface_view, incoming_preview_texture_view_overlay,
 * videocall_video_off (the video stage is VideoStage's)
 * not ported: incall_important_call_badge, incall_data_container_chip_container (no important or multimedia calls)
 * not ported: answer_method_container, incoming_secondary_button, incoming_secondary_button2 (the sheet's IncomingChoice)
 * https://raw.githubusercontent.com/FossifyOrg/Phone/main/app/src/main/res/layout/activity_call.xml
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/res/layout/frag_incall_voice.xml
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#L242-L409
 * not ported: CallStatus, RollingText, elapsed, Panel (the range's calls: the lines are updateTopRow, updateNumberRow, updateSimRow)
 * not ported: on_hold_status_holder, on_hold_caller_name, on_hold_label, imageView (the banner is OnHoldFragment, above)
 * not ported: hold_status_label (the status line says "On hold")
 * not ported: guideline, ongoing_call_holder, incoming_call_holder, call_end (the sheet and Hang up below)
 * not ported: incall_paginator, incall_pager, incall_dialpad_container, incall_end_call, incall_ui_container (the sheet and Hang up below)
 * not ported: incall_location_holder, device_number_row (the location is the number line's label; the phone's own number is not an app's)
 */
@Composable
private fun ColumnScope.ContactGrid(
    call: CallInfo,
    primaryInfo: PrimaryInfo,
    rowStyle: TextStyle,
    photo: String?,
    poster: String?,
    posterName: String?,
    actions: CallStore,
    onShowKeys: (() -> Unit)? = null
) {
    val normalMargin = 12.dp
    val callerAvatar = poster == null
    val margins = Modifier.padding(horizontal = IncallWindowMarginHorizontal)
    val participants = call.participants.isNotEmpty() && call.phase != CallPhase.ENDED
    // incall_contact_grid: the whole room above the sheet (match_parent), 16 dp kept at its top and bottom; the group
    // (caller_avatar, then the rows) centred in it in every phase of the call, so answering never moves it.
    Column(
        Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // caller_avatar: what the rows leave, 168 dp at most, gone under 64 dp (incall_data_container's room); the rows
        // are measured first, so the face shrinks or goes before any text is cut.
        if (callerAvatar) {
            BoxWithConstraints(Modifier.weight(1f, fill = false).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val face = minOf(CallFaceSize, maxHeight, maxWidth - 48.dp)
                if (face >= 64.dp) CallerFace(call, photo, face)
            }
            // caller_name_label
            Spacer(Modifier.height(16.dp))
        }
        Box(margins) { Caller(call, primaryInfo, rowStyle, compact = false, poster = poster, posterName = posterName) }
        // caller_number
        Spacer(Modifier.height(normalMargin))
        Box(margins) { updateNumberRow(call, primaryInfo, rowStyle) }
        // call_status_label
        Spacer(Modifier.height(normalMargin))
        Box(margins) { updateTopRow(call, primaryInfo, rowStyle) }
        // call_sim_image, call_sim_id
        Spacer(Modifier.height(normalMargin))
        Box(margins) { updateSimRow(call, rowStyle, onShowKeys) }
        if (participants) {
            Spacer(Modifier.height(16.dp))
            Box(margins) { Participants(call.participants, onSplit = actions::split, onHangUp = actions::hangUp) }
        }
    }
}

/**
 * The status line, LineageOS's ContactGridManager.updateTopRow with TopRow.getInfo's label alone: the SIM and the number
 * have their own lines here, so getInfo is asked without them (its connectionLabel and number left out) and says only
 * "Incoming call", "Calling", "On hold"; while the call is active, the bottom row's timer instead (BottomRow's
 * isTimerVisible). Nothing to say keeps the line's room (INVISIBLE), so the lines never move. "On hold" is still text,
 * as the model's statusTextView: no animation of its own. One colour, the row's.
 * The call's network (the model's connectionIconImageView: ContactGridTopRow, "4G", "5G", the Wi-Fi icon and "Wi-Fi
 * calling", an old or unprotected network in its protection's colour) comes after the words or the timer when the
 * number line shows nothing (networkOnNumberLine), set apart by a 12 dp gap only when there are words (topRowSpace
 * VISIBLE only beside a status text); none on an encrypted or ended call (callProtocol). The line wraps whole at a
 * large font (a FlowRow, as the SIM line) and keeps one line's room, so the mark coming or going moves nothing.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/ContactGridManager.java#updateTopRow
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/NetworkChip.kt#ContactGridTopRow
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallStatus
 * not ported: CallStatus (its words are TopRow's now, its timer the status line's)
 * not ported: setSingleLine, setSelected (the marquee: the words wrap whole here)
 * not ported: ContactGridTopRow, contactgrid_top_row (in app/src/main/java/com/yaz/dialer/ui/component/NetworkChip.kt#ContactGridTopRow)
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun updateTopRow(call: CallInfo, primaryInfo: PrimaryInfo, statusTextView: TextStyle) {
    val info = TopRow.getInfo(call.copy(connectionLabel = null), primaryInfo.copy(number = null), statusTextView.color)
    val bottom = BottomRow.getInfo(call, primaryInfo)
    val isTimerVisible = bottom.isTimerVisible
    // info.icon: the call's network, here only when the number line has nothing to carry it.
    val icon = callProtocol(call)?.takeUnless {
        networkOnNumberLine(bottom.label, bottom.isWorkIconVisible, bottom.isHdIconVisible, bottom.isForwardIconVisible)
    }
    val lineHeight = with(androidx.compose.ui.platform.LocalDensity.current) { statusTextView.lineHeight.toDp() }
    // statusTextView VISIBLE when there is something to say; INVISIBLE (the room kept) otherwise.
    val statusVisible = isTimerVisible || !TextUtils.isEmpty(info.label)
    FlowRow(
        Modifier.fillMaxWidth().heightIn(min = lineHeight),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        if (statusVisible) {
            // statusTextView.setText(info.label): still text in every state, "On hold" included.
            Box(contentAlignment = Alignment.Center) {
                if (isTimerVisible) {
                    RollingText(elapsed(call.connectedAt), statusTextView)
                } else if (call.phase == CallPhase.RINGING && !TextUtils.isEmpty(call.shownCallSubject())) {
                    // A subject is text from outside of any length: four lines at most, so it never pushes the caller off screen.
                    Text(info.label!!.text, style = statusTextView, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis)
                } else {
                    Text(info.label!!.text, style = statusTextView, textAlign = TextAlign.Center)
                }
            }
        }
        // connectionIconImageView VISIBLE with info.icon, GONE without; topRowSpace is the row's 12 dp gap.
        icon?.let { ContactGridTopRow(it, CellProtection.protectionOf(it), statusTextView) }
    }
}

/**
 * Which line carries the call's network: the number line when it shows something (its label, the work, HD or forward
 * mark: updateBottomRow's bottomTextView and icons, the test updateNumberRow returns on), else the status line
 * (updateTopRow's connection icon beside the status text). One answer, read by both lines, so the mark is never on two.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/ContactGridManager.java#updateBottomRow
 * not ported: updateBottomRow (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#updateBottomRow)
 */
internal fun networkOnNumberLine(
    label: String?,
    isWorkIconVisible: Boolean,
    isHdIconVisible: Boolean,
    isForwardIconVisible: Boolean
): Boolean = label != null || isWorkIconVisible || isHdIconVisible || isForwardIconVisible

/**
 * The SIM line: the SIM the call came on or goes out on (the connection label, TopRow's isAccount), then the
 * encrypted line's mark, as the old status row laid them; the network is on the number line, else the status line
 * (networkOnNumberLine).
 * Drawn only when it has something to say; the words wrap whole.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/TopRow.java#isAccount
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#L242-L409
 * not ported: CallStatus, RollingText, elapsed, Panel (the range's calls: only its status row's lock comes here)
 * not ported: isAccount (TopRow's, its test written here on the connection label)
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun updateSimRow(call: CallInfo, style: TextStyle, onShowKeys: (() -> Unit)? = null) {
    val ended = call.phase == CallPhase.ENDED
    // Once the call has ended the line keeps its room, its last words unseen, so the name and the reason above it
    // stay where they were during the call (the sheet's room below does the same).
    val lastEncrypted = remember(call.id) { mutableStateOf(false) }
    if (!ended) {
        if (lastEncrypted.value != call.encrypted) lastEncrypted.value = call.encrypted
    }
    val connectionLabel = call.connectionLabel?.takeIf { it.isNotEmpty() }
    val encrypted = if (ended) lastEncrypted.value else call.encrypted
    if (connectionLabel == null && !encrypted) return
    FlowRow(
        Modifier.fillMaxWidth().graphicsLayer { alpha = if (ended) 0f else 1f },
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        connectionLabel?.let { Text(it, style = style, textAlign = TextAlign.Center) }
        if (encrypted) {
            // Over the messaging app's encrypted line: the phone network has nothing to do with it.
            // Once the call has ended the capsule keeps its room unseen and does nothing.
            EncryptedChip(style, onShowKeys = onShowKeys?.let { show -> { if (!ended) show() } })
        }
    }
}

/**
 * The number line: BottomRow's label (the location, or the number when the name is not it, the call's end, or
 * "Suspected spam caller" in the error colour with its icon), centred, the work, HD and forward icons beside it. The
 * number reads left to right in every language. After the label and its marks, the call's network (ContactGridTopRow:
 * "4G", "5G", the Wi-Fi icon and "Wi-Fi calling", an old or unprotected network in its protection's colour), as the
 * model's bottom row carries its marks beside the label, set apart by a 12 dp gap (the SIM line's), never a dot; none
 * on an encrypted or ended call (callProtocol). The line wraps whole at a large font (a FlowRow, as the SIM line). A
 * line with nothing to show is not drawn, and the network then goes on the status line (networkOnNumberLine).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/ContactGridManager.java#updateBottomRow
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/NetworkChip.kt#ContactGridTopRow
 * not ported: updateBottomRow (its timer goes to the status line, updateTopRow; its label and marks come here)
 * not ported: ContactGridTopRow (in app/src/main/java/com/yaz/dialer/ui/component/NetworkChip.kt#ContactGridTopRow)
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun updateNumberRow(call: CallInfo, primaryInfo: PrimaryInfo, style: TextStyle) {
    val info = BottomRow.getInfo(call, primaryInfo)
    val label = info.label
    val isWorkIconVisible = info.isWorkIconVisible
    val isHdIconVisible = info.isHdIconVisible
    val isForwardIconVisible = info.isForwardIconVisible
    // The call's own network (callProtocol gives none for an encrypted or ended call).
    val connectionIcon = callProtocol(call)
    if (!networkOnNumberLine(label, isWorkIconVisible, isHdIconVisible, isForwardIconVisible)) return
    val bottomTextView = if (info.isSpamIconVisible) style.copy(color = MaterialTheme.colorScheme.error) else style
    val lineHeight = with(androidx.compose.ui.platform.LocalDensity.current) { style.lineHeight.toDp() }
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        ContactGridBottomRow(isWorkIconVisible, isHdIconVisible, isForwardIconVisible, style) {
            if (info.isSpamIconVisible) {
                Icon(AppIcons.Report, contentDescription = null, tint = bottomTextView.color, modifier = Modifier.padding(end = 8.dp).size(lineHeight))
            }
            label?.let {
                val textStyle = if (it == primaryInfo.number) bottomTextView.copy(textDirection = TextDirection.Ltr) else bottomTextView
                Text(it, style = textStyle, textAlign = TextAlign.Center)
            }
        }
        connectionIcon?.let { ContactGridTopRow(it, CellProtection.protectionOf(it), style) }
    }
}

/**
 * The bottom row on the page, LineageOS's ContactGridManager.updateBottomRow: the marks (work, HD, forward;
 * ContactGridBottomRow), the spam icon and the label in the error colour on a spam caller, then the text switcher:
 * the timer while the call is active, else the label. A forwarded call shows its label beside the timer (the model's
 * forwardedNumberView), set apart by a gap, never a dot. This compact row (the keypad open) is the number line and
 * the status line at once, so the call's network (ContactGridTopRow, as updateNumberRow and updateTopRow draw it) comes
 * after its words or its timer, set apart by a 12 dp gap; none on an encrypted or ended call (callProtocol). It wraps
 * whole at a large font (a FlowRow, as the SIM line).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/ContactGridManager.java#updateBottomRow
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/NetworkChip.kt#ContactGridTopRow
 * not ported: setAllCaps (the suite's plain text: the error colour and the icon mark the warning)
 * not ported: asd_hd_icon, setActivated, isRunning (the HD attempting animation: not ported in BottomRow)
 * not ported: setBase, elapsedRealtime, isTimerStarted (the timer is elapsed(), from the call's connect time)
 * not ported: getLayoutDirection, LAYOUT_DIRECTION_LTR (a Row lays the label and the timer in the page's direction)
 * not ported: ContactGridTopRow (in app/src/main/java/com/yaz/dialer/ui/component/NetworkChip.kt#ContactGridTopRow)
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun updateBottomRow(call: CallInfo, primaryInfo: PrimaryInfo, style: TextStyle) {
    val info = BottomRow.getInfo(call, primaryInfo)
    val motionScheme = MaterialTheme.motionScheme
    val labelStyle = if (info.isSpamIconVisible) style.copy(color = MaterialTheme.colorScheme.error) else style
    val lineHeight = with(androidx.compose.ui.platform.LocalDensity.current) { style.lineHeight.toDp() }
    // The call's own network (callProtocol gives none for an encrypted or ended call).
    val connectionIcon = callProtocol(call)
    // bottomTextSwitcher with something in it: the timer, or a label or a mark (networkOnNumberLine's test); an empty
    // one is left out so the network alone stays centred.
    val bottomTextVisible = info.isTimerVisible ||
        networkOnNumberLine(info.label, info.isWorkIconVisible, info.isHdIconVisible, info.isForwardIconVisible)
    FlowRow(
        Modifier.heightIn(min = lineHeight).animateContentSize(motionScheme.defaultSpatialSpec()),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        if (bottomTextVisible) ContactGridBottomRow(
            isWorkIconVisible = info.isWorkIconVisible,
            isHdIconVisible = info.isHdIconVisible,
            isForwardIconVisible = info.isForwardIconVisible,
            style = style
        ) {
            if (info.isSpamIconVisible) {
                Icon(AppIcons.Report, contentDescription = null, tint = labelStyle.color, modifier = Modifier.padding(end = 8.dp).size(lineHeight))
            }
            if (info.isForwardIconVisible && info.isTimerVisible) {
                info.label?.let { Text(it, style = labelStyle) }
                Spacer(Modifier.width(12.dp))
            }
            if (info.isTimerVisible) {
                RollingText(elapsed(call.connectedAt), style)
            } else {
                // A label for another: its width follows on the default spatial spring (SizeTransform keeps its clip,
                // only its spec read from the scheme).
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/src/commonMain/kotlin/androidx/compose/animation/AnimatedContent.kt#SizeTransform
                // not ported: SizeTransform (Compose's own, called with the scheme's spec)
                AnimatedContent(
                    targetState = info.label.orEmpty(),
                    transitionSpec = {
                        fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.fastEffectsSpec()) using
                            SizeTransform { _, _ -> motionScheme.defaultSpatialSpec() }
                    },
                    label = "bottom row"
                ) { text ->
                    // The number reads left to right in every language (updatePrimaryNameAndPhoto's nameDirection).
                    val textStyle = if (text == primaryInfo.number) labelStyle.copy(textDirection = TextDirection.Ltr) else labelStyle
                    Text(text, style = textStyle, textAlign = TextAlign.Center)
                }
            }
        }
        connectionIcon?.let { ContactGridTopRow(it, CellProtection.protectionOf(it), style) }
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

/**
 * The time since [since], ticking once a second: the call's one clock, the bottom row's timer and the island's.
 * ContactGridManager#updateBottomRow's bottomTimerView is a Chronometer, whose text is Android's
 * DateUtils.formatElapsedTime of the seconds since its base (hours past the hour).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/ContactGridManager.java#updateBottomRow
 * not ported: updateBottomRow's label, icons and forwarded number (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#updateBottomRow)
 * not ported: setBase, elapsedRealtime, start, stop, isTimerStarted, LogUtil (platform: Compose recomposes the timer text)
 */
// The timer's clock, the system's by default; a picture holds it.
// https://raw.githubusercontent.com/android/nowinandroid/main/core/ui/src/main/kotlin/com/google/samples/apps/nowinandroid/core/ui/LocalTimeZone.kt#LocalTimeZone
val LocalCallClock = compositionLocalOf<() -> Long> { { System.currentTimeMillis() } }

@Composable
internal fun elapsed(since: Long): String {
    val clock = LocalCallClock.current
    var now by remember { mutableLongStateOf(clock()) }
    LaunchedEffect(since) {
        while (true) {
            now = clock()
            delay(1000L - now % 1000L)
        }
    }
    if (since <= 0) return "Connecting"
    val seconds = ((now - since) / 1000).coerceAtLeast(0)
    return android.text.format.DateUtils.formatElapsedTime(seconds)
}

/** The round photo of the call, the visual validated 2026-11-06: 168 dp. */
private val CallFaceSize = 168.dp

/**
 * The room Material 3's bottom sheet keeps above its content: its drag handle's vertical padding,
 * private in Material so restated here.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/SheetDefaults.kt#DragHandleVerticalPadding
 * not ported: DragHandle (no handle: the panel does not drag), BottomSheetDefaults' other values,
 * SheetState, BottomSheetAnimationSpec (not concerned).
 */
private val DragHandleVerticalPadding get() = 22.dp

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
 * The person's photo or initial, flat and round, under the number: still while the call goes out (requests.md point
 * 167), when the other side picks up it pops once, on hold it fades back (Caller's avatar, moved here):
 * https://github.com/213YaZ786/Dialer/blob/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#Caller
 */
@Composable
private fun CallerFace(call: CallInfo, photo: String?, size: Dp) {
    val accent = MaterialTheme.colorScheme.primary
    val pop = rememberCallerPop(call)
    val dim by animateFloatAsState(if (call.phase == CallPhase.HOLDING) 0.45f else 1f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "dim")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
                alpha = dim
            }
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
 * The person on the line: their name; over a poster, larger, in the poster's style. Their round photo is
 * CallerFace, above the name.
 */
@Composable
private fun Caller(
    call: CallInfo,
    primaryInfo: PrimaryInfo,
    rowStyle: TextStyle,
    compact: Boolean,
    poster: String? = null,
    posterName: String? = null,
    overVideo: Boolean = false
) {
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
        val shownName = call.name ?: posterName ?: call.title
        // The name whole on the lines it needs, never cut (WholeText, as the plain name below).
        // The poster's dark theme (PosterTheme) colours the words on the photo: its onSurface, no fixed white.
        WholeText(
            posterName(shownName, poster),
            style = posterNameStyle(MaterialTheme.typography.displayMedium.copy(fontSize = 40.sp, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified), poster),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = dim }
        )
        return
    }

    // The name (Dialer.Incall.TextAppearance.Large, 36sp, textColorPrimary); the lines around it are ContactGrid's.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/res/layout/frag_incall_voice.xml
    val contactNameTextView = MaterialTheme.typography.displaySmall.copy(
        fontSize = 36.sp,
        lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center
    )
    updatePrimaryNameAndPhoto(primaryInfo, contactNameTextView)
}

/**
 * The name, LineageOS's ContactGridManager.updatePrimaryNameAndPhoto: nothing for an empty name; the direction of the
 * name field LTR when the name is only the number, else inherited; two lines at most, the size stepping down from the
 * style's (36 sp) to 14 sp before the end is cut (Compose's TextAutoSize.StepBased with maxLines 2 and Ellipsis: it
 * counts an ellipsized last line as an overflow, so it shrinks first).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/ContactGridManager.java#updatePrimaryNameAndPhoto
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/text/TextAutoSize.kt#StepBased
 * not ported: createTtsSpannable (TalkBack reads a number's digits in a Text already)
 * not ported: avatarImageView, hideAvatar, avatarSize, updateAvatarVisibility, loadPhotoWithGlide (the photo is CallerFace)
 */
@Composable
private fun updatePrimaryNameAndPhoto(primaryInfo: PrimaryInfo, contactNameTextView: TextStyle) {
    val name = primaryInfo.name
    if (TextUtils.isEmpty(name)) {
        return
    }
    // Set direction of the name field
    var nameDirection = TextDirection.Content
    if (primaryInfo.nameIsNumber) {
        nameDirection = TextDirection.Ltr
    }
    androidx.compose.foundation.text.BasicText(
        name!!,
        style = contactNameTextView.copy(textDirection = nameDirection),
        maxLines = 2,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = contactNameTextView.fontSize)
    )
}

// Where the halos of a picture's colours lie, the first, second and third (point 193, the user's choice on a picture),
// and their alpha, by day and by night.
private val PicturePlaces = listOf(
    Halo(0.5f, 0f, 1.2f, Color.Unspecified),
    Halo(1f, 0.34f, 1.0f, Color.Unspecified),
    Halo(0f, 0.52f, 1.0f, Color.Unspecified)
)
private const val PictureAlpha = 0.80f

// The window's look, its wash in the contact's colour. The colours of the contact's [picture] first, one halo each in
// its own place, over the plain ground with glass off too (a look of glassLookOf's, its halos the picture's alone):
// they come in by [arrival], the window's own halos going as they arrive. Else the colour [color] chosen in Contacts:
// each halo where it is, at its alpha. Each colour is the one the app's own wash takes, from the roles of the
// contact's colour. The window's look itself without a picture's colour and without glass, a colour or with 0 (the
// accent in the look row).
// https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/glass/Glass.kt#Halo
// https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/color/MaterialColors.java#getColorRoles
internal fun contactWash(
    window: GlassLook?,
    color: Int?,
    scheme: ColorScheme,
    picture: List<Int> = emptyList(),
    arrival: Float = 1f
): GlassLook? {
    val dark = !isLightTheme(scheme)
    fun wash(tint: Int): Color {
        val roles = getColorRoles(scheme, tint)
        return groundSide(roles.accentContainer, roles.onAccentContainer, dark)
    }
    val base: GlassLook
    val halos: List<Halo>
    if (picture.isNotEmpty()) {
        base = window ?: glassLookOf(scheme)
        val leaving = if (arrival < 1f) window?.halos.orEmpty().map {
            Halo(it.x, it.y, it.radius, it.color.copy(alpha = it.color.alpha * (1f - arrival)))
        } else emptyList()
        halos = leaving + picture.zip(PicturePlaces) { tint, place ->
            Halo(place.x, place.y, place.radius, wash(tint).copy(alpha = PictureAlpha * arrival))
        }
    } else {
        if (window == null || color == null || color == 0) return window
        base = window
        val chosen = wash(color)
        halos = window.halos.map { Halo(it.x, it.y, it.radius, chosen.copy(alpha = it.color.alpha)) }
    }
    return GlassLook(
        base.dark, base.ground, halos,
        zoneTint = base.zoneTint, floatTint = base.floatTint, accentTint = base.accentTint,
        quiet = base.quiet, liquidZones = base.liquidZones
    )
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
            // Each person's row as FlorisBoard's ImeUi row: Private and Hang up laid after the name for END (a right
            // hand), before it for START (Settings' Left-handed) with Hang up outermost; the paddings trade sides.
            // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
            // not ported: OneHandedPanel, oneHandedModeScaleFactor and keyboardWeight (nothing is narrowed), the
            // portrait-only test, the Ltr provided around the row, SnyggBox, bottomOffset
            val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
            people.forEach { person ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(
                        start = if (oneHandedMode == OneHandedMode.START) 8.dp else 20.dp,
                        end = if (oneHandedMode == OneHandedMode.START) 20.dp else 8.dp,
                        top = 4.dp,
                        bottom = 4.dp
                    )
                ) {
                    val hangUp: @Composable () -> Unit = {
                        if (person.canHangUp) {
                            ZoneSurface(
                                shape = CircleShape,
                                onClick = {
                                    haptics.firm()
                                    onHangUp(person.id)
                                },
                                // As large as Material's minimum target, the whole target the circle's own.
                                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/InteractiveComponentSize.kt#LocalMinimumInteractiveComponentSize
                                modifier = Modifier
                                    .padding(start = if (oneHandedMode == OneHandedMode.END) 8.dp else 0.dp)
                                    .size(LocalMinimumInteractiveComponentSize.current)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(AppIcons.CallEnd, contentDescription = "Hang up on ${person.title}", tint = customColors().hangUp.accent)
                                }
                            }
                        }
                    }
                    if (oneHandedMode == OneHandedMode.START) hangUp()
                    if (oneHandedMode == OneHandedMode.END) {
                        // The name whole on the lines it needs (WholeText, as the caller's name above).
                        WholeText(person.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    }
                    if (person.canSplit) {
                        QuietButton(onClick = {
                            haptics.tick()
                            onSplit(person.id)
                        }, modifier = Modifier.padding(start = 8.dp)) { Text("Private") }
                    }
                    if (oneHandedMode == OneHandedMode.START) {
                        WholeText(person.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 8.dp))
                    }
                    if (oneHandedMode == OneHandedMode.END) hangUp()
                }
            }
        }
    }
}

/**
 * The call behind, LineageOS's OnHoldFragment (Apache-2.0, The Android Open Source Project) and its
 * incall_on_hold_banner.xml: a row at the top, paddingStart and paddingEnd 24 dp, paddingTop and paddingBottom 16 dp;
 * hold_phone_icon 18 dp (the video camera for a video call), hold_contact_name 8 dp after it and 24 dp before
 * incall_on_hold, in Dialer.Incall.TextAppearance ([textAppearance]). No background (the banner's #CC212121 left: no
 * zone on what does nothing); the words in the theme's onSurface, not white. Swap and Merge are the grid's. Drawn in
 * Compose as the card it replaces drew its row (OtherCall):
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/hold/OnHoldFragment.java#onCreateView
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/hold/res/layout/incall_on_hold_banner.xml
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#OtherCall
 * not ported: OtherCall (its card, Merge and Switch: the banner has no zone, the grid holds Merge and Swap)
 * Shown only for a held secondary on the in-call screen (CallScreen's InCallFragment#setSecondary).
 * not ported: inflate, findViewById (platform: Compose has no inflated layouts)
 * not ported: newInstance, getParcelable (the composable takes the call)
 * not ported: OnAttachStateChangeListener, onViewAttachedToWindow, onViewDetachedFromWindow, setPadTopInset, applyInset (CallScreen pads the status bar above it)
 * not ported: singleLine, ellipsize (the name whole, WholeText, ui-rules 7)
 * not ported: createTtsSpannable, unicodeWrap (the name's direction set LTR)
 */
@Composable
private fun OnHoldFragment(secondaryInfo: CallInfo, textAppearance: TextStyle) {
    val paddingStart = 24.dp
    val paddingTop = 16.dp
    val layoutMarginStart = 8.dp
    val layoutMarginEnd = 24.dp
    val nameIsNumber = secondaryInfo.name == null
    val isVideoCall = secondaryInfo.video
    Row(Modifier.padding(horizontal = paddingStart, vertical = paddingTop), verticalAlignment = Alignment.CenterVertically) {
        // hold_phone_icon
        Icon(if (isVideoCall) AppIcons.Videocam else AppIcons.Hold, contentDescription = null, tint = textAppearance.color, modifier = Modifier.size(18.dp))
        // hold_contact_name
        WholeText(
            secondaryInfo.title,
            style = if (nameIsNumber) textAppearance.copy(textDirection = TextDirection.Ltr) else textAppearance,
            modifier = Modifier.weight(1f).padding(start = layoutMarginStart, end = layoutMarginEnd)
        )
        // incall_on_hold
        Text("On hold", style = textAppearance)
    }
}

/**
 * The SIMs Telecom offers for this call, when no default is set and none is remembered: LineageOS's
 * SelectPhoneAccountDialogFragment#onCreateDialog in the app's SimChooser. Each entry a tap that selects it with the
 * box's state (selectionListener); a SIM not selectable greyed with its hint; under them, when the options allow it
 * (getCanSetDefault), the default_account_checkbox row "Remember this choice", the whole row a tap on its box as SMS's
 * ReportSpamDialog draws its checkbox row; isDefaultChecked kept across a turn of the screen (onSaveInstanceState).
 * The list is not drawn while the worker still looks for a remembered SIM (the model shows its dialog once it answers).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/widget/SelectPhoneAccountDialogFragment.java#onCreateDialog
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#SimChooser
 * https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/main/java/com/yaz/sms/feature/conversations/ReportSpam.kt#ReportSpamDialog
 * not ported: onCreateDialog (as a function of its own: Compose draws the chooser here while the call waits for its SIM)
 * not ported: setTitle, select_account_dialog_title (the status line above says "Choose a SIM")
 * not ported: SelectAccountListAdapter, select_account_list_item (each entry here is its label and hint as Text)
 * not ported: onCancel, RESULT_DISMISSED (Cancel below hangs the call up, as the model's onDialogDismissed disconnects it)
 * not ported: ProtoParsers, getArguments, ARG_OPTIONS, getCallId (the options are the call's state)
 * not ported: ReportSpamDialog's dialog, title and buttons (only its checkbox row)
 */
@Composable
private fun SimChooser(call: CallInfo, actions: CallStore) {
    var isDefaultChecked by rememberSaveable(call.id) { mutableStateOf(false) }
    // InCallPresenter's addCallClicked for the chooser's rows: false again whenever the call's state changes.
    var addCallClicked by remember(call) { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (call.sims.isNotEmpty()) ZoneSurface(shape = ShapeDefaults.ExtraLarge, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 8.dp)) {
                call.sims.forEach { sim ->
                    // Each row's texts centred as the screen's column centres the caller's lines
                    // (horizontalAlignment CenterHorizontally, each Text's textAlign Center).
                    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallScreen
                    // not ported: the rest of CallScreen (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallScreen)
                    // A row taken once, as InCallPresenter#addCallClicked takes Add call once while the screen shows:
                    // addCallClicked set at the first tap, a second one returning, cleared when the calls' state
                    // changes (the call given anew to this chooser).
                    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#addCallClicked
                    // not ported: automaticallyMutedByAddCall, mute, addCall (in app/src/main/java/com/yaz/dialer/core/call/CallStore.kt#addCallClicked)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = sim.enabled) {
                                if (addCallClicked) return@clickable
                                addCallClicked = true
                                actions.chooseSim(call.id, sim, isDefaultChecked)
                            }
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            sim.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (sim.enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                            textAlign = TextAlign.Center
                        )
                        sim.hint?.let { hint ->
                            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        }
                    }
                }
                if (call.canSetDefault) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = isDefaultChecked, role = Role.Checkbox, onValueChange = { isDefaultChecked = it })
                            .padding(horizontal = 24.dp, vertical = 8.dp)
                    ) {
                        GlassCheck(checked = isDefaultChecked, onCheckedChange = null)
                        Text(stringResource(R.string.pre_call_select_phone_account_remember), modifier = Modifier.weight(1f, fill = false))
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        BigButton(AppIcons.CallEnd, "Cancel", customColors().hangUpFill) {
            actions.hangUp(call.id)
        }
    }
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
 * The keypad during a call, LineageOS InCallUI's DialpadFragment (Apache-2.0, The Android Open Source Project): the
 * presenter's UI, ready while the keypad shows (BaseFragment's onUiReady and onUiUnready); its digits field the
 * dialpad's DigitsEditText (incall_dialpad_fragment's dialpad_view), its key listener a DtmfKeyListener so a hardware
 * key plays its tone, no elegant text height; dialpad_back (the close icon, "Hide") at the row's start; appendDigitsToField
 * the field's text; onPressed a key's press and release sent to the presenter. End call stays under the keypad, the
 * screen's (frag_incall_voice's incall_end_call), so the keys hold no Hang up.
 * The field stays long clickable (the model's setLongClickable(false) left out, the user's point 40): Android's own text
 * toolbar offers Paste. What is pasted never enters the field as text: its 0-9 * # and commas are sent as tones one after
 * the other (DtmfSequence: 150 ms each, 200 ms apart, 3 s for a comma), each tone appended to the field as it plays, as a
 * key's; "Sending 3 of 16" on the line under the field while it goes on. The sending stops when the keypad leaves (Hide,
 * Back, the call ended, the screen gone): DisposableEffect's onDispose cancels it, no tone left playing.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/DialpadFragment.java#onCreateView
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/DialpadFragment.java#appendDigitsToField
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/DialpadFragment.java#onPressed
 * The field hosted in Compose as the dialpad hosts its own (AndroidView, the digits' row with its icon button at the start):
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#onCreateView
 * not ported: ContextThemeWrapper, cloneInContext, inflate, findViewById (the field is made in AndroidView's factory)
 * not ported: setCanDigitsBeEdited (DialpadView's: the in-call field takes no typing, its key listener sends tones)
 * not ported: configureKeypadListeners, setOnKeyListener, setOnPressedListener, onKey, onClick (GlassKeypad's onPress and onRelease, the close button's onClick)
 * not ported: endCallSpace, setShouldShowEndCallSpace, onResume (End call sits under the keypad, never over it)
 * not ported: setFormattedDigits, getFormattedDigits, InitPhoneNumberFormattingTextWatcherWorker, addTextChangedListener, TextWatcher (the dialpad's grouping: tones are not a number)
 * not ported: beforeTextChanged, onTextChanged, afterTextChanged, updateDialpadHint, isDigitsEmpty (the dialpad's watcher)
 * not ported: setOnLongClickListener, onLongClick, updateMenuOverflowButton, digitsFilled, digitsWidget (the dialpad's own)
 * not ported: animateShowDialpad, DialpadSlidingLinearLayout, getYFraction, setYFraction, getTranslationY, setTranslationY (the panel's fade through shows the keypad)
 * not ported: createPresenter, getPresenter, getUi, DialpadPresenter, onDestroyView (CallScreen keeps the presenter; onDispose lets it go)
 * The field's text is held above the keypad's page, as the model keeps it across a hide: CallScreen's [dtmfText] read
 * through [getDtmfText], written through [setDtmfText] (DialpadFragment#getDtmfText and #setDtmfText).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/DialpadFragment.java#getDtmfText
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/DialpadFragment.java#setDtmfText
 * not ported: createTtsSpannable (platform: the field reads digits, no spoken spans)
 * not ported: onDialerKeyDown, onDialerKeyUp (the activity's keys reach the same DtmfKeyListener's presenter)
 * not ported: getActivity, TODO, Log, LogUtil (the app logs nothing of a call)
 */
@Composable
private fun InCallKeypad(presenter: DialpadPresenter, getDtmfText: () -> String, setDtmfText: (String) -> Unit, onHide: () -> Unit) {
    var sending by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val dtmfSequence = remember(presenter) {
        DtmfSequence(
            android.os.Looper.getMainLooper(),
            sendDtmf = presenter::processDtmf,
            stopDtmf = presenter::stopDtmf,
            onPostDialChar = { state, next, length ->
                sending = if (state == DtmfSequence.PostDialState.STARTED) next to length else null
            }
        )
    }
    DisposableEffect(presenter) {
        val dialpadUi = object : DialpadPresenter.DialpadUi {
            override fun appendDigitsToField(digit: Char) {
                setDtmfText(getDtmfText() + digit)
            }
        }
        presenter.onUiReady(dialpadUi)
        onDispose {
            dtmfSequence.cancelPostDial()
            presenter.onUiUnready(dialpadUi)
        }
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
    // The factory's watcher reads the screen's current holders (a new call brings new ones).
    val readDtmfText by androidx.compose.runtime.rememberUpdatedState(getDtmfText)
    val writeDtmfText by androidx.compose.runtime.rememberUpdatedState(setDtmfText)
    val digitsStyle = MaterialTheme.typography.displaySmall
    val density = androidx.compose.ui.platform.LocalDensity.current
    val digitsTextSize = with(density) { digitsStyle.fontSize.toPx() }
    val digitsMinTextSize = with(density) { 24.sp.toPx() }
    val digitsTextColor = MaterialTheme.colorScheme.onSurface

    fun onCreateView(context: android.content.Context): com.yaz.dialer.feature.dialpad.DigitsEditText {
        val dtmfDialerField = com.yaz.dialer.feature.dialpad.DigitsEditText(context, digitsTextSize, digitsMinTextSize)
        dtmfDialerField.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        dtmfDialerField.setPadding(0, 0, 0, 0)
        dtmfDialerField.gravity = android.view.Gravity.CENTER
        dtmfDialerField.importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        dtmfDialerField.maxLines = 1
        dtmfDialerField.setHorizontallyScrolling(true)
        dtmfDialerField.isSingleLine = true
        dtmfDialerField.isCursorVisible = false
        dtmfDialerField.isFocusableInTouchMode = true
        dtmfDialerField.keyListener = DtmfKeyListener(presenter)
        // Long clickable, so Android's own toolbar offers Paste.
        dtmfDialerField.isLongClickable = true
        dtmfDialerField.isElegantTextHeight = false
        // onLongClick: the digits held show the cursor and return false, so the long press goes on to Android's own
        // toolbar, which offers Paste on an empty field only with a visible cursor.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onLongClick
        // not ported: onLongClick (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#InCallKeypad)
        dtmfDialerField.setOnLongClickListener { dtmfDialerField.isCursorVisible = true; false }
        // The field owns its text: getDtmfText reads it from the field; what the user's edit leaves in the view is
        // written back to the held state (setDtmfText), after each change as the model's watcher acts.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/DialpadFragment.java#getDtmfText
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/DialpadFragment.java#setDtmfText
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#L310-L330
        // not ported: getDtmfText, setDtmfText (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#InCallKeypad)
        dtmfDialerField.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                val shown = s.toString()
                if (shown != readDtmfText()) writeDtmfText(shown)
            }
        })
        dtmfDialerField.setOnReceiveContentListener(arrayOf("text/*")) { _, payload ->
            val clip = payload.clip
            val pasted = buildString {
                for (i in 0 until clip.itemCount) append(clip.getItemAt(i).coerceToText(context))
            }
            val tones = pasted.filter(DtmfSequence::isPostDialChar)
            if (tones.isNotEmpty()) dtmfSequence.sendTones(tones)
            null
        }
        return dtmfDialerField
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().padding(horizontal = PageGutter), contentAlignment = Alignment.Center) {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { onCreateView(it) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = LocalMinimumInteractiveComponentSize.current),
                update = { view ->
                    view.setTextColor(digitsTextColor.toArgb())
                    val dtmfText = getDtmfText()
                    if (view.text.toString() != dtmfText) {
                        view.setText(dtmfText)
                        view.setSelection(view.text.length)
                    }
                }
            )
            // dialpad_back: the close icon at the row's start; at its end for FlorisBoard's ImeUi side START (Settings'
            // Left-handed), the row mirrored.
            // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
            // not ported: OneHandedPanel, oneHandedModeScaleFactor and keyboardWeight (nothing is narrowed), the
            // portrait-only test, the Ltr provided around the row, SnyggBox, bottomOffset
            val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
            com.yaz.dialer.ui.component.BoldIconButton(
                onClick = onHide,
                modifier = Modifier.align(if (oneHandedMode == OneHandedMode.START) Alignment.CenterEnd else Alignment.CenterStart)
            ) {
                Icon(AppIcons.Close, contentDescription = "Hide")
            }
        }
        // The line under the field keeps its room, so the keys never move.
        Text(
            sending?.let { (next, length) -> "Sending $next of $length" } ?: " ",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(start = PageGutter, end = PageGutter, bottom = 12.dp)
        )
        // In a call the twelve keys take one container, the sheet's buttons' role: Material's filled tonal icon button
        // (requests.md point 90), read from IconButtonDefaults in the theme in place.
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButton.kt#FilledTonalIconButton
        GlassKeypad(
            onPress = { key -> onPressed(key, true) },
            onRelease = { onPressed(null, false) },
            colors = androidx.compose.material3.IconButtonDefaults.filledTonalIconButtonColors()
        )
    }
}

/** Hang up and cancel: the same deep glass as the incoming call's buttons, no halo around it; filled, a custom colour's accent under its onAccent. */
@Composable
private fun BigButton(icon: ImageVector, label: String, roles: ColorRoles, size: Dp = 80.dp, onClick: () -> Unit) {
    GlassCallButton(icon = icon, label = label, color = roles.accent, contentColor = roles.onAccent, size = size, onClick = onClick)
}

/**
 * Declining with a message, as LineageOS InCallUI's SmsBottomSheetFragment lays its options (onCreateView): one row
 * per reply, then one more, "Write your own" (newTextViewItem(null)), a row like the others; each row's tap is
 * AnswerFragment#smsSelected: a reply is sent at once, the last row opens the written reply
 * (CreateCustomSmsDialogFragment), once the keyguard is dismissed when the phone is locked, as it may cause
 * impersonation (b/137134588). The caller gets it as a text; Telecom sends it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answer/impl/SmsBottomSheetFragment.java#onCreateView
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answer/impl/AnswerFragment.java#smsSelected
 * not ported: onCreateView, KeyguardDismissCallback (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#Replies)
 * (onCreateView is Replies itself; the keyguard's callback is the object passed to requestDismissKeyguard below)
 * not ported: newTextViewItem's selectableItemBackground, blue_grey_100 and PopupMenu_Large (the rows are the call
 * sheet's ZoneSurface panes, its glass and its colour roles)
 * not ported: onAttach, onCreateDialog, getTheme (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallScreen)
 * (the rows are a panel of the call sheet, not a dialog of their own; Back closes them there)
 * not ported: LogUtil (the app logs nothing of a call)
 * not ported: textResponsesFragment, canRejectCallWithSms, rejectCall (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallScreen)
 * (the replies show only while the call rings; onSend rejects it with the text, CallStore's reply)
 * not ported: onDismissCancelled, onDismissError (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#Replies)
 * (the dialog stays closed; nothing logged)
 */
@Composable
internal fun Replies(replies: List<String>, onSend: (String) -> Unit, onBack: () -> Unit) {
    val haptics = rememberHaptics()
    val activity = LocalActivity.current
    var createCustomSmsDialogFragment by rememberSaveable { mutableStateOf(false) }

    fun showCustomSmsDialog() {
        createCustomSmsDialogFragment = true
    }

    fun smsSelected(text: String?) {
        if (text == null) {
            val keyguardManager = activity?.getSystemService(KeyguardManager::class.java)
            if (activity == null || keyguardManager?.isKeyguardLocked != true) {
                // not locked, showing dialog directly
                showCustomSmsDialog()
                return
            }

            // Show the custom reply dialog only after device is unlocked, as it may cause impersonation
            // see b/137134588
            keyguardManager.requestDismissKeyguard(
                activity,
                object : KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        showCustomSmsDialog()
                    }
                }
            )
            return
        }

        onSend(text)
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val items: List<String?> = replies + listOf(null)
        items.forEachIndexed { index, item ->
            Appear(order = index) {
                ZoneSurface(
                    shape = ShapeDefaults.ExtraLarge,
                    onClick = { smsSelected(item) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        item ?: "Write your own",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        QuietButton(onClick = {
            haptics.tick()
            onBack()
        }) { Text("Back") }
    }

    if (createCustomSmsDialogFragment) {
        CreateCustomSmsDialogFragment(
            customSmsCreated = { text ->
                createCustomSmsDialogFragment = false
                onSend(text)
            },
            customSmsDismissed = { createCustomSmsDialogFragment = false }
        )
    }
}

/**
 * The written reply, as LineageOS InCallUI's CreateCustomSmsDialogFragment#onCreateDialog: a dialog over the call (the
 * kit's ZoneAlertDialog), cancelable, one text field focused with the keyboard up as it opens
 * (SOFT_INPUT_STATE_ALWAYS_VISIBLE), its text kept across a recreation (ARG_ENTERED_TEXT); Send disabled while the
 * text is blank, then sending the trimmed text and closing; Cancel closing; the window shown over the lock screen.
 * The field inside a Large pane as CallSubjectDialog's, its padding inside the field so the whole pane takes the tap.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answer/impl/CreateCustomSmsDialogFragment.java#onCreateDialog
 * not ported: newInstance, onSaveInstanceState (rememberSaveable keeps the text), onDismiss and inCallUiLock (in
 * app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#Replies), CreateCustomSmsHolder (the two lambdas)
 * not ported: TextWatcher, beforeTextChanged, onTextChanged, afterTextChanged (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CreateCustomSmsDialogFragment)
 * (BasicTextField's onValueChange, the send button read from the text at each change)
 */
@Composable
private fun CreateCustomSmsDialogFragment(customSmsCreated: (String) -> Unit, customSmsDismissed: () -> Unit) {
    // ARG_ENTERED_TEXT: the text entered, saved and restored with the screen (rememberTextFieldState is saveable).
    val editText = androidx.compose.foundation.text.input.rememberTextFieldState()
    // afterTextChanged: sendButton enabled once the text holds more than spaces (disabled as the dialog shows).
    val sendButton = editText.text.toString().trim().isNotEmpty()
    val haptics = rememberHaptics()
    ZoneAlertDialog(
        // setCancelable(true), setOnCancelListener(dismiss)
        onDismissRequest = customSmsDismissed,
        title = { Text("Write your own", textAlign = TextAlign.Center) },
        text = {
            // customMessagePopup's window: the keyboard always shown, over the lock screen. FLAG_SHOW_WHEN_LOCKED is
            // deprecated for activities only (setShowWhenLocked); a dialog's window keeps the flag.
            val view = LocalView.current
            DisposableEffect(view) {
                val customMessagePopup = (view.parent as? DialogWindowProvider)?.window
                customMessagePopup?.setSoftInputMode(LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
                @Suppress("DEPRECATION")
                customMessagePopup?.addFlags(LayoutParams.FLAG_SHOW_WHEN_LOCKED)
                onDispose { }
            }
            // The field focused once the dialog's window is up (its first frame passed), the keyboard shown, as the
            // kit's DialogNameField does it.
            val focus = remember { FocusRequester() }
            val keyboard = LocalSoftwareKeyboardController.current
            LaunchedEffect(Unit) {
                withFrameNanos { }
                focus.requestFocus()
                keyboard?.show()
            }
            ZoneSurface(shape = ShapeDefaults.Large, modifier = Modifier.fillMaxWidth()) {
                BasicTextField(
                    state = editText,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    decorator = { field ->
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) { field() }
                    }
                )
            }
        },
        confirmButton = {
            BoldButton(filled = true, enabled = sendButton, onClick = {
                haptics.firm()
                customSmsCreated(editText.text.toString().trim())
            }) { Text("Send") }
        },
        dismissButton = { QuietButton(onClick = customSmsDismissed) { Text("Cancel") } }
    )
}

/**
 * The mark of a call over the messaging app's end-to-end encrypted line. With our SMS there ([onShowKeys]), a capsule
 * that shows the chat's keys, as the number page's PersonBadge with its semantics (a button to TalkBack, "Show keys");
 * without it plain text, no zone, as it does nothing.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/NumberScreen.kt#NumberScreen
 * not ported: NumberScreen (only its PersonBadge call with Modifier.semantics comes here)
 */
@Composable
private fun EncryptedChip(style: TextStyle, onShowKeys: (() -> Unit)? = null) {
    if (onShowKeys != null) {
        PersonBadge(
            AppIcons.Lock,
            "End-to-end encrypted",
            modifier = Modifier.semantics {
                onClick(label = "Show keys") {
                    onShowKeys()
                    true
                }
            },
            onClick = onShowKeys
        )
        return
    }
    // In the top row's words; they wrap between words.
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(AppIcons.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text("End-to-end encrypted", style = style, modifier = Modifier.weight(1f, fill = false))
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
