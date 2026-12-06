package com.yaz.dialer.feature.recents

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yaz.dialer.R

/**
 * Which of the symbols for the different features of a call CallTypeIconsView draws after the call's type: video, HD,
 * Wi-Fi, assisted dialing, RTT. LineageOS Dialer's CallTypeIconsView (Apache-2.0, The Android Open Source Project, The
 * LineageOS Project), its showVideo, showHd, showWifi, showAssistedDialed and showRtt, given once by the row
 * (CallCards.kt's setPhoneCallDetails).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/CallTypeIconsView.java#CallTypeIconsView
 */
internal data class CallTypeIcons(
    val showVideo: Boolean = false,
    val showHd: Boolean = false,
    val showWifi: Boolean = false,
    val showAssistedDialed: Boolean = false,
    val showRtt: Boolean = false
)

/**
 * The symbols set up horizontally, as CallTypeIconsView's onDraw lays them: video, HD, Wi-Fi, assisted dialing, RTT in
 * that order, each the model's Material Symbol scaled to the height of the call type icons (call_type_icon_size)
 * keeping its aspect, tinted in the theme's icon colour, then the icon margin (call_log_icon_margin); the view's own
 * end margin after them (call_log_list_item.xml's call_type_icons). Nothing is drawn, and no room taken, when no
 * symbol shows. Each symbol says what it marks to TalkBack, as the row's content description says "Video call."
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/CallTypeIconsView.java#CallTypeIconsView
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/res/values/dimens.xml
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/theme/common/res/values/dimens.xml
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/res/layout/call_log_list_item.xml
 * not ported: clear, add, getCount, getCallTypeDrawable (the call's own type is the row's KindBadge, drawn before these symbols, its missed call ring kept)
 * not ported: setShowVideo, isVideoShown, setShowHd, setShowWifi, setShowAssistedDialed, setShowRtt (CallTypeIcons' values, set once by the row)
 * not ported: onMeasure (Compose's Row measures the symbols), onDraw (this function draws as it does)
 * not ported: getBitmap, getScaledBitmap (painterResource draws the vectors; Icon tints them, in place of the PorterDuff MULTIPLY filter, and sizes them)
 * not ported: useLargeIcons, largeResources (the call details' single large icon)
 */
@Composable
internal fun CallTypeIconsView(icons: CallTypeIcons, modifier: Modifier = Modifier) {
    if (!(icons.showVideo || icons.showHd || icons.showWifi || icons.showAssistedDialed || icons.showRtt)) {
        return
    }
    val resources = rememberResources()
    Row(modifier.padding(end = resources.iconMargin), verticalAlignment = Alignment.CenterVertically) {
        // If showing the video call icon, draw it scaled appropriately.
        if (icons.showVideo) {
            AddDrawable(resources.videoCall, "Video call", resources)
        }
        // If showing HD call icon, draw it scaled appropriately.
        if (icons.showHd) {
            AddDrawable(resources.hdCall, "HD call", resources)
        }
        // If showing the Wi-Fi call icon, draw it scaled appropriately.
        if (icons.showWifi) {
            AddDrawable(resources.wifiCall, "Wi-Fi call", resources)
        }
        // If showing assisted dial call icon, draw it scaled appropriately.
        if (icons.showAssistedDialed) {
            AddDrawable(resources.assistedDialedCall, "Assisted dialing", resources)
        }
        // If showing RTT call icon, draw it scaled appropriately.
        if (icons.showRtt) {
            AddDrawable(resources.rttCall, "RTT call", resources)
        }
    }
}

/** One symbol at the call type icons' height, then the icon margin: addDrawable's bounds and its caller's margin. */
@Composable
private fun AddDrawable(drawable: Painter, description: String, resources: Resources) {
    Icon(drawable, contentDescription = description, tint = resources.iconColor, modifier = Modifier.size(resources.callTypeIconSize))
    Spacer(Modifier.width(resources.iconMargin))
}

/**
 * The symbols' drawables, the theme's icon colour and the sizes, as the model's Resources holds them: the Material
 * Symbols of its quantum set, the colour Theme.getColorIcon (the theme's onSurfaceVariant), call_type_icon_size and
 * call_log_icon_margin.
 */
private class Resources(
    val videoCall: Painter,
    val hdCall: Painter,
    val wifiCall: Painter,
    val assistedDialedCall: Painter,
    val rttCall: Painter,
    val iconColor: Color,
    val callTypeIconSize: Dp,
    val iconMargin: Dp
)

@Composable
private fun rememberResources(): Resources = Resources(
    videoCall = painterResource(R.drawable.quantum_ic_videocam_vd_white_24),
    hdCall = painterResource(R.drawable.quantum_ic_hd_vd_theme_24),
    wifiCall = painterResource(R.drawable.quantum_ic_signal_wifi_4_bar_vd_theme_24),
    assistedDialedCall = painterResource(R.drawable.quantum_ic_language_vd_theme_24),
    rttCall = painterResource(R.drawable.quantum_ic_rtt_vd_theme_24),
    iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    callTypeIconSize = 12.dp,
    iconMargin = 2.dp
)
