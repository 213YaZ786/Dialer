/*
 * The welcome guide as tiles, after FlorisBoard's SetupScreen: every step is read from the system (what is held,
 * allowed) and shown done or not, the tiles are Modules' SetupTiles. Translated from Language's guide.
 *
 * Copyright (C) 2021-2025 The FlorisBoard Contributors, Apache License 2.0
 * (http://www.apache.org/licenses/LICENSE-2.0), translated from
 * https://github.com/florisboard/florisboard/blob/main/app/src/main/kotlin/dev/patrickgold/florisboard/app/setup/SetupScreen.kt
 */
// not ported: SetupScreen (WelcomeScreen and WelcomeContent below are its port, as Language's)
// not ported: SetupLinks (the footer links of FlorisBoard, Dialer's Settings holds the source link)
// not ported: Flow (awaitTransition waits for a restored backup, Dialer has none)
// not ported: rememberMicrophone (rememberPermissions below is its port for several permissions)
package com.yaz.dialer.feature.main

import android.Manifest
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yaz.dialer.ui.component.OneHandedMode
import com.yaz.dialer.data.settings.SettingsStore
import com.yaz.dialer.feature.dialpad.allContactsGroupPermissionsUsedInDialer
import com.yaz.dialer.feature.dialpad.getPermissionsCurrentlyDenied
import com.yaz.dialer.ui.component.LoadingMark
import com.yaz.dialer.ui.component.PageGutter
import com.yaz.dialer.ui.component.SetupTile
import com.yaz.dialer.ui.component.SetupTileGrid
import com.yaz.dialer.ui.component.StartCookie
import com.yaz.dialer.ui.icon.AppIcons
import org.koin.compose.koinInject

/**
 * The few choices worth making, as tiles: each is read from the system again each time the screen comes back
 * (SetupScreen reads isFlorisBoardEnabled, isFlorisBoardSelected and hasNotificationPermission, and sets the current
 * step from them), and turns done by itself. Steps: the phone app, the spam filter, the notifications, the contacts,
 * the call history, the hand, none required: Start never waits, and a refused permission is said by the tab that needs it, as
 * Frontr's rememberSetupTiles (a name, one short fact and the state in words; the user 2026-11-08).
 * Everything else is set to its best value and never asked.
 * Ported from
 * https://github.com/213YaZ786/Language/blob/main/app/src/main/java/com/yaz/language/feature/welcome/WelcomeScreen.kt#rememberSetupTiles
 */
@Composable
fun rememberSetupTiles(): List<SetupTile> {
    val context = LocalContext.current
    val setup = rememberSetup()
    // The contacts group whole, as the model's PermissionsUtil lists it: the read first, the one the tile reads.
    val contacts = rememberPermissions(allContactsGroupPermissionsUsedInDialer.toTypedArray(), "contacts")
    val callLog = rememberPermissions(arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG), "callLog")
    val store: SettingsStore = koinInject()
    val settings by store.settings.collectAsState()
    var checks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checks++
        onPauseOrDispose { }
    }
    // The phone role is held, or this phone has none to give (RoleManager isRoleAvailable and isRoleHeld).
    val isDialer = remember(checks) {
        val roles = context.getSystemService(RoleManager::class.java)
        !roles.isRoleAvailable(RoleManager.ROLE_DIALER) || roles.isRoleHeld(RoleManager.ROLE_DIALER)
    }
    val hasNotificationPermission = remember(checks) {
        context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }

    return listOf(
        SetupTile(
            id = "phoneApp", name = "Phone app", title = "Phone app", icon = AppIcons.Call,
            state = if (isDialer) "Dialer" else "Not chosen",
            summary = "Calls and phone links",
            done = isDialer, required = false,
            onClick = { setup.run(SetupStep.ROLE) }
        ),
        SetupTile(
            id = "spam", name = "Spam filter", title = "Spam filter", icon = AppIcons.Block,
            state = if (!setup.screeningMissing) "On" else "Off",
            summary = "Spam turned away before it rings",
            done = !setup.screeningMissing, required = false, error = setup.screeningBlocked,
            onClick = { setup.run(SetupStep.SCREENING) }
        ),
        SetupTile(
            id = "notifications", name = "Notifications", title = "Notifications", icon = AppIcons.Notifications,
            state = if (hasNotificationPermission) "Allowed" else "Not allowed",
            summary = "Incoming calls",
            done = hasNotificationPermission, required = false,
            onClick = { setup.run(SetupStep.NOTIFICATIONS) }
        ),
        // Refused for good, the tap opens Android's page for Dialer (rememberPermissions' request).
        SetupTile(
            id = "contacts", name = "Contacts", title = "Contacts", icon = AppIcons.Person,
            state = when {
                contacts.granted -> "Allowed"
                contacts.refusedForGood -> "Refused"
                else -> "Not allowed"
            },
            summary = "Who is calling",
            done = contacts.granted, required = false, error = contacts.refusedForGood,
            onClick = contacts.request
        ),
        SetupTile(
            id = "callLog", name = "Call history", title = "Call history", icon = AppIcons.Recents,
            state = when {
                callLog.granted -> "Allowed"
                callLog.refusedForGood -> "Refused"
                else -> "Not allowed"
            },
            summary = "Recents and missed calls",
            done = callLog.granted, required = false, error = callLog.refusedForGood,
            onClick = callLog.request
        ),
        // The one-handed side as one more step of SetupScreen's list, shown with the others: Settings' Left-handed
        // (FlorisBoard's OneHandedMode START), written through the store the Settings screen writes
        // (SettingsViewModel.setLeftHanded), never waited for.
        // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/app/setup/SetupScreen.kt#SetupScreen
        // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/ime/onehanded/OneHandedMode.kt#OneHandedMode
        // not ported: SetupScreen's own steps, layout and step order (the tiles are the five above), OneHandedMode.OFF
        // (the setting has two sides)
        // A preference, never a step left: done either way, its state line On or Off, as Frontr's Save media and
        // Refresh at launch tiles (done = true, required = false).
        // https://raw.githubusercontent.com/213YaZ786/Frontr/main/app/src/main/java/com/frontr/app/feature/welcome/WelcomeScreen.kt#WelcomeScreen
        // not ported: Frontr's media, refresh, updates, notify and links tiles and their menus (point 136)
        SetupTile(
            id = "leftHanded", name = "Left-handed", title = "Left-handed", icon = AppIcons.SwipeLeft,
            state = if (settings.oneHandedMode == OneHandedMode.START) "On" else "Off",
            summary = "Buttons on the left",
            done = true, required = false,
            onClick = { store.update { it.copy(leftHanded = !it.leftHanded) } }
        )
    )
}

/** The rights of a tile as a screen sees them, read again each time the screen comes back (after the Settings page). */
class PermissionsState(
    val granted: Boolean,
    /** Refused with Android's "don't ask again": only the app's page in Settings can allow it now. */
    val refusedForGood: Boolean,
    /** Asks for the rights, or opens the app's page in Settings when they were refused for good. */
    val request: () -> Unit
)

/**
 * The runtime permissions as Android's runtime permission workflow says: a refusal for good is asked before, not
 * granted, and no rationale to show (the first permission decides, they are asked together). "Asked before" is kept
 * in the setup preferences under "asked_" + [key], since a refusal before the first question looks the same.
 * Ported from
 * https://github.com/213YaZ786/Language/blob/main/app/src/main/java/com/yaz/language/feature/common/Phone.kt#rememberMicrophone
 */
@Composable
fun rememberPermissions(permissions: Array<String>, key: String): PermissionsState {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val prefs = remember { context.getSharedPreferences(SETUP, Context.MODE_PRIVATE) }
    var checks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checks++
        onPauseOrDispose { }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { checks++ }
    val granted = remember(checks) {
        ContextCompat.checkSelfPermission(context, permissions[0]) == PackageManager.PERMISSION_GRANTED
    }
    val asked = remember(checks) { prefs.getBoolean("asked_$key", false) }
    val refusedForGood = !granted && asked && activity != null &&
        !ActivityCompat.shouldShowRequestPermissionRationale(activity, permissions[0])
    return PermissionsState(granted, refusedForGood) {
        if (refusedForGood) {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            )
        } else {
            prefs.edit().putBoolean("asked_$key", true).apply()
            // The denied ones only, as the model's SpeedDialFragment asks the contacts group.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/SpeedDialFragment.java#onEmptyViewActionButtonClicked
            // not ported: Assert.checkArgument (platform: an empty request returns at once, nothing shown), LogUtil.i (platform: no personal data in logs)
            ask.launch(getPermissionsCurrentlyDenied(context, permissions.toList()))
        }
    }
}

/**
 * The guide: the running mark, one line saying what the app is, the tiles, then the round Start (Done when reopened
 * from Settings), never waiting: a refused role or permission is said by the tab that needs it. [onStart] gets the
 * button's centre in the window, where the app opens from (MainTabs' StartReveal).
 * Android's own question for the phone role comes up by itself on arriving here, once; the tile keeps it for whoever
 * dismissed it.
 * Ported from WelcomeScreen of
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/welcome/WelcomeScreen.kt#WelcomeScreen
 * not ported: Frontr's followed accounts and openAccounts (Dialer's guide has no tab to land on), its OpenDialog and
 * the UPDATES and NOTIFY choice dialogs (Dialer's tiles ask Android directly), SetupTileDialog and onExplain (a tile's
 * long press does its tap, the kit's SetupTileGrid), onFinish (only Start closes the guide).
 */
@Composable
fun WelcomeScreen(reopened: Boolean, onStart: (origin: Offset) -> Unit) {
    val steps = rememberSetupTiles()

    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val phoneApp = steps.first { it.id == "phoneApp" }
        if (!asked && !phoneApp.done) {
            asked = true
            phoneApp.onClick()
        }
    }

    // A tile's long press does its tap (the kit's TileFace, Modules 255bb15): no pane that only shows text.
    WelcomeContent(steps, reopened, onStart)
}

/**
 * What the guide draws from the tiles it is given, split from [WelcomeScreen] so that a picture can be taken with fixed
 * tiles, without the system checks: the mark, one line, the tiles, Start, as one block centred in the window.
 * Ported from WelcomeContent of
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/welcome/WelcomeScreen.kt#WelcomeContent
 * (after MTGA's WelcomeContent, Language's and FlorisBoard's SetupScreen, with WhatsNewKit's centred block).
 * not ported: onExplain (a tile's long press does its tap), leftText, requiredDone, requiredLeft and the BoldButton of
 * the former guide (every tile shows its own state, none is required, the round StartCookie is the one button).
 */
@Composable
internal fun WelcomeContent(tiles: List<SetupTile>, reopened: Boolean, onStart: (origin: Offset) -> Unit) {
    val steps = tiles
    // WhatsNewView's body: the scrolling content is a block centred in the window when shorter than it (the viewport is
    // the minimum height of the block). Drawn over the whole window, so it keeps clear of the system bars itself.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = maxHeight
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .widthIn(max = 720.dp).fillMaxWidth().heightIn(min = screen)
                    .windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 8.dp)
            ) {
                // The icon's own animation, as the guide played it before the tiles (the user, 2026-11-07).
                LoadingMark(size = 160.dp)
                Spacer(Modifier.height(16.dp))
                // The model of every app's guide (the user, 2026-11-08): the mark, one line saying what the app is, the
                // tiles, Start. No title, no "Welcome", no "N left": each tile shows its own state, none is required.
                Text(
                    "Calls and history",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = PageGutter)
                )
                Spacer(Modifier.height(24.dp))
                SetupTileGrid(steps)
                Spacer(Modifier.height(40.dp))
                // The panes kit's StartCookie: its morph is the library's MorphPolygonShape (start, end, progress).
                StartCookie(description = if (reopened) "Done" else "Start", onClick = onStart)
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }
    }
}
