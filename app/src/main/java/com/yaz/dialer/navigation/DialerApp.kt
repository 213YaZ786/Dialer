package com.yaz.dialer.navigation

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.KeyframesSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.border
import androidx.compose.material3.Text
import com.yaz.dialer.ui.glass.glassZone
import kotlinx.coroutines.delay
import androidx.compose.animation.fadeIn
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.glass.glassFloating
import com.yaz.dialer.feature.dialpad.DialpadScreen
import com.yaz.dialer.feature.call.ReturnToCall
import androidx.compose.foundation.layout.statusBarsPadding
import com.yaz.dialer.core.dial.DialRequests
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import android.text.TextUtils
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.feature.main.WelcomeScreen
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ShapeDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.yaz.dialer.BuildConfig
import com.yaz.dialer.ui.component.OneHandedMode
import com.yaz.dialer.ui.component.SIGN_CONTRAST
import com.yaz.dialer.ui.component.readableOver
import com.yaz.dialer.ui.component.washedGround
import com.yaz.dialer.data.settings.SettingsStore
import com.yaz.dialer.feature.contacts.ContactsScreen
import com.yaz.dialer.feature.favorites.FavoritesScreen
import com.yaz.dialer.feature.recents.NumberScreen
import com.yaz.dialer.feature.recents.RecentsScreen
import com.yaz.dialer.core.calllog.CallKind
import com.yaz.dialer.data.contacts.PhoneBook
import com.yaz.dialer.feature.main.FadeSpan
import com.yaz.dialer.feature.main.TabFrame
import com.yaz.dialer.ui.component.SearchPill
import com.yaz.dialer.ui.component.PageGutter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import com.yaz.dialer.data.calllog.CallHistory
import android.net.Uri
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.yaz.dialer.feature.settings.SettingsScreen
import com.yaz.dialer.ui.component.DockClearance
import com.yaz.dialer.ui.component.DockItem
import com.yaz.dialer.ui.component.FloatingDock
import com.yaz.dialer.feature.main.LocalListEnd
import com.yaz.dialer.ui.component.LocalFrameScroll
import com.yaz.dialer.feature.main.LocalTabScroll
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.navigation.compose.currentBackStackEntryAsState
import com.yaz.dialer.ui.component.SideDockClearance
import com.yaz.dialer.ui.component.StartRevealOverlay
import com.yaz.dialer.ui.component.StartRevealState
import com.yaz.dialer.ui.component.startRevealHole
import com.yaz.dialer.ui.component.UpdatePrompt
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.LocalGlassBackdrop
import com.yaz.dialer.ui.glass.glassSource
import com.yaz.dialer.ui.glass.rememberGlassBackdrop
import com.yaz.dialer.ui.component.LocalLeftHanded
import androidx.compose.foundation.layout.BoxScope
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yaz.dialer.feature.recents.LocalUndoShown
import com.yaz.dialer.feature.recents.CallLogActionBar
import com.yaz.dialer.feature.recents.CallLogActionMode
import com.yaz.dialer.feature.recents.UndoBar
import com.yaz.dialer.feature.recents.markMissedCallsAsReadAndRemoveNotifications
import com.yaz.dialer.feature.recents.rememberUndoDelete
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.util.concurrent.TimeUnit
import android.app.KeyguardManager
import androidx.compose.ui.platform.LocalContext
import com.yaz.dialer.feature.recents.UndoOffer
import com.yaz.dialer.feature.recents.UndoPane
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * [clearTaskOnLaunch] counts the starts from the launcher's icon (MainActivity's onNewIntent): at each one the inner
 * pages are popped back to the tabs, as the model's MainActivity, clearTaskOnLaunch, comes back as its root alone.
 * Navigation's popBackStack to a destination drops every page above it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/AndroidManifest.xml#MainActivity
 * not ported: directBootAware, LaunchTheme and the model's intent filters (point 89)
 */
@Composable
fun DialerApp(clearTaskOnLaunch: Int = 0) {
    val navController = rememberNavController()
    LaunchedEffect(clearTaskOnLaunch) {
        if (clearTaskOnLaunch > 0) navController.popBackStack(Routes.MAIN, inclusive = false)
    }
    // The only owner of the window insets: screens below draw under the bars
    // and take them as padding themselves. Transparent, because the page's
    // ground with its ambient light is painted once under the whole app.
    // The scaffold's padding stays unused: the insets are only the screens' own, and using it would move every page.
    @Suppress("UnusedMaterial3ScaffoldPaddingParameter")
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) { _ ->
        DialerNavHost(navController)
    }
    // Above every route: wherever the emergency call was placed from.
    NoCallScreenNotice()
}

@Composable
private fun DialerNavHost(navController: NavHostController) {
    // A number's page asked by another app: leaving it (Back or its back button) pops it and moves the task back, so
    // the user is in that app again, as the dialpad does with DialRequests.fromOutside. Opened from inside: unchanged.
    // Source: AOSP Dialer's CallDetailsActivity is a plain activity, Back returns to whoever opened it
    // (https://android.googlesource.com/platform/packages/apps/Dialer/+/refs/heads/main/java/com/android/dialer/calldetails/AndroidManifest.xml).
    var numberFromOutside by rememberSaveable { mutableStateOf(false) }
    val activity = androidx.activity.compose.LocalActivity.current
    fun leaveNumber() {
        navController.popBackStack()
        if (numberFromOutside) {
            numberFromOutside = false
            activity?.moveTaskToBack(true)
        }
    }
    // Another app asks for a number's page while the user is on a page of ours (a number's page, Settings): MainTabs
    // only hears it on the tabs, so it is taken here and replaces what was open, never stacked over it. popUpTo is
    // Navigation's own way to drop pages up to a destination
    // (https://developer.android.com/guide/navigation/backstack#pop).
    val dial: DialRequests = koinInject()
    val numberPage by dial.numberPage.collectAsState()
    val onTabs = navController.currentBackStackEntryAsState().value?.destination?.route == Routes.MAIN
    LaunchedEffect(numberPage, onTabs) {
        val number = numberPage ?: return@LaunchedEffect
        if (onTabs) return@LaunchedEffect
        dial.numberShown()
        numberFromOutside = dial.numberFromOutside
        navController.navigate(Routes.number(number)) { popUpTo(Routes.MAIN) }
    }
    // The theme's expressive springs (Suite U19): the scale on its spatial spec, the fades on its effects spec.
    val motion = MaterialTheme.motionScheme
    NavHost(
        navController = navController,
        startDestination = Routes.MAIN,
        // Opening scales up from slightly small, going back scales down, the
        // same motion as the other apps. MaterialFadeThrough's start scale.
        // https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/transition/MaterialFadeThrough.java#L33
        enterTransition = {
            scaleIn(initialScale = 0.92f, animationSpec = motion.defaultSpatialSpec()) + fadeIn(animationSpec = motion.defaultEffectsSpec())
        },
        exitTransition = { fadeOut(animationSpec = motion.defaultEffectsSpec()) },
        popEnterTransition = { fadeIn(animationSpec = motion.defaultEffectsSpec()) },
        popExitTransition = {
            scaleOut(targetScale = 0.92f, animationSpec = motion.defaultSpatialSpec()) + fadeOut(animationSpec = motion.defaultEffectsSpec())
        },
        modifier = Modifier.fillMaxSize()
    ) {
        composable(Routes.MAIN) {
            MainTabs(
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenNumber = { number ->
                    numberFromOutside = false
                    navController.navigate(Routes.number(number))
                },
                onShowNumber = { number, outside ->
                    numberFromOutside = outside
                    navController.navigate(Routes.number(number))
                }
            )
        }
        composable(
            Routes.NUMBER,
            arguments = listOf(navArgument("n") { type = NavType.StringType; defaultValue = "" })
        ) { entry ->
            NumberScreen(
                number = entry.arguments?.getString("n").orEmpty(),
                onBack = { leaveNumber() },
                // The dialpad in front with the number, as LineageOS's call details start the dialer on ACTION_DIAL
                // (CallDetailsFooterViewHolder.onClick): the page is popped back to the tabs, which open the dialpad
                // with it, without moving the task back, so a page another app opened never leaves the dialpad behind
                // that app. The dialpad then counts as that app's own dial request: closing it gives the screen back.
                // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calldetails/CallDetailsFooterViewHolder.java#onClick
                // not ported: onClick (NumberScreen's tiles hold the actions; here the dialpad's way in)
                onDial = { number ->
                    dial.open(number, outside = numberFromOutside)
                    numberFromOutside = false
                    navController.popBackStack()
                }
            )
        }
        composable(Routes.SETTINGS) {
            ReadableScroll {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenHelplines = { navController.navigate(Routes.HELPLINES) },
                    onOpenCallStats = { navController.navigate(Routes.CALL_STATS) }
                )
            }
        }
        // The helplines of the SIM's country, opened from Settings. Leaving pops this page only (popBackStack of its own
        // route, which does nothing once it is gone, so a pause during its exit never pops Settings too). A call that
        // cannot be placed waits in the dialpad, in front: the pages are popped back to the tabs, as onDial above.
        // https://developer.android.com/guide/navigation/backstack#pop
        composable(Routes.HELPLINES) {
            com.yaz.dialer.feature.helplines.HelplinesRoute(
                onLeave = { navController.popBackStack(Routes.HELPLINES, inclusive = true) },
                onDial = { number ->
                    dial.open(number)
                    navController.popBackStack(Routes.MAIN, inclusive = false)
                }
            )
        }
        // The call statistics, opened from Settings (LineageOS's CallStatsFragment). A call that cannot be placed waits in
        // the dialpad, in front, as the helplines' onDial.
        composable(Routes.CALL_STATS) {
            com.yaz.dialer.feature.callstats.CallStatsRoute(
                onDial = { number ->
                    dial.open(number)
                    navController.popBackStack(Routes.MAIN, inclusive = false)
                }
            )
        }
    }
    // After the NavHost, so it takes the back gesture before the NavHost's
    // predictive pop can.
    PlainBack(navController)
    // After PlainBack, so it is asked first: Back from a number's page opened by another app gives the screen back.
    val onNumber = navController.currentBackStackEntryAsState().value?.destination?.route == Routes.NUMBER
    BackHandler(enabled = numberFromOutside && onNumber) { leaveNumber() }
}

/**
 * The three tabs side by side in one pager, swiped or slid to from the dock.
 * On a phone the floating dock sits at the bottom; from 600 dp wide it
 * stands upright on the left edge. Back from
 * Recents or Contacts returns to Favorites before leaving the app.
 */
@Composable
internal fun MainTabs(
    onOpenSettings: () -> Unit, onOpenNumber: (String) -> Unit, onShowNumber: (String, Boolean) -> Unit,
    // The call log (null until read) and the phone's contacts as the stores read them, handed to the three tabs; a
    // screenshot test gives fixed ones here, the phone's stores being empty on the JVM, as Contacts' ListScreen takes `all`.
    shownCalls: List<com.yaz.dialer.core.calllog.CallEntry>? = koinInject<CallHistory>().let { h ->
        h.entries.collectAsState().value.takeIf { h.loaded.collectAsState().value }
    },
    contacts: List<com.yaz.dialer.core.dial.PhoneEntry>? = koinInject<PhoneBook>().let { b ->
        b.entries.collectAsState().value.takeIf { b.loaded.collectAsState().value }
    }
) {
    val tabs = TopDestination.entries
    val store: SettingsStore = koinInject()
    // Read once: the app reopens on the tab it was left on. After that the
    // pager state is saved, and coming back from Settings keeps the tab.
    val initialPage = remember { store.current.lastTab.coerceIn(0, tabs.size - 1) }
    val pager = rememberPagerState(initialPage = initialPage, pageCount = { tabs.size })
    val scope = rememberCoroutineScope()

    // The first launch page, until it is closed. Saveable, so turning the
    // device keeps it open.
    var showWelcome by rememberSaveable { mutableStateOf(!store.current.welcomeSeen) }
    // The guide stays drawn while the app opens from the Start button outward. Not saved: a turn of the screen ends it.
    // Ported from FrontrApp's MainTabs, its guide overlay and closeWelcome, as Contacts' ContactsApp took them:
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/navigation/FrontrApp.kt#FrontrApp
    // not ported: go's tab switch after the guide (Dialer's guide has no tab to land on, so no openAccounts either)
    // not ported: the predictive back's progress over the guide (PredictiveBackHandler below closes it at once)
    val startReveal = remember { StartRevealState() }
    var revealing by remember { mutableStateOf(false) }
    LaunchedEffect(revealing) {
        if (revealing) startReveal.startRipple { revealing = false }
    }

    // [origin] is the Start button's centre, null when the guide closes any other way (back).
    fun closeWelcome(origin: Offset? = null) {
        showWelcome = false
        if (!store.current.welcomeSeen) store.update { it.copy(welcomeSeen = true) }
        if (origin != null && origin != Offset.Unspecified) {
            startReveal.origin = origin
            startReveal.currentPlayTime = 0f
            revealing = true
        }
    }

    // The dialpad, over the tabs, with the number it opened on; null closed.
    // Dial intents (tel: links, Add call) open it through DialRequests.
    val dial: DialRequests = koinInject()
    val pendingDial by dial.pending.collectAsState()
    var dialpad by rememberSaveable { mutableStateOf<String?>(null) }
    // Opened for another app: closed (back, Close, or a call placed), the dialpad gives the screen back to it.
    var forOutside by rememberSaveable { mutableStateOf(false) }
    val activity = androidx.activity.compose.LocalActivity.current
    fun closeDialpad() {
        dialpad = null
        if (forOutside) {
            forOutside = false
            activity?.moveTaskToBack(true)
        }
    }
    LaunchedEffect(pendingDial) {
        pendingDial?.let {
            dialpad = it
            forOutside = dial.fromOutside
            dial.consume()
        }
    }

    // Another app asked for a number's page.
    val numberPage by dial.numberPage.collectAsState()
    LaunchedEffect(numberPage) {
        numberPage?.let {
            dialpad = null; forOutside = false
            dial.numberShown()
            onShowNumber(it, dial.numberFromOutside)
        }
    }

    // A dot on Recents while a missed call waits to be seen.
    val history: CallHistory = koinInject()
    LaunchedEffect(Unit) { history.refresh() }
    val calls = shownCalls.orEmpty()
    val unseenMissed = calls.any { it.isNew && it.kind == CallKind.MISSED }

    // The missed calls are read at the model's moments (MainCallLogFragmentListener): when the call log tab is left for
    // another (setCurrentTab, on each settled page), and when the screen stops after the call log tab was in front past
    // its threshold, unless the configuration changes or the keyguard is locked (onActivityStop, from the peer's
    // onActivityStop with isChangingConfigurations and isKeyguardLocked); the tab's time starts again on each resume
    // (onActivityResume). Never on a timer while the tab shows. Through CallLogFragment's keyguard check
    // (markMissedCallsAsReadAndRemoveNotifications, feature/recents/RecentsScreen.kt).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/OldMainActivityPeer.java#L850-L893
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/OldMainActivityPeer.java#L441-L447
    // not ported: lastTabController.onActivityStop (in app/src/main/java/com/yaz/dialer/navigation/DialerApp.kt#MainTabs),
    // registerVoicemailStatusContentObserver, fetchVoicemailStatus and voicemailStatusObserver (platform: no visual
    // voicemail here), fetchMissedCallsUnreadCount and activityIsAlive (platform: the dock's dot reads the log),
    // LogUtil (platform: no personal data logged)
    val context = LocalContext.current
    var currentTab by remember { mutableIntStateOf(pager.settledPage) }
    var timeSelected by remember { mutableLongStateOf(-1L) }
    fun markMissedCallsAsReadAndRemoveNotification() {
        markMissedCallsAsReadAndRemoveNotifications(context, history)
    }
    fun setCurrentTab(tabIndex: Int) {
        if (currentTab == TopDestination.RECENTS.ordinal && tabIndex != TopDestination.RECENTS.ordinal) {
            markMissedCallsAsReadAndRemoveNotification()
        }
        currentTab = tabIndex
        timeSelected = System.currentTimeMillis()
    }
    fun onActivityResume() {
        // Reset the tab on resume to restart the timer
        setCurrentTab(pager.settledPage)
    }
    // Returns true if the user has been (and still is) on the history tab for longer than the threshold.
    fun viewedCallLogTabPastTimeThreshold(): Boolean {
        return currentTab == TopDestination.RECENTS.ordinal &&
            timeSelected != -1L &&
            System.currentTimeMillis() - timeSelected > TimeUnit.SECONDS.toMillis(3)
    }
    fun onActivityStop(changingConfigurations: Boolean, keyguardLocked: Boolean) {
        if (viewedCallLogTabPastTimeThreshold() && !changingConfigurations && !keyguardLocked) {
            markMissedCallsAsReadAndRemoveNotification()
        }
    }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { setCurrentTab(it) } }
    LifecycleResumeEffect(Unit) {
        onActivityResume()
        onPauseOrDispose { }
    }
    // Recents' deletes waiting behind the Undo bar and its action mode, held here so their bars stand in the tabs' frame
    // (the Undo bar in TabFrame's overlay, the action mode's bar in its controls' row). While the action mode lives over
    // Recents the bottom nav is gone, as the peer's onActivityResume hides it when callLogAdapterOnActionModeStateChanged
    // Listener.isActionModeStateEnabled(), and the pager does not turn (no tab to go to).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/OldMainActivityPeer.java#L422-L427
    val recentsUndo = rememberUndoDelete(history)
    val callLogAdapterOnActionModeStateChangedListener = rememberSaveable(saver = CallLogActionMode.Saver) { CallLogActionMode() }
    val isActionModeStateEnabled = callLogAdapterOnActionModeStateChangedListener.isActionModeStateEnabled() &&
        tabs[pager.currentPage] == TopDestination.RECENTS
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        onActivityStop(
            activity?.isChangingConfigurations == true,
            context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        )
    }

    // One search for the three tabs, over one header that stays still while only the lists slide, as Fossify
    // Phone's single search menu over its ViewPager, whose query goes to the current tab (activity_main.xml
    // main_menu; MainActivity.kt onSearchTextChangedListener and the page change,
    // https://github.com/FossifyOrg/Phone), and as our Contacts' ListScreen (one TabFrame around the pager).
    // The search is behind a magnifier in the top bar, opened into the field (point 94), held as SMS's list holds it:
    // [searching] saved, the field shown while searching or while a query is typed.
    // https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/main/java/com/yaz/sms/feature/conversations/ConversationsScreen.kt#ListTopRow
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    // The search is visible while searching or while a query is typed (the model's isSearchVisible).
    val searchOpen = searching || query.isNotEmpty()
    val focusManager = LocalFocusManager.current
    // The model's openSearch hides the FAB and the bottom nav (fab.hide(), hideBottomNav: View.GONE) and closeSearch shows
    // them again (fab.show(), showBottomNav): the round dialpad button and the dock below, out while the search is open.
    // They leave and come back on the theme's specs as the rest of this screen: the dock slides out to its edge and fades,
    // the button's face shrinks as a FAB's hide does and fades.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#hideBottomNav
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#openSearch
    // not ported: openSearch's toolbar.expand, showKeyboard and its fragment transaction (in feature/main/TabFrame.kt#TabFrame),
    // updateStatusBarColor (platform: the status bar is drawn over the glass), notifyListenersOnSearchOpen (platform:
    // nothing else listens here), View.GONE's instant leave (platform: the scheme's specs move this screen)
    // The bottom nav also hides while Recents' action mode lives (the peer's onActivityResume: in search or in action
    // mode, bottomNav GONE).
    val bottomNavVisible = !searchOpen && !isActionModeStateEnabled
    val fabShown = !searchOpen

    // The model's closeKeyboard: the keyboard leaves, the field loses its focus (SearchBarView.hideKeyboard), the query
    // and the search stay.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#closeKeyboard
    fun closeKeyboard() {
        if (searchOpen) {
            focusManager.clearFocus()
        }
    }

    // The model's closeSearch: the search hidden, its query cleared, the bottom nav and the FAB shown again (the dock and
    // the dialpad button below come back when searchOpen turns false).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#closeSearch
    // not ported: hideDialpad (in app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#hideDialpad), clearDialpad
    // (in app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#clearDialpad),
    // updateStatusBarColor (platform: the status bar is drawn over the glass), toolbar.collapse's animation (in
    // feature/main/TabFrame.kt#TabFrame), notifyListenersOnSearchClose (platform: nothing else listens here)
    fun closeSearch() {
        if (!searchOpen) {
            return
        }
        searching = false
        query = ""
    }

    // A touch down on the tabs' list while the search is open, sent by TabFrame as NewSearchFragment's onTouch sends it:
    // the model's onSearchListTouch, its search branch: no query, the search closes; a query typed, the keyboard closes.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#onSearchListTouch
    // not ported: the dialpad branch, isDialpadVisible with hideDialpad (in app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#onSearchListTouch)
    fun onSearchListTouch() {
        if (searchOpen) {
            if (TextUtils.isEmpty(query)) {
                closeSearch()
            } else {
                closeKeyboard()
            }
        }
    }

    // The missed call notification and the phone's "call history" links
    // open Recents.
    val showRecents by dial.recents.collectAsState()
    LaunchedEffect(showRecents) {
        if (showRecents) {
            dialpad = null; forOutside = false
            pager.scrollToPage(TopDestination.RECENTS.ordinal)
            dial.recentsShown()
        }
    }

    // Once when the app opens, never over the first launch page; debug
    // builds are a different app and skip it.
    val settings by store.settings.collectAsState()
    // Settings > Guide asks for the welcome pages again, then the show.
    LaunchedEffect(settings.welcomeSeen) { if (!settings.welcomeSeen) showWelcome = true }
    // The guide was closed once before: what Settings' Guide tile reopens (its Done button), read below on entry.
    var welcomedBefore by rememberSaveable { mutableStateOf(store.current.welcomeSeen) }
    LaunchedEffect(settings.welcomeSeen) { if (settings.welcomeSeen) welcomedBefore = true }
    // The update installs when the user leaves the app, never during a call (any call in the store).
    // Source: Updates.arm's busy check (update kit, ProcessLifecycleOwner).
    val callStore: com.yaz.dialer.core.call.CallStore = koinInject()
    if (!showWelcome && !BuildConfig.DEBUG) {
        UpdatePrompt(settings.updates, BuildConfig.VERSION_NAME, busy = { callStore.state.value.calls.isNotEmpty() })
    }
    // Android's own Phone app turned off: asked once, never over the first launch page.
    CallScreenAsk(missing = com.yaz.dialer.feature.main.rememberSetup().callScreenMissing, enabled = !showWelcome)

    // The post call prompt's number while it shows (ShowPostCallPrompt, promptUserToSendMessage below). An Undo bar up
    // in Recents wins: the prompt is dropped and PostCall cleared.
    val undoShown = remember { mutableStateOf(false) }
    var postCallNumber by remember { mutableStateOf<String?>(null) }
    ShowPostCallPrompt(isInSearch = { query.isNotBlank() }) { number ->
        if (number == null) return@ShowPostCallPrompt
        if (undoShown.value) com.yaz.dialer.core.call.PostCall.clear() else postCallNumber = number
    }
    LaunchedEffect(undoShown.value) {
        if (undoShown.value && postCallNumber != null) {
            postCallNumber = null
            com.yaz.dialer.core.call.PostCall.clear()
        }
    }

    LaunchedEffect(pager.settledPage) {
        val page = pager.settledPage
        if (store.current.lastTab != page) store.update { it.copy(lastTab = page) }
    }

    val haptics = rememberHaptics()

    // Once, after the first launch page: the dialpad button shows that it
    // moves. A tap anywhere ends it.
    var hint by remember { mutableStateOf(false) }
    LaunchedEffect(showWelcome) {
        if (!showWelcome && !store.current.dialpadHintSeen) {
            delay(700)
            hint = true
        }
    }
    fun closeHint() {
        hint = false
        store.update { it.copy(dialpadHintSeen = true) }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = WidthClass.of(maxWidth).usesSideDock
        // The whole page slides: the theme's default spatial spring, in place of the pager's own default spring.
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
        // not ported: expressive (the theme's MotionScheme.expressive(), Theme.kt)
        val motionScheme = MaterialTheme.motionScheme

        fun go(index: Int) {
            // One haptic per dock tap, the dock's own (FloatingDock's clickable plays the firm one before onSelect); the
            // app's second one is gone (point 103). Back to the first tab keeps its firm one in its handler below.
            // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/FloatingDock.kt#FloatingDock
            // not ported: FloatingDock (the kit's own, called as it is)
            // Tabs slide on every width, as Contacts' (the user, 2026-10-30): pages are swiped there too.
            // Compose Pager's animateScrollToPage, https://developer.android.com/develop/ui/compose/layouts/pager
            scope.launch { pager.animateScrollToPage(index, animationSpec = motionScheme.defaultSpatialSpec()) }
        }

        // Predictive back: the tabs shrink under the finger while the gesture
        // is held, spring back if it is abandoned, and only then does the tab
        // change.
        var backProgress by remember { mutableFloatStateOf(0f) }
        PredictiveBackHandler(enabled = pager.currentPage != 0) { events ->
            try {
                events.collect { event -> backProgress = event.progress }
                backProgress = 0f
                // Firm: moving to another tab is taking the whole screen somewhere else (go's haptic before point 103).
                haptics.firm()
                go(0)
            } catch (cancelled: CancellationException) {
                backProgress = 0f
                throw cancelled
            }
        }

        // Back with the search open closes it and empties the query, before the tab goes back to the first one (declared
        // after the tab's handler, so it is asked first), as the model's onBackPressed: search visible, closeSearch.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#onBackPressed
        // not ported: the dialpad branch, isDialpadVisible with a query and hideDialpad (in app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#onBackPressed)
        PredictiveBackHandler(enabled = searching || query.isNotEmpty()) { events ->
            try {
                events.collect { }
                searching = false
                query = ""
            } catch (cancelled: CancellationException) {
                throw cancelled
            }
        }

        // Declared after the tab one, so back closes the page first.
        PredictiveBackHandler(enabled = showWelcome) { events ->
            try {
                events.collect { }
                closeWelcome()
            } catch (cancelled: CancellationException) {
                throw cancelled
            }
        }

        PredictiveBackHandler(enabled = dialpad != null) { events ->
            try {
                events.collect { }
                closeDialpad()
            } catch (cancelled: CancellationException) {
                throw cancelled
            }
        }

        // Each tab hands up its content's scroll state; the dock drives the current tab's, so a drag that starts on it
        // scrolls the content (the user, 2026-10-29: "jamais de zone morte"), as FloatingFrame's header does
        // (ui/component/FloatingPane.kt dragScroll: Scrollable.kt's ScrollableDefaults.reverseDirection and flingBehavior;
        // Material Components' HeaderBehavior,
        // https://github.com/material-components/material-components-android/blob/master/lib/java/com/google/android/material/appbar/HeaderBehavior.java).
        val tabScroll = remember { mutableStateListOf<ScrollableState?>(null, null, null) }
        val mirrored = LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
        val currentScroll = tabScroll[pager.currentPage]
        val dockDrag: Modifier = if (currentScroll != null) {
            Modifier.scrollable(
                state = currentScroll,
                orientation = Orientation.Vertical,
                reverseDirection = ScrollableDefaults.reverseDirection(LocalLayoutDirection.current, Orientation.Vertical, false),
                flingBehavior = ScrollableDefaults.flingBehavior()
            )
        } else Modifier

        // One TabFrame around the pager, as Contacts' ListScreen (feature/list/ListScreen.kt): the title, the
        // settings button and the search stay still, only the lists slide. The title follows the current page.
        // Compose Pager, https://developer.android.com/develop/ui/compose/layouts/pager
        val pages: @Composable (Modifier) -> Unit = { modifier ->
            val tab = tabs[pager.currentPage]
            // The search collapsed is a magnifier beside Settings (the user, point 94), its whole surface the click, as the
            // model's collapsed searchBar; opened, the field in the controls' row, focused with the keyboard up, as the
            // model's expand(animate, text, requestFocus): showInputMethod, then requestFocus (SearchPill's autoFocus).
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/toolbar/SearchBarView.java#expand
            // not ported: expand's margins animator and crossFadeViews (in feature/main/TabFrame.kt#TabFrame), its text
            // (platform: the query is kept in state), setBackgroundResource (platform: the glass pane draws the bar)
            Box(
                modifier.graphicsLayer {
                    val shrink = 1f - 0.08f * backProgress
                    scaleX = shrink
                    scaleY = shrink
                }
            ) {
                ReadableScroll {
                    TabFrame(
                        title = tab.label,
                        onOpenSettings = onOpenSettings,
                        scroll = tabScroll[pager.currentPage],
                        // The top fade once per page on screen: each page's offset and the pageSize, from the pager's layoutInfo
                        // (PagerLayoutInfo's visiblePagesInfo), mirrored right to left, with that page's own list.
                        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/pager/PagerLayoutInfo.kt#visiblePagesInfo
                        // not ported: the other members of PagerLayoutInfo (platform: only the pages' places are needed)
                        fadeSpans = {
                            val layoutInfo = pager.layoutInfo
                            val viewportWidth = layoutInfo.viewportSize.width.toFloat()
                            layoutInfo.visiblePagesInfo.map { page ->
                                val start = page.offset.toFloat().coerceIn(0f, viewportWidth)
                                val end = (page.offset + layoutInfo.pageSize).toFloat().coerceIn(0f, viewportWidth)
                                if (mirrored) FadeSpan(viewportWidth - end, viewportWidth - start, tabScroll[page.index])
                                else FadeSpan(start, end, tabScroll[page.index])
                            }
                        },
                        searchOpen = searchOpen,
                        onSearch = { searching = true },
                        onListTouch = if (searchOpen) ::onSearchListTouch else null,
                        // Recents' action mode bar in the controls' row, pinned above the list.
                        actionMode = isActionModeStateEnabled,
                        actionModeBar = { CallLogActionBar(callLogAdapterOnActionModeStateChangedListener) },
                        // Over the pages in glass: Recents' Undo bar, and the post call prompt in its pane and place.
                        overlay = { padding ->
                            CompositionLocalProvider(LocalUndoShown provides undoShown) {
                                UndoBar(recentsUndo, bottom = padding.calculateBottomPadding() + 8.dp)
                            }
                            promptUserToSendMessage(postCallNumber, bottom = padding.calculateBottomPadding() + 8.dp) { postCallNumber = null }
                        },
                        controls = {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 6.dp)
                            ) {
                                SearchPill(
                                    query, { query = it },
                                    hint = "",
                                    modifier = Modifier.widthIn(max = 560.dp).weight(1f, fill = false).fillMaxWidth(),
                                    floating = true,
                                    autoFocus = searching && query.isEmpty(),
                                    onClose = {
                                        searching = false
                                        query = ""
                                    }
                                )
                            }
                        }
                    ) { padding ->
                        HorizontalPager(
                            state = pager,
                            // All three stay alive, so switching tabs never reloads or
                            // loses the scroll position.
                            beyondViewportPageCount = tabs.size - 1,
                            // Swiped on every width, side dock included, as Contacts' tabs (the user, 2026-10-30): no row
                            // swipes any more (Google's Phone: tabs swiped, rows tapped or held). Not while Recents'
                            // action mode lives (its bottom nav gone, no tab to go to).
                            userScrollEnabled = !isActionModeStateEnabled,
                            modifier = Modifier.fillMaxSize()
                        ) { page ->
                            val handUp = remember(page) { { state: ScrollableState -> tabScroll[page] = state } }
                            CompositionLocalProvider(LocalTabScroll provides handUp) {
                                when (tabs[page]) {
                                    // Favorites waits for both reads; a call log it may not read counts as read, empty.
                                    TopDestination.FAVORITES -> FavoritesScreen(
                                        query = query, padding = padding, onOpenNumber = onOpenNumber, entries = contacts, searchOpen = searchOpen,
                                        calls = shownCalls ?: emptyList<com.yaz.dialer.core.calllog.CallEntry>().takeIf { !history.canRead() }
                                    )
                                    TopDestination.RECENTS -> RecentsScreen(
                                        visible = pager.settledPage == page && dialpad == null && !showWelcome,
                                        query = query,
                                        padding = padding,
                                        onOpenNumber = onOpenNumber,
                                        calls = shownCalls,
                                        contacts = contacts.orEmpty(),
                                        actionMode = callLogAdapterOnActionModeStateChangedListener,
                                        undo = recentsUndo,
                                        searchOpen = searchOpen
                                    )
                                    TopDestination.CONTACTS -> ContactsScreen(
                                        query = query, padding = padding, onOpenNumber = onOpenNumber, entries = contacts,
                                        searchOpen = searchOpen
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // The screens draw under the navigation bar, so what sits at the
        // bottom of them clears it on top of the dock.
        val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        // In glass, the tabs are recorded as they are drawn, for the dock
        // floating over them to bend them.
        val look = LocalGlass.current
        val tabsBackdrop = rememberGlassBackdrop()
        val tabsSource = if (look != null) Modifier.glassSource(tabsBackdrop, look) else Modifier
        val dockBackdrop = tabsBackdrop.takeIf { look != null }
        val items = tabs.map { DockItem(it.icon, it.label, dot = it == TopDestination.RECENTS && unseenMissed) }
        val position = pager.currentPage + pager.currentPageOffsetFraction

        if (side) {
            // Where the margins around the readable column are wide enough,
            // the pill sits in the left one and the column stays centred.
            val clearsPill = maxWidth - ReadableWidth >= SideDockClearance * 2
            // The dialpad button rests this far above the navigation bar until moved; the lists end over it (listEnd).
            val buttonAbove = 24.dp
            // The side dock as FlorisBoard's ImeUi lays its one-handed panel: at the window's start for END (a right
            // hand, as today), at its end for START (Settings' Left-handed), the tabs' clearance on the dock's side.
            // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
            // not ported: OneHandedPanel's own content, oneHandedModeScaleFactor and keyboardWeight (the tabs keep their
            // width), the portrait-only test, the Ltr provided around the row, SnyggBox, bottomOffset
            val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
            val clearance = if (clearsPill) 0.dp else SideDockClearance
            // The lists end above the button while it shows, a selection included: the model's list keeps its
            // floating_action_button_list_bottom_padding in action mode too. The search hides the button: the lists end
            // at the navigation bar.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/res/layout/call_log_fragment.xml#floating_action_button_list_bottom_padding
            val listEndNow by animateDpAsState(
                if (fabShown) listEnd(navigationBar, buttonAbove) else navigationBar,
                motionScheme.defaultSpatialSpec(),
                label = "listEnd"
            )
            Box(Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalListEnd provides listEndNow.coerceAtLeast(0.dp)) {
                    pages(
                        Modifier
                            .fillMaxSize()
                            .then(tabsSource)
                            .padding(
                                start = if (oneHandedMode == OneHandedMode.END) clearance else 0.dp,
                                end = if (oneHandedMode == OneHandedMode.START) clearance else 0.dp
                            )
                    )
                }
                CompositionLocalProvider(LocalGlassBackdrop provides dockBackdrop) {
                    CompositionLocalProvider(LocalFrameScroll provides dockDrag) {
                        // Hidden while the search is open (hideBottomNav), sliding out to its own edge.
                        val onTheRight = (oneHandedMode == OneHandedMode.START) != (LocalLayoutDirection.current == LayoutDirection.Rtl)
                        val toEdge = if (onTheRight) 1 else -1
                        AnimatedVisibility(
                            visible = bottomNavVisible,
                            modifier = if (oneHandedMode == OneHandedMode.START) Modifier.align(Alignment.CenterEnd) else Modifier.align(Alignment.CenterStart),
                            enter = slideInHorizontally(motionScheme.defaultSpatialSpec()) { it * toEdge } + fadeIn(motionScheme.defaultEffectsSpec()),
                            exit = slideOutHorizontally(motionScheme.defaultSpatialSpec()) { it * toEdge } + fadeOut(motionScheme.defaultEffectsSpec())
                        ) {
                            FloatingDock(
                                items = items,
                                position = position,
                                onSelect = ::go,
                                vertical = true,
                                modifier = if (oneHandedMode == OneHandedMode.START) {
                                    Modifier.padding(end = PageGutter)
                                } else {
                                    Modifier.padding(start = PageGutter)
                                }
                            )
                        }
                    }
                    HintDim(hint)
                    AnimatedVisibility(visible = fabShown, enter = fadeIn(motionScheme.defaultEffectsSpec()), exit = fadeOut(motionScheme.defaultEffectsSpec())) {
                        MovableDialpadButton(
                            onClick = { dialpad = "" }, above = buttonAbove, demo = hint,
                            face = Modifier.animateEnterExit(enter = scaleIn(motionScheme.defaultSpatialSpec()), exit = scaleOut(motionScheme.defaultSpatialSpec()))
                        )
                    }
                }
            }
        } else {
            // The dialpad button rests just above the dock until moved; the lists end over it, so over the dock too (listEnd).
            val buttonAbove = DockClearance + 4.dp
            // While the button shows, a selection included, the lists end above it, as the side layout's above.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/res/layout/call_log_fragment.xml#floating_action_button_list_bottom_padding
            val listEndNow by animateDpAsState(
                if (fabShown) listEnd(navigationBar, buttonAbove) else navigationBar,
                motionScheme.defaultSpatialSpec(),
                label = "listEnd"
            )
            Box(Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalListEnd provides listEndNow.coerceAtLeast(0.dp)) {
                    pages(Modifier.fillMaxSize().then(tabsSource))
                }
                CompositionLocalProvider(LocalGlassBackdrop provides dockBackdrop) {
                    CompositionLocalProvider(LocalFrameScroll provides dockDrag) {
                        // Hidden while the search is open (hideBottomNav), sliding down out of sight.
                        AnimatedVisibility(
                            visible = bottomNavVisible,
                            modifier = Modifier.align(Alignment.BottomCenter),
                            enter = slideInVertically(motionScheme.defaultSpatialSpec()) { it } + fadeIn(motionScheme.defaultEffectsSpec()),
                            exit = slideOutVertically(motionScheme.defaultSpatialSpec()) { it } + fadeOut(motionScheme.defaultEffectsSpec())
                        ) {
                            FloatingDock(
                                items = items,
                                position = position,
                                onSelect = ::go,
                                modifier = Modifier.navigationBarsPadding().padding(bottom = 16.dp)
                            )
                        }
                    }
                    HintDim(hint)
                    // At the thumb's side, just above the dock, until moved.
                    AnimatedVisibility(visible = fabShown, enter = fadeIn(motionScheme.defaultEffectsSpec()), exit = fadeOut(motionScheme.defaultEffectsSpec())) {
                        MovableDialpadButton(
                            onClick = { dialpad = "" }, above = buttonAbove, demo = hint,
                            face = Modifier.animateEnterExit(enter = scaleIn(motionScheme.defaultSpatialSpec()), exit = scaleOut(motionScheme.defaultSpatialSpec()))
                        )
                    }
                }
            }
        }

        if (hint) {
            // Up top, out of the button's way: what the show means.
            HintCard(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 96.dp, start = PageGutter, end = PageGutter))
            // Over everything while it plays: any tap ends it.
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown().consume()
                        haptics.tick()
                        closeHint()
                    }
                }
            )
        }

        // Above the tabs and the dock, opaque, with the page's ground and its
        // ambient light. A Surface also stops touches reaching the tabs. While the reveal runs, a hole opens in it.
        if (showWelcome || revealing) {
            Surface(
                Modifier
                    .fillMaxSize()
                    .then(if (revealing) Modifier.startRevealHole(startReveal) else Modifier)
                    .glassGround(LocalGlass.current, MaterialTheme.colorScheme.background),
                color = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onBackground
            ) {
                // Read once on entry, since closing the first guide sets welcomeSeen while the screen is still leaving.
                val reopened = remember { welcomedBefore }
                Readable { WelcomeScreen(reopened = reopened, onStart = { origin -> closeWelcome(origin) }) }
            }
        }
        // The sparkle ripple over the guide and the app, gone with the reveal.
        if (revealing) StartRevealOverlay(startReveal)

        // The dialpad slides up over everything, keeping its number while it
        // slides back down.
        var shownNumber by remember { mutableStateOf("") }
        dialpad?.let { shownNumber = it }
        // The slide on the theme's spatial spring, the fade on its effects spring (Suite U19).
        val motion = MaterialTheme.motionScheme
        AnimatedVisibility(
            visible = dialpad != null,
            enter = slideInVertically(motion.defaultSpatialSpec()) { it / 4 } + fadeIn(motion.defaultEffectsSpec()),
            exit = slideOutVertically(motion.defaultSpatialSpec()) { it / 4 } + fadeOut(motion.defaultEffectsSpec())
        ) {
            Surface(
                Modifier.fillMaxSize().glassGround(LocalGlass.current, MaterialTheme.colorScheme.background),
                color = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onBackground
            ) {
                DialpadScreen(initial = shownNumber, onClose = { closeDialpad() })
            }
        }

    }
}

/**
 * The round dialpad button's face, MovableDialpadButton's own look taken out of it as it was, so the dialpad's
 * hidden keys come back from the same button (MainSearchController's fab.show(), DialpadScreen): the pane of glass
 * washed with the accent over a backdrop, else the primary container, the dialpad sign in its content colour.
 * [base] places and sizes it, [input] takes the touch after the look.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/navigation/DialerApp.kt#MovableDialpadButton
 */
@Composable
internal fun DialpadButtonFace(base: Modifier, input: Modifier) {
    val look = LocalGlass.current
    val backdrop = LocalGlassBackdrop.current
    val shape = CircleShape
    Box(
        contentAlignment = Alignment.Center,
        modifier = when {
            look != null && backdrop != null -> base.glassFloating(backdrop, shape, look, tint = look.accentTint, lens = 1.4f)
            else -> base.background(MaterialTheme.colorScheme.primaryContainer)
        }
            .then(input)
    ) {
        // On the glass the sign reads against the accent wash over the ground, not its container (point 169).
        val scheme = MaterialTheme.colorScheme
        val sign = if (look != null && backdrop != null) {
            readableOver(washedGround(look.ground, look.accentTint), scheme.onPrimaryContainer, scheme.onSurface, SIGN_CONTRAST)
        } else {
            scheme.onPrimaryContainer
        }
        Icon(AppIcons.Dialpad, contentDescription = null, tint = sign)
    }
}

/**
 * The way to the dialpad: a round pane of glass washed with the accent,
 * bending the tabs under it like the dock does. A tap opens the dialpad;
 * held, it lifts (a little larger, a firm tick) and follows the finger
 * anywhere on the screen, and stays where it is let go, kept for next time.
 * Until moved it sits at the thumb's side, [above] the bottom edge.
 */
@Composable
private fun MovableDialpadButton(onClick: () -> Unit, above: Dp, demo: Boolean = false, face: Modifier = Modifier) {
    val haptics = rememberHaptics()
    val store: SettingsStore = koinInject()
    val settings by store.settings.collectAsState()
    val density = LocalDensity.current
    val shape = CircleShape
    val longPress = LocalViewConfiguration.current.longPressTimeoutMillis

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(12.dp)
    ) {
        val side = with(density) { ButtonSize.toPx() }
        val roomX = (constraints.maxWidth - side).coerceAtLeast(0f)
        val roomY = (constraints.maxHeight - side).coerceAtLeast(0f)
        // Left-handed (Settings), the place shown is mirrored across: the usual one at the other edge, the saved
        // fraction read through invert. A drag is stored through invert too, so the setting turned off shows it back
        // on the mirrored side.
        val horizontal = LocalLeftHanded.current
        val usualX = with(density) { roomX - 8.dp.toPx() }
        val usual = with(density) {
            Offset(if (horizontal) roomX - usualX else usualX, roomY - (above - 12.dp).coerceAtLeast(0.dp).toPx())
        }
        val saved = if (settings.dialpadX >= 0f) Offset(invert(settings.dialpadX, horizontal) * roomX, settings.dialpadY * roomY) else null
        var dragging by remember { mutableStateOf<Offset?>(null) }
        val show = if (demo) rememberDemo() else null
        val rest = dragging ?: saved ?: usual
        // In the show, it travels from where it rests and comes back.
        val at = show?.let { d ->
            with(density) {
                Offset(
                    (rest.x + d.dx.dp.toPx() * (if (rest.x > roomX / 2) -1f else 1f)).coerceIn(0f, roomX),
                    (rest.y + d.dy.dp.toPx() * (if (rest.y > roomY / 2) -1f else 1f)).coerceIn(0f, roomY)
                )
            }
        } ?: rest
        val current by rememberUpdatedState(at)
        // The lift is a scale: the theme's fast spatial spring (Suite U19).
        val held by animateFloatAsState(if (dragging != null) 1.14f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "lift")
        val lift = show?.lift ?: held

        val base = Modifier
            .offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }
            .size(ButtonSize)
            .then(face)
            .graphicsLayer {
                scaleX = lift
                scaleY = lift
            }
            .clip(shape)
        DialpadButtonFace(
            base = base,
            input = Modifier
                // The tap lives in pointerInput, so the action is declared for TalkBack beside the role, as Compose's
                // clickable does it: applySemantics gives role and onClick together.
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/Clickable.kt#applySemantics
                // not ported: applySemantics (its focusableNode, disabled and applyAdditionalSemantics: no focus, never disabled here)
                .semantics {
                    role = Role.Button
                    contentDescription = "Dialpad"
                    onClick { onClick(); true }
                }
                .pointerInput(roomX, roomY, horizontal) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val up = withTimeoutOrNull(longPress) { waitForUpOrCancellation() }
                        if (up != null) {
                            haptics.firm()
                            onClick()
                            return@awaitEachGesture
                        }
                        // Held: picked up, it follows the finger.
                        haptics.firm()
                        var where = current
                        dragging = where
                        drag(down.id) { change ->
                            val d = change.positionChange()
                            change.consume()
                            where = Offset((where.x + d.x).coerceIn(0f, roomX), (where.y + d.y).coerceIn(0f, roomY))
                            dragging = where
                        }
                        haptics.tick()
                        val placed = where
                        store.update {
                            it.copy(
                                dialpadX = invert(if (roomX > 0f) placed.x / roomX else 1f, horizontal),
                                dialpadY = if (roomY > 0f) placed.y / roomY else 1f
                            )
                        }
                        dragging = null
                    }
                }
        )
        // The finger of the show, pressing the button and carrying it.
        show?.let { d ->
            Box(
                Modifier
                    .offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }
                    .size(ButtonSize)
                    .graphicsLayer {
                        alpha = d.finger
                        val s = 0.55f + 0.25f * (1f - d.finger)
                        scaleX = s
                        scaleY = s
                    }
                    // A plain disc, no rim (Suite U19: no border effect anywhere).
                    .background(Color.White.copy(alpha = 0.3f), CircleShape)
            )
        }
    }
}

/**
 * A place across the room, as a fraction from 0 to 1, mirrored when [horizontal]: Mihon's Region.invert, whose
 * rectangle in fractions of the screen becomes 1f - right on the left and 1f - left on the right when the taps are
 * inverted horizontally. The dialpad button's fraction is of the room left once its own width is taken (roomX), so
 * its left edge mirrored is 1f - x. Applied twice it gives the place back, so it reads and stores alike.
 * https://raw.githubusercontent.com/mihonapp/mihon/main/app/src/main/java/eu/kanade/tachiyomi/ui/reader/viewer/ViewerNavigation.kt#invert
 * not ported: the vertical inversion (the button is mirrored across only), Region's copy of a Rect and its type,
 * TappingInvertMode (Left-handed is one switch), getRegions, getAction, actionOf, NavigationRegion (a reader's tap zones)
 */
internal fun invert(x: Float, horizontal: Boolean): Float {
    if (!horizontal) return x
    return 1f - x
}

/** Where the show is: how far the button has gone (dp, towards the middle), its lift, the finger's presence. */
private class DemoState(val dx: Float, val dy: Float, val lift: Float, val finger: Float)

/**
 * The show of the dialpad button, five seconds over and over: the finger
 * comes, the button lifts, travels up and across, comes back, settles.
 */
// A scripted show on its own clock, so its keyframes keep their times: a spring has no time to meet.
@Composable
private fun rememberDemo(): DemoState {
    val loop = rememberInfiniteTransition(label = "demo")
    val spec = { frames: KeyframesSpec.KeyframesSpecConfig<Float>.() -> Unit ->
        infiniteRepeatable(keyframes { durationMillis = DEMO_MS; frames() })
    }
    val dx by loop.animateFloat(0f, 0f, spec {
        0f at 0; 0f at 1150 using FastOutSlowInEasing; 190f at 2400 using FastOutSlowInEasing
        120f at 3100 using FastOutSlowInEasing; 0f at 4050; 0f at DEMO_MS
    }, label = "dx")
    val dy by loop.animateFloat(0f, 0f, spec {
        0f at 0; 0f at 1150 using FastOutSlowInEasing; 220f at 2400 using FastOutSlowInEasing
        360f at 3100 using FastOutSlowInEasing; 0f at 4050; 0f at DEMO_MS
    }, label = "dy")
    val lift by loop.animateFloat(1f, 1f, spec {
        1f at 0; 1f at 730; 1.14f at 1150; 1.14f at 4050; 1f at 4470; 1f at DEMO_MS
    }, label = "lift")
    val finger by loop.animateFloat(0f, 0f, spec {
        0f at 0; 0f at 310; 1f at 730; 1f at 4050; 0f at 4470; 0f at DEMO_MS
    }, label = "finger")
    return DemoState(dx, dy, lift, finger)
}

private const val DEMO_MS = 5200

/** Dims the tabs and the dock under the show, not the button. */
@Composable
private fun HintDim(on: Boolean) {
    // A fade: the theme's effects spring (Suite U19).
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(visible = on, enter = fadeIn(motion.defaultEffectsSpec()), exit = fadeOut(motion.defaultEffectsSpec())) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)))
    }
}

/**
 * What the show means, on a pane of glass: one line, as the model's search asks in one line
 * (new_permission_no_search); any tap closes the show, as the overlay above does.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/res/values/strings.xml#new_permission_no_search
 */
@Composable
private fun HintCard(modifier: Modifier) {
    val look = LocalGlass.current
    // A pane over the screen: Material 3's extra large corner (ShapeDefaults,
    // https://developer.android.com/reference/kotlin/androidx/compose/material3/ShapeDefaults).
    val shape = ShapeDefaults.ExtraLarge
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .widthIn(max = 380.dp)
            .clip(shape)
            .then(if (look != null) Modifier.glassZone(shape, look, lens = 1f) else Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh))
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Text("Hold the dialpad button to move it", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

internal val ButtonSize = 64.dp

/**
 * Where every tab's content ends above the bottom edge (TabFrame's LocalListEnd): FabSpacing over the dialpad button
 * resting [above] the navigation bar, [ButtonSize] tall; on a phone the dock lies under the button, so it is cleared
 * too. Material's Scaffold places its FAB at fabOffsetFromBottom, the bottom bar's height + the FAB's height +
 * FabSpacing, and lays what must stay clear of the FAB (its snackbar) over that offset; the lists end there, a gap on,
 * as Fossify Phone's recents list ends its scroll over its dialpad button (paddingBottom recyclerview_fab_padding,
 * clipToPadding false).
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Scaffold.kt#L234-L253
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Scaffold.kt#FabSpacing
 * https://raw.githubusercontent.com/FossifyOrg/Phone/main/app/src/main/res/layout/fragment_recents.xml#L36-L44
 * not ported: fabOffsetFromBottom, snackbarOffsetFromBottom (Scaffold's placements: MovableDialpadButton places the
 * button, and the list end is the same sum over it)
 */
private fun listEnd(navigationBar: Dp, above: Dp): Dp = navigationBar + above + ButtonSize + FabSpacing

/** FAB spacing above the bottom bar / bottom of the Scaffold: Material's own. */
private val FabSpacing = 16.dp

/**
 * At each resume of the main screen, LineageOS Dialer's OldMainActivityPeer#onActivityResume asks for the post call
 * prompt: none during a call nor in a search, else PostCall decides and hands its number to [snackbarContainer].
 * Compose's LifecycleResumeEffect runs it at ON_RESUME.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/OldMainActivityPeer.java#showPostCallPrompt
 */
@Composable
private fun ShowPostCallPrompt(isInSearch: () -> Boolean, snackbarContainer: (String?) -> Unit) {
    val activity = androidx.compose.ui.platform.LocalContext.current
    LifecycleResumeEffect(Unit) {
        showPostCallPrompt(activity, isInSearch, snackbarContainer)
        onPauseOrDispose { }
    }
}

// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/OldMainActivityPeer.java#showPostCallPrompt
private fun showPostCallPrompt(activity: android.content.Context, isInSearch: () -> Boolean, snackbarContainer: (String?) -> Unit) {
    if (isInManagedCall(activity)) {
        // No prompt to show if the user is in a call
        return
    }

    if (isInSearch()) {
        // Don't show the prompt if we're in the search ui
        return
    }

    snackbarContainer(com.yaz.dialer.core.call.PostCall.promptUserForMessageIfNecessary(activity))
}

/**
 * TelecomUtil's isInManagedCall: TelecomManager#isInManagedCall, only with READ_PHONE_STATE (a refusal reads false).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomUtil.java#L322-L335
 */
private fun isInManagedCall(context: android.content.Context): Boolean {
    if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_PHONE_STATE) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    ) {
        return runCatching { context.getSystemService(android.telecom.TelecomManager::class.java).isInManagedCall }.getOrDefault(false)
    }
    return false
}

/**
 * The post call prompt, PostCall#promptUserToSendMessage's Snackbar: "Say why you called" and "Send message" for 8
 * seconds in the Undo bar's pane (UndoPane), at its place. Send message opens the messaging app with the number
 * (NumberActions.message, ACTION_SENDTO smsto:), Dialer writes nothing itself; the pane then leaves. Not logged.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/postcall/PostCall.java#promptUserToSendMessage
 * not ported: LogUtil (nothing of a call is logged), setActionTextColor (the kit's QuietButton takes the theme's)
 * not ported: StorageComponent (PostCall's own promptUserToSendMessage removes the disconnect time)
 */
@Composable
private fun BoxScope.promptUserToSendMessage(number: String?, bottom: Dp, onDismissed: () -> Unit) {
    val activity = androidx.compose.ui.platform.LocalContext.current
    val message = androidx.compose.ui.res.stringResource(com.yaz.dialer.R.string.post_call_message)
    val actionText = androidx.compose.ui.res.stringResource(com.yaz.dialer.R.string.post_call_send_message)
    val durationMs = 8_000L
    LaunchedEffect(number) {
        if (number != null) {
            delay(durationMs)
            onDismissed()
        }
    }
    val onClickListener = number?.let { { com.yaz.dialer.core.dial.NumberActions.message(activity, it); onDismissed() } }
    // ExtraLarge: a capsule on one row, its corners clear of the words on two (the 200 % font).
    UndoPane(offer = onClickListener?.let { UndoOffer(message, actionText, it) }, bottom = bottom, shape = ShapeDefaults.ExtraLarge)
}

/**
 * Once over the tabs while Android's own Phone app is turned off ([missing], read again on each resume by
 * rememberSetup): an emergency call would show no screen. Turn on opens that app's page in Android's settings and
 * closes the dialog for this opening; Not now is remembered for good in the guide's preferences (SETUP's "asked_"
 * keys). The dialog of PermissionHelp's ask: a title, one line, Turn on and Not now.
 * https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/main/java/com/yaz/sms/ui/component/PermissionHelp.kt#rememberPermissionAsk
 * not ported: rememberLauncherForActivityResult, askedAt, AUTOMATED_RESULT_THRESHOLD_MILLIS, shouldShowRequestPermissionRationale (platform: no permission is asked here)
 */
@Composable
private fun CallScreenAsk(missing: Boolean, enabled: Boolean) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(com.yaz.dialer.feature.main.SETUP, android.content.Context.MODE_PRIVATE) }
    var asked by remember { mutableStateOf(prefs.getBoolean(com.yaz.dialer.feature.main.ASKED_CALL_SCREEN, false)) }
    var blocked by rememberSaveable { mutableStateOf(true) }
    if (enabled && missing && !asked && blocked) {
        val haptics = rememberHaptics()
        com.yaz.dialer.ui.component.ZoneAlertDialog(
            onDismissRequest = { blocked = false },
            title = { Text("An emergency call would show no screen") },
            text = { Text("Android shows it in its own Phone app, which is turned off.") },
            confirmButton = {
                com.yaz.dialer.ui.component.BoldButton(filled = true, onClick = {
                    haptics.tick()
                    blocked = false
                    com.yaz.dialer.core.call.SystemCallScreen.openSettings(context)
                }) { Text("Turn on") }
            },
            dismissButton = {
                com.yaz.dialer.ui.component.QuietButton(onClick = {
                    blocked = false
                    asked = true
                    prefs.edit().putBoolean(com.yaz.dialer.feature.main.ASKED_CALL_SCREEN, true).apply()
                }) { Text("Not now") }
            }
        )
    }
}

/**
 * Over every route, after an emergency call placed while Android's own Phone app is turned off (SystemCallScreen's
 * notice, memory only): that call has no screen. Turn on opens the app's page in Android's settings; both buttons
 * clear the notice. The dialog of PermissionHelp's ask: a title, one line, two buttons.
 * https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/main/java/com/yaz/sms/ui/component/PermissionHelp.kt#rememberPermissionAsk
 */
@Composable
private fun NoCallScreenNotice() {
    val context = LocalContext.current
    val notice by com.yaz.dialer.core.call.SystemCallScreen.notice.collectAsState()
    if (notice) {
        val haptics = rememberHaptics()
        com.yaz.dialer.ui.component.ZoneAlertDialog(
            onDismissRequest = { com.yaz.dialer.core.call.SystemCallScreen.clearNotice() },
            title = { Text("No call screen") },
            text = { Text("Android shows an emergency call in its own Phone app, which is turned off.") },
            confirmButton = {
                com.yaz.dialer.ui.component.BoldButton(filled = true, onClick = {
                    haptics.tick()
                    com.yaz.dialer.core.call.SystemCallScreen.clearNotice()
                    com.yaz.dialer.core.call.SystemCallScreen.openSettings(context)
                }) { Text("Turn on") }
            },
            dismissButton = {
                com.yaz.dialer.ui.component.QuietButton(onClick = { com.yaz.dialer.core.call.SystemCallScreen.clearNotice() }) { Text("Close") }
            }
        )
    }
}
