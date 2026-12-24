package com.yaz.dialer.feature.main

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.updateTransition
import androidx.compose.ui.layout.layout
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.wrapContentWidth
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.component.TopActionSize
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import com.yaz.dialer.ui.component.WholeText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.yaz.dialer.feature.call.ReturnToCallPill
import com.yaz.dialer.feature.call.TopAppBarMeasurePolicy
import com.yaz.dialer.feature.call.islandSmall
import com.yaz.dialer.feature.call.ongoingCall
import com.yaz.dialer.navigation.LocalReadableInset
import com.yaz.dialer.ui.component.FloatingAction
import com.yaz.dialer.ui.component.FloatingTop
import com.yaz.dialer.ui.component.ProvideBounce
import androidx.compose.runtime.Immutable
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import com.yaz.dialer.ui.component.LocalFrameScroll
import androidx.compose.foundation.layout.BoxScope
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.LocalGlassBackdrop
import com.yaz.dialer.ui.glass.glassSource
import com.yaz.dialer.ui.glass.rememberGlassBackdrop
import com.yaz.dialer.ui.icon.AppIcons

/**
 * Where a tab hands its content's scroll state up, to DialerApp, which gives the dock the same vertical drag as the
 * tab's header (state hoisted through a provided callback, as FloatingFrame's LocalFrameScroll hands its drag down).
 * Source: Material Components' HeaderBehavior, a drag on a bar scrolls the content
 * (https://github.com/material-components/material-components-android/blob/master/lib/java/com/google/android/material/appbar/HeaderBehavior.java).
 * not ported: onInterceptTouchEvent, onTouchEvent, canDragView, ensureVelocityTracker, fling, onFlingFinished (HeaderBehavior's View touch handling; Compose's Modifier.scrollable on the header does the drag and the fling)
 * not ported: scroll, scrollRangeForDragFling, getMaxDragOffset, maxDragOffset, setHeaderTopBottomOffset, headerTopBottomOffset, getTopBottomOffsetForScrollingSibling, topBottomOffsetForScrollingSibling (View offsets; Compose scrolls the content's own state)
 */
val LocalTabScroll = staticCompositionLocalOf<((ScrollableState) -> Unit)?> { null }

/**
 * How far above the bottom edge every tab's content ends: clear of what floats at the bottom of the tabs (the dock and
 * the dialpad button resting over it), given by MainTabs where it places them, as Material's Scaffold gives its body
 * the bottom padding of what it lays out at the bottom (ScaffoldLayout's contentPadding, bottom).
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Scaffold.kt#ScaffoldLayout
 * not ported: ScaffoldLayout (TabFrameLayout below is its port; this is only the bottom it is given)
 */
val LocalListEnd = staticCompositionLocalOf { 0.dp }

/**
 * What every tab of the main screen shares. The tab's content takes the
 * whole screen, top to bottom; the tab's name, the way to Settings and the
 * tab's own [controls] (search, filters) float over it in glass, as the dock
 * does at the bottom. The content is given the header's height in the same
 * layout pass as the header is measured (TabFrameLayout), so no frame ever
 * draws a row under the header.
 */
@Composable
fun TabFrame(
    title: String,
    onOpenSettings: () -> Unit,
    controls: (@Composable () -> Unit)? = null,
    /** The content's own scroll state: a drag on the header scrolls it (FloatingFrame's `scroll`). */
    scroll: ScrollableState? = null,
    /** Whether [controls] are shown; closed, the magnifier ([onSearch]) stands beside Settings in their place. */
    searchOpen: Boolean = true,
    onSearch: (() -> Unit)? = null,
    /** Told of each touch down on the content, never consuming it (NewSearchFragment's onTouch); null: nothing told. */
    onListTouch: (() -> Unit)? = null,
    /** The pages on screen, each with its own list's state, read when drawing the top fade; null: one span, [scroll]. */
    fadeSpans: (() -> List<FadeSpan>)? = null,
    /** Whether a tab's action mode lives: its [actionModeBar] then takes the controls' row, the magnifier away. */
    actionMode: Boolean = false,
    actionModeBar: (@Composable () -> Unit)? = null,
    /** What floats over the content in glass (Recents' Undo bar, the post call prompt), given the content's padding. */
    overlay: @Composable BoxScope.(PaddingValues) -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    val handUp = LocalTabScroll.current
    LaunchedEffect(scroll) { if (scroll != null) handUp?.invoke(scroll) }
    // The magnifier while the search is closed, beside Settings in the top bar's trailing slot, wrapped in a Row as a top
    // app bar's actionsRow (Arrangement.End: Settings at the edge, the magnifier toward the title). Left-handed the kit lays
    // the slot at the start, so the row turns to Arrangement.Start with Settings first, still at the edge. The slot is one
    // action wide: the row overflows it toward the title (wrapContentWidth unbounded), and the title keeps that room on
    // both sides so it stays centred and clear.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AppBar.kt#SingleRowTopAppBar
    // not ported: the rest of SingleRowTopAppBar, its colours, scroll behaviour, drag and title layout (in ui/component/FloatingPane.kt#FloatingTop)
    val leftHanded = LocalLeftHanded.current
    // The action mode hides the search, as the model's showMultiSelectRemoveView hides its toolbar.
    val magnifier = onSearch != null && !searchOpen && !actionMode
    val actionsRoom = if (magnifier) TopActionSize + ActionsSpacing else 0.dp
    val actionsRow: @Composable () -> Unit = {
        Row(
            modifier = Modifier.wrapContentWidth(align = if (leftHanded) Alignment.Start else Alignment.End, unbounded = true),
            horizontalArrangement = Arrangement.spacedBy(ActionsSpacing, if (leftHanded) Alignment.Start else Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leftHanded) FloatingAction(AppIcons.Settings, "Settings", onOpenSettings)
            if (magnifier) FloatingAction(AppIcons.Search, "Search", onSearch)
            if (!leftHanded) FloatingAction(AppIcons.Settings, "Settings", onOpenSettings)
        }
    }
    // The lists end above the keyboard: their bottom is at least the keyboard's height, WindowInsets.ime as imePadding pads
    // by it (its imeLambda), so the last result scrolls up above the keyboard; with no keyboard the list's end stays
    // LocalListEnd. The activity is edge to edge with adjustResize, so the insets reach Compose.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation-layout/src/androidMain/kotlin/androidx/compose/foundation/layout/WindowInsetsPadding.android.kt#imePadding
    // not ported: imePadding's windowInsetsPadding and debugInspectorInfo (platform: the padding goes to the lists' content padding)
    val ime = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    // The controls' row has three states (0 none, 1 the search, 2 the action mode), a tab's action mode taking the row
    // while it lives (the model's ActionMode over its toolbar), the search back once its bar has left.
    val shownControls = when {
        actionMode && actionModeBar != null -> 2
        searchOpen && controls != null -> 1
        else -> 0
    }
    // Held here so the content's padding knows when the row holds the action mode's bar: from the frame it is asked for
    // until its leaving has ended, the fade and the size both.
    val controlsTransition = updateTransition(shownControls, label = "search")
    val controlsRow = remember { ControlsRowHeights() }
    TabFrameLayout(
        // The action mode's bar lies over what it hides, as the model's ActionMode over its toolbar, and the lists do not
        // move: while the row holds it, the content's top is the header without that row, plus the search's row when the
        // search is open under the action mode. The header's own height, and so its top fade, stays whole.
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/main/TabFrame.kt#TabFrameLayout
        contentTop = { header ->
            if (controlsTransition.currentState == 2 || controlsTransition.targetState == 2) {
                header - controlsRow.row + if (searchOpen && controls != null) controlsRow.search else 0
            } else header
        },
        scroll = scroll,
        bottom = maxOf(LocalListEnd.current, ime),
        onListTouch = onListTouch,
        fadeSpans = fadeSpans,
        overlay = overlay,
        top = {
            // While a call goes on, the way back to it takes the name's place.
            val call = ongoingCall()
            // The row keeps one height whether it shows the name or the island: the name's place is measured at the
            // island's small height in both states (islandSmall, CallIsland.kt), and the swap is a fade on the theme's
            // default effects spec, nothing scaled. The island opened (held, 140 dp) draws below the row without moving
            // it or the lists: laid out inside the row's measured height, unbounded and aligned at the top, so it
            // overflows downward over the search and the content, drawn above both (zIndex here, and TabFrameLayout
            // places the header over the content).
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation-layout/src/commonMain/kotlin/androidx/compose/foundation/layout/Size.kt#wrapContentHeight
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
            // not ported: wrapContentHeight (foundation-layout's own, called as it is), expressive (the theme's MotionScheme.expressive(), Theme.kt)
            val motionScheme = MaterialTheme.motionScheme
            // The settings action in FloatingTop's trailing slot: the kit lays it at the start for Settings' Left-handed
            // (LocalLeftHanded, FloatingPane.kt's FloatingTop).
            FloatingTop(
                title = title,
                modifier = Modifier.zIndex(1f),
                trailing = actionsRow,
                center = {
                    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        val small = islandSmall(maxWidth)
                        // fixed size: the island's small height, taller than the name's one line at every font scale
                        // (two of its lines and their room), so the row never changes height
                        Box(Modifier.fillMaxWidth().height(small.height), contentAlignment = Alignment.Center) {
                            AnimatedContent(
                                targetState = call != null,
                                transitionSpec = {
                                    fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.defaultEffectsSpec()) using null
                                },
                                contentAlignment = Alignment.Center,
                                label = "top"
                            ) { inCall ->
                                var last by remember { mutableStateOf(call) }
                                call?.let { last = it }
                                val shown = last
                                // The name does nothing: plain centred text, the same as FloatingTop's own title
                                // (ui/component/FloatingPane.kt), no zone. Only the way back to the call is a tap target.
                                if (inCall && shown != null) {
                                    // The island as Material's centred bar lays its title (TopAppBarLayout's measure
                                    // policy and placeTopAppBar): measured in the bar's width less the navigation icon's
                                    // and the actions' real room, centred in the whole bar, then moved off the side it
                                    // would overlap. The bar is FloatingTop's row inside its gutters: this slot and, on
                                    // each side, an action's slot and FloatingTop's 12 dp gap. The tabs have no
                                    // navigation icon, so that empty slot is free room; the actions take their slot,
                                    // the magnifier's room and the gap. Left-handed the actions stand at the start
                                    // (FloatingTop lays its trailing slot there). Placed relative, as the source.
                                    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AppBar.kt#TopAppBarLayout
                                    // not ported: TopAppBarLayout's navigationIcon and actionIcons boxes, title colours,
                                    // titleAlpha, subtitle, hideTitleSemantics (platform: FloatingTop draws the actions),
                                    // titleBaseline, titleVerticalArrangement, titleBottomPadding, scrolledOffset (platform:
                                    // the island hangs from the row's top), TopAppBarTitleInset (platform: the gutter is
                                    // outside the bar), the intrinsic measurements (platform: no intrinsic caller here)
                                    Layout(
                                        content = {
                                            Box(Modifier.fillMaxHeight().wrapContentHeight(align = Alignment.Top, unbounded = true), contentAlignment = Alignment.TopCenter) {
                                                ReturnToCallPill(shown)
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    ) { measurables, constraints ->
                                        // One arithmetic with the call screen's fold: CallIsland.kt's TopAppBarMeasurePolicy.
                                        val bar = TopAppBarMeasurePolicy(constraints.maxWidth, actionsRoom, leftHanded, this)
                                        val titlePlaceable = measurables.first().measure(constraints.copy(minWidth = 0, maxWidth = bar.maxTitleWidth))
                                        layout(constraints.maxWidth, constraints.maxHeight) {
                                            val titleX = bar.placeTopAppBar(titlePlaceable.width)
                                            titlePlaceable.placeRelative(titleX - bar.slotSide, 0)
                                        }
                                    }
                                } else Box(Modifier.fillMaxWidth().padding(horizontal = actionsRoom), contentAlignment = Alignment.Center) { WholeText(
                                    // FloatingTop's title: headlineSmall in bold, the accent, wrapped whole (WholeText),
                                    // centred, the screen's heading.
                                    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/FloatingPane.kt#FloatingTop
                                    // FloatingTop's row and action slots are FloatingTop itself, called above.
                                    // not ported: LocalTitleCollapse (in app/src/main/java/com/yaz/dialer/ui/component/FloatingPane.kt#FloatingTop)
                                    title,
                                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                    color = LocalGlass.current?.headingTint ?: MaterialTheme.colorScheme.primary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.semantics { heading() }
                                ) }
                            }
                        }
                    }
                }
            )
            // The controls' row appears and leaves as SMS's ListTopRow swaps its two states: a fade on the theme's default
            // effects spec, the size on its default spatial spec, so the lists under it glide instead of jumping.
            // https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/main/java/com/yaz/sms/feature/conversations/ConversationsScreen.kt#ListTopRow
            // not ported: ListTopRow's capsule state and its rowHeight (point 94: closed, the tabs show no row at all),
            // AppBarWithSearch (platform: the magnifier stands in FloatingTop's slot instead)
            // The row's three states (shownControls above) swap by the same fade; its height and the search's are noted
            // as they are measured, before the content's padding is set.
            if (controls != null || actionModeBar != null) controlsTransition.AnimatedContent(
                modifier = Modifier.layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    controlsRow.row = placeable.height
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                },
                transitionSpec = {
                    (fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.defaultEffectsSpec()))
                        .using(SizeTransform { _, _ -> motionScheme.defaultSpatialSpec() })
                },
                contentAlignment = Alignment.Center
            ) { isVisible ->
                when (isVisible) {
                    2 -> actionModeBar?.invoke()
                    1 -> Box(Modifier.layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        controlsRow.search = placeable.height
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    }) { controls?.invoke() }
                    else -> Box(Modifier.fillMaxWidth())
                }
            }
        }
    ) { padding ->
        // The content takes the whole width, as SMS's TabFrame (feature/main/TabFrame.kt): Recents' grid of
        // cards fills a wide window; the screens that want a readable column apply LocalReadableInset themselves.
        Box(Modifier.fillMaxSize()) { content(padding) }
    }
}

/**
 * The kit's FloatingFrame for the tabs, laid out as Material 3's Scaffold lays out its top bar and body: the header is
 * subcomposed and measured first, the content's padding is set from its height, and only then is the content
 * subcomposed and measured, all in one layout pass. FloatingFrame learns the header's height with onSizeChanged, after
 * its content was already measured with a top of 0, so a list that has its rows at the first composition drew them
 * under the header for a frame (and in that frame's picture).
 * Ported from ScaffoldLayout of
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Scaffold.kt#ScaffoldLayout
 * and from FloatingFrame (its soft top edge, the content recorded for the glass, the header's drag scrolling the
 * content, the bounce) of
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/FloatingPane.kt#FloatingFrame
 * The header and the body are lambdas made in composition and handed to subcompose, never written inside the measure
 * block (androidx's ComposableLambdaInMeasurePolicy lint, as ScaffoldLayout passes topBar and content).
 * not ported: ScaffoldLayout (kept under another name: TabFrameLayout below is its port, with FloatingFrame's glass)
 * not ported: FloatingFrame (the kit keeps it for every other page; this is its port for the tabs, its own fix reported to Modules)
 * not ported: snackbar, fab, FabPlacement, FabSpacing, bottomBar, contentWindowInsets (ScaffoldLayout's; the dock and the dialpad button float over the tabs in MainTabs, the header holds the status bar itself)
 * not ported: largeTitle, rememberTitleCollapse, HeaderPadding, LargeTitleBlock (platform: the tabs have no large title), reverseLayout (platform: no tab is laid out from the bottom), softEdge (platform: every tab fades under its header)
 * The [overlay] as FloatingFrame lays its own (point 122): subcomposed last, in a box of the frame's size, the recorded
 * backdrop and the header's drag provided, placed over the header and the content; here it is given the content's
 * padding, whose bottom follows the keyboard and what floats at the tabs' bottom.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/FloatingPane.kt#FloatingFrame
 * not ported: FloatingFrame (in app/src/main/java/com/yaz/dialer/ui/component/FloatingPane.kt#FloatingFrame), scrolledConnection and onPostScroll (point 103), rememberTitleCollapse (in app/src/main/java/com/yaz/dialer/ui/component/FloatingPane.kt#rememberTitleCollapse)
 */
@Composable
private fun TabFrameLayout(
    bottom: Dp,
    /** The content's top padding in px, from the header's measured height (the action mode's row left out). */
    contentTop: (header: Int) -> Int,
    top: @Composable ColumnScope.() -> Unit,
    scroll: ScrollableState? = null,
    onListTouch: (() -> Unit)? = null,
    fadeSpans: (() -> List<FadeSpan>)? = null,
    overlay: @Composable BoxScope.(PaddingValues) -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    val density = LocalDensity.current
    val look = LocalGlass.current
    val backdrop = rememberGlassBackdrop()
    // The header's own height, written while it is measured, read when drawing the soft edge.
    val headerState = remember { mutableStateOf(0.dp) }
    val headerNow: () -> Dp = { headerState.value }
    // Create the backing value for the content padding. These values will be updated during measurement, but before
    // subcomposing the body content. Remembering and updating a single PaddingValues avoids needing to recompose when
    // the values change (ScaffoldLayout's own words).
    val contentPadding = remember {
        object : PaddingValues {
            var paddingHolder by mutableStateOf(PaddingValues(0.dp))

            override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
                paddingHolder.calculateLeftPadding(layoutDirection)

            override fun calculateTopPadding(): Dp = paddingHolder.calculateTopPadding()

            override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
                paddingHolder.calculateRightPadding(layoutDirection)

            override fun calculateBottomPadding(): Dp = paddingHolder.calculateBottomPadding()
        }
    }
    // The fade's strength read when drawing from the list the frame covers now, its own state ([scroll], the current
    // tab's), as softTopEdge takes its strength from the list under it: a tab at rest shows no fade whatever another tab
    // scrolled, and a list a query shortens back to its top loses it (topFadingEdgeStrength below).
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/FloatingPane.kt#softTopEdge
    // not ported: FloatingFrame's scrolledConnection and its sum (point 103: one sum served the three tabs)
    val edgeStrength: (ScrollableState?) -> Float = { state ->
        val fade = with(density) { headerNow().toPx() }
        topFadingEdgeStrength(state, fade)
    }
    // NewSearchFragment's onTouch, the list's touch listener: a touch down anywhere on the content tells onListTouch, never
    // consumed (it returns false), so the list still scrolls and a row still takes its tap; seen on the Initial pass, before
    // the rows, as the dialpad's Suggestions sees it.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/NewSearchFragment.java#onTouch
    // not ported: performClick on ACTION_UP (platform: Compose rows click on their own up)
    val currentOnListTouch by rememberUpdatedState(onListTouch)
    val onTouch: Modifier = if (onListTouch != null) {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.any { it.changedToDownIgnoreConsumed() }) {
                    currentOnListTouch?.invoke()
                }
            }
        }
    } else Modifier
    // A drag on the header drives the content's own state, as a drag on the content does (Scrollable.kt's
    // ScrollableDefaults.reverseDirection and flingBehavior, as FloatingFrame's dragScroll).
    val dragScroll: Modifier = if (scroll != null) {
        val fling = ScrollableDefaults.flingBehavior()
        Modifier.scrollable(
            state = scroll,
            orientation = Orientation.Vertical,
            overscrollEffect = null,
            bringIntoViewSpec = PinnedHeaderSpec,
            reverseDirection = ScrollableDefaults.reverseDirection(LocalLayoutDirection.current, Orientation.Vertical, false),
            flingBehavior = fling
        )
    } else Modifier
    val readableInset = LocalReadableInset.current

    val topBar: @Composable () -> Unit = {
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop.takeIf { look != null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = readableInset).then(dragScroll)) {
                // The content runs under the status bar, the panes start below it.
                Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
                top()
            }
        }
    }
    val body: @Composable () -> Unit = {
        // The fade is outside glassSource: the backdrop records the content whole.
        Box(
            Modifier.fillMaxSize()
                .then(onTouch)
                .softTopEdges(headerNow, edgeStrength, fadeSpans, scroll)
                .then(if (look != null) Modifier.glassSource(backdrop, look) else Modifier)
        ) {
            ProvideBounce { content(contentPadding) }
        }
    }
    // What else floats over the content in glass; in a box of the frame's size, so its pieces align in it as they did
    // in the frame's own Box.
    val glassBackdrop = backdrop.takeIf { look != null }
    val floating: @Composable () -> Unit = {
        CompositionLocalProvider(LocalGlassBackdrop provides glassBackdrop, LocalFrameScroll provides dragScroll) {
            Box(Modifier.fillMaxSize()) { overlay(contentPadding) }
        }
    }

    SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
        val layoutWidth = constraints.maxWidth
        val layoutHeight = constraints.maxHeight
        val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)

        val topBarPlaceables = subcompose(TabFrameContent.TopBar, topBar).map { it.measure(looseConstraints) }
        val topBarHeight = topBarPlaceables.maxOfOrNull { it.height } ?: 0

        // Update the backing state for the content padding before subcomposing the body.
        headerState.value = topBarHeight.toDp()
        contentPadding.paddingHolder = PaddingValues(top = contentTop(topBarHeight).toDp(), bottom = bottom)

        val bodyContentPlaceables = subcompose(TabFrameContent.MainContent, body).map { it.measure(looseConstraints) }
        val overlayPlaceables = subcompose(TabFrameContent.Overlay, floating).map { it.measure(looseConstraints) }

        layout(layoutWidth, layoutHeight) {
            // Placed to keep the keyboard focus order (header first) and drawn by zIndex, the header over the content,
            // the overlay over both.
            topBarPlaceables.forEach { it.place(0, 0, zIndex = TopBarZIndex) }
            bodyContentPlaceables.forEach { it.place(0, 0, zIndex = ContentZIndex) }
            overlayPlaceables.forEach { it.place(0, 0, zIndex = OverlayZIndex) }
        }
    }
}

/**
 * A header's children are pinned, never the list's content: when one takes focus, the scrollable that carries the
 * header's drag must not scroll the list to bring it into view (ContentInViewNode#bringChildIntoView asks the spec).
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/gestures/BringIntoViewSpec.kt#BringIntoViewSpec
 * not ported: scrollAnimationSpec (platform: deprecated by androidx, no longer supported)
 * not ported: defaultCalculateScrollDistance, DefaultBringIntoViewSpec (platform: internal to androidx, ours asks no scroll)
 */
private val PinnedHeaderSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/**
 * The controls' row's measured height and the search's in it, in px, written and read in the frame's measure pass, as
 * TabFrameLayout writes the header's height before the content is subcomposed.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/main/TabFrame.kt#TabFrameLayout
 * not ported: TabFrameLayout (in app/src/main/java/com/yaz/dialer/feature/main/TabFrame.kt#TabFrameLayout)
 * not ported: calculateLeftPadding, calculateTopPadding, calculateRightPadding, calculateBottomPadding, edgeStrength, headerNow (in app/src/main/java/com/yaz/dialer/feature/main/TabFrame.kt#TabFrameLayout)
 */
private class ControlsRowHeights {
    var row = 0
    var search = 0
}

/** One page on screen for the top fade: its [left] and [right] edge in px of the frame, and its list's [scroll] state. */
@Immutable
class FadeSpan(val left: Float, val right: Float, val scroll: ScrollableState?)

/** What the last draw of [softTopEdges] used, for the tests: each span's left, right and strength. */
internal object FadeProbe {
    var drawn: List<Triple<Float, Float, Float>> = emptyList()
}

/**
 * softTopEdge drawn once per span: the same offscreen layer, the same DstIn vertical gradient down to the header's
 * [height], whole again 16 dp below it, but one rect per span of the width, each with its own [strength] (its page's
 * list), so two pages on screen fade apart. No [spans] given: one span, the whole width, [scroll]'s.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/FloatingPane.kt#softTopEdge
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/pager/PagerLayoutInfo.kt#visiblePagesInfo
 */
internal fun Modifier.softTopEdges(
    height: () -> Dp,
    strength: (ScrollableState?) -> Float,
    spans: (() -> List<FadeSpan>)?,
    scroll: ScrollableState?
): Modifier =
    this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            val shown = spans?.invoke() ?: listOf(FadeSpan(0f, size.width, scroll))
            val end = height().toPx()
            FadeProbe.drawn = shown.map { Triple(it.left, it.right, strength(it.scroll)) }
            shown.forEach { span ->
                val s = strength(span.scroll)
                if (s <= 0f) return@forEach
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 1f - s),
                        1f to Color.Black,
                        startY = end,
                        endY = end + 16.dp.toPx()
                    ),
                    topLeft = Offset(span.left, 0f),
                    size = Size(span.right - span.left, size.height),
                    blendMode = BlendMode.DstIn
                )
            }
        }

/**
 * How strong the top fade is over [scroll], 0 to 1: ScrollView's getTopFadingEdgeStrength, its steps kept, the scroll
 * read from the list's own state: nothing to fade (no list) 0; scrolled less than the fade's [length] the scroll over the
 * length; else 1. A lazy list past its first item has scrolled at least that item, counted as past the length, as
 * AbsListView's own strength is 1 once its first position is not the first item.
 * https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/core/java/android/widget/ScrollView.java#getTopFadingEdgeStrength
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/FloatingPane.kt#softTopEdge
 * not ported: getVerticalFadingEdgeLength (platform: the length is the header's height, as softTopEdge fades down to it)
 */
internal fun topFadingEdgeStrength(scroll: ScrollableState?, length: Float): Float {
    if (scroll == null || length <= 0f) {
        return 0.0f
    }
    val scrollY: Float = when (scroll) {
        is ScrollState -> scroll.value.toFloat()
        is LazyListState -> if (scroll.firstVisibleItemIndex > 0) length else scroll.firstVisibleItemScrollOffset.toFloat()
        is LazyGridState -> if (scroll.firstVisibleItemIndex > 0) length else scroll.firstVisibleItemScrollOffset.toFloat()
        // A state that gives no offset: under the top or not.
        else -> if (scroll.canScrollBackward) length else 0f
    }
    if (scrollY < length) {
        return scrollY / length
    }
    return 1.0f
}

// The gap between the two round actions of the top bar's trailing slot (also read by CallIsland.kt's tabsIslandRoom).
internal val ActionsSpacing = 8.dp

// FloatingTop's gap between each action slot and its centre slot (its centre Box's horizontal padding).
internal val TitleGap = 12.dp

// Z-indices for the different parts of the frame, as ScaffoldLayout's.
private const val ContentZIndex = 0f
private const val TopBarZIndex = 1f
private const val OverlayZIndex = 2f

private enum class TabFrameContent {
    TopBar,
    MainContent,
    Overlay,
}
