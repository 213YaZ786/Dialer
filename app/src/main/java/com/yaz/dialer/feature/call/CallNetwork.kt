package com.yaz.dialer.feature.call

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.network.CellProtection
import com.yaz.dialer.core.network.CellWatch
import com.yaz.dialer.core.network.NetworkAlert
import com.yaz.dialer.core.network.Protection
import com.yaz.dialer.core.network.Protocol
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.ScreenBanner
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.icon.AppIcons
import org.koin.compose.koinInject

/**
 * The network a phone call goes over, from the call's own SIM; null when
 * the phone network has nothing to do with it (an encrypted call goes
 * over the internet) or when it is not known.
 */
@Composable
fun callProtocol(call: CallInfo): Protocol? {
    if (call.encrypted || call.phase == CallPhase.ENDED) return null
    if (call.wifi) return Protocol.WIFI
    val cell: CellWatch = koinInject()
    val sims by cell.sims.collectAsState()
    val sim = sims.firstOrNull { it.subId == call.subId } ?: sims.firstOrNull { it.isDefaultVoice } ?: sims.firstOrNull()
    return sim?.forCalls?.takeIf { it != Protocol.NONE }
}

/**
 * The call's network going onto 2G, or back from it, as it happens: each
 * change once, null otherwise. [onChange] runs with each one.
 */
@Composable
fun rememberNetworkChange(call: CallInfo, protocol: Protocol?, onChange: (NetworkAlert.Change) -> Unit = {}): NetworkAlert.Change? {
    var before by remember(call.id) { mutableStateOf<Protection?>(null) }
    var change by remember(call.id) { mutableStateOf<NetworkAlert.Change?>(null) }
    val now = protocol?.let(CellProtection::protectionOf)
    LaunchedEffect(call.id, now) {
        if (now == null) return@LaunchedEffect
        NetworkAlert.change(before, now)?.let {
            change = it
            onChange(it)
        }
        before = now
    }
    return change
}

/**
 * The call on 2G, at the top of the call screen in its column (the content under it moves down, nothing is covered):
 * the notice of [TwoGNotice] while the call's network is 2G, felt as a refusal when the call goes onto it and as done
 * when it comes back (rememberNetworkChange, as the banner had it). It opens and closes on the theme's expressive
 * scheme as the banner did: the height on its default spatial spring, the fades on its effects specs.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallNetwork.kt#NetworkAlertBanner
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
 * not ported: its timed close (10 s, 2.5 s) and the green "Back on" notice: the notice stays while the call is on 2G
 * not ported: its slide, scale and AnimatedContent between two alerts (one notice in the column now)
 * not ported: expressive (the theme's MotionScheme.expressive(), Theme.kt)
 * The banner as it was, its change watcher held by the screen that shows it (CallScreen, once per call, point 152):
 * composed all call, it closes through its own exit when the call ends (the protocol null then) and while [visible]
 * is false (the keypad open), never leaving the composition, so closing the keypad brings it back with no new haptic.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallNetwork.kt#NetworkAlertBanner
 * not ported: rememberNetworkChange (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallScreen)
 */
@Composable
fun NetworkAlertBanner(call: CallInfo, protocol: Protocol?, modifier: Modifier = Modifier, visible: Boolean = true) {
    val down = protocol?.let(CellProtection::protectionOf) == Protection.UNPROTECTED
    val motionScheme = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = down && visible,
        modifier = modifier,
        enter = fadeIn(motionScheme.defaultEffectsSpec()) + expandVertically(motionScheme.defaultSpatialSpec(), expandFrom = Alignment.Top),
        exit = fadeOut(motionScheme.fastEffectsSpec()) + shrinkVertically(motionScheme.defaultSpatialSpec())
    ) {
        Alert("2G, this call can be listened to")
    }
}

/**
 * The one 2G notice of the call screen and the dialpad: the kit's ScreenBanner as it is, its title the notice's one
 * line, the warning icon in its leading slot (the trailing one left empty keeps the line centred), then the banner's
 * old action under it, the kit's QuietButton "Turn off 2G" opening Android's SIM settings (an installed app cannot
 * switch 2G off itself).
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/ScreenBanner.kt#ScreenBanner
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallNetwork.kt#Alert
 * not ported: ScreenBanner (the kit's own, called as it is), BannerAction (an action of words here, under the line)
 * not ported: Alert's pane, its beat, its second line and its close on tap (one line in the page's flow now)
 */
@Composable
fun Alert(line: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenBanner(
            title = line,
            leading = { Icon(AppIcons.Warning, contentDescription = "Warning", tint = MaterialTheme.colorScheme.error) }
        )
        QuietButton(onClick = {
            haptics.tick()
            turnOff2G(context)
        }) {
            Text("Turn off 2G")
        }
    }
}

/**
 * Android's page where 2G is switched off (Android 14's network security page, else the SIM's network page), as the
 * banner's "Turn off 2G" opened it.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallNetwork.kt#Alert
 */
fun turnOff2G(context: Context) {
    for (action in listOf("android.settings.CELLULAR_NETWORK_SECURITY", Settings.ACTION_NETWORK_OPERATOR_SETTINGS)) {
        if (runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) break
    }
}
