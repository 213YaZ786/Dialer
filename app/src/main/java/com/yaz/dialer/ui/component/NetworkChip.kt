package com.yaz.dialer.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yaz.dialer.core.network.Protection
import com.yaz.dialer.core.network.Protocol
import com.yaz.dialer.ui.theme.customColors

/**
 * Each level of protection its colour, a tint on the surface: green protected and amber old as the theme's custom
 * colours (their accent, CustomColors.kt), neutral standard, red not protected.
 */
@Composable
fun protectionColor(protection: Protection): Color = when (protection) {
    Protection.PROTECTED -> customColors().protectedNetwork.accent
    Protection.STANDARD -> MaterialTheme.colorScheme.primary
    Protection.OLD -> customColors().oldNetwork.accent
    Protection.UNPROTECTED -> MaterialTheme.colorScheme.error
    Protection.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
}

/**
 * The call's marks before its time, as LineageOS's in-call bottom row lays them: one horizontal row, centred, the
 * work icon, the HD icon and the forward icon, each a BottomRowIcon (square, as tall as the line, in the text's colour,
 * 8 dp after it), then the text switcher (the label or the timer, [bottomTextSwitcher]). No zone and no tap: the marks
 * only say. The BottomRowIcon's 24 dp sat beside 18 sp text; here an icon is the line's height, so it grows with the
 * font as the words do. Each mark shows as BottomRow.Info says ([isWorkIconVisible], [isHdIconVisible],
 * [isForwardIconVisible]); the row's size follows the marks as the caller's box animates its content
 * (animateLayoutChanges).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/res/layout/incall_contactgrid_bottom_row.xml
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/commontheme/res/values/styles.xml#BottomRowIcon
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/BottomRow.java#Info
 * Left out of the layout: contactgrid_forwardNumber (the number stands under the name), contactgrid_spamIcon (no online
 * caller lookup, by choice).
 */
@Composable
fun ContactGridBottomRow(
    isWorkIconVisible: Boolean,
    isHdIconVisible: Boolean,
    isForwardIconVisible: Boolean,
    style: TextStyle,
    modifier: Modifier = Modifier,
    bottomTextSwitcher: @Composable () -> Unit
) {
    Row(modifier, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (isWorkIconVisible) BottomRowIcon(QuantumIcEnterprise, style)
        if (isHdIconVisible) BottomRowIcon(QuantumIcHd, style)
        if (isForwardIconVisible) BottomRowIcon(QuantumIcForward, style)
        bottomTextSwitcher()
    }
}

/** BottomRowIcon: fitCenter in its square, 8 dp after it (layout_marginEnd), tinted as the text (colorControlNormal). */
@Composable
private fun BottomRowIcon(icon: ImageVector, style: TextStyle) {
    Icon(icon, contentDescription = null, tint = style.color, modifier = Modifier.padding(end = 8.dp).size(lineHeight(style)))
}

/**
 * The network a call goes over, as words in the call's status line: "4G", "5G", "Wi-Fi calling". On Wi-Fi, its icon
 * before the words, as LineageOS's top row shows a Wi-Fi call: TopRow.getInfo gives a call on Wi-Fi the
 * quantum_ic_network_wifi icon, the top row lays the connection icon, a 10 dp space and the status text, and
 * updateTopRow shows the space only between an icon and a text. The icon is the line's height, as the bottom row's.
 * In the protection's colour only on an old or unprotected network, else in the line's own; no zone, no tap.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/res/layout/incall_contactgrid_top_row.xml
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/res/values/dimens.xml#contactgrid_connection_icon_margin_end
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/ContactGridManager.java#updateTopRow
 * not ported: updateTopRow (the View's setters, the status text's single line and marquee: the words wrap whole here; its icon and space steps are below)
 */
@Composable
fun ContactGridTopRow(protocol: Protocol, protection: Protection, style: TextStyle, modifier: Modifier = Modifier) {
    val icon = if (protocol == Protocol.WIFI) QuantumIcNetworkWifi else null
    val label = if (protocol == Protocol.WIFI) "Wi-Fi calling" else protocol.label
    val color = if (protection == Protection.OLD || protection == Protection.UNPROTECTED) protectionColor(protection) else style.color
    Row(modifier, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(lineHeight(style)))
            if (label.isNotEmpty()) Spacer(Modifier.width(ContactgridConnectionIconMarginEnd))
        }
        Text(label, style = style, color = color, modifier = Modifier.weight(1f, fill = false))
    }
}

/** contactgrid_connection_icon_margin_end. */
private val ContactgridConnectionIconMarginEnd = 10.dp

/** The height of a line of [style] (its lineHeight, else its fontSize), with the font's scale. */
@Composable
private fun lineHeight(style: TextStyle): Dp = with(LocalDensity.current) {
    (if (style.lineHeight.isSp) style.lineHeight else style.fontSize).toDp()
}

// The model's quantum icons (Material Symbols on a 960 grid), built as AppIcons builds the app's icons: one filled path,
// tinted where it is drawn.
// https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/icon/AppIcons.kt#build
private fun build(name: String, pathData: String, autoMirror: Boolean = false): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 960f,
        viewportHeight = 960f,
        autoMirror = autoMirror
    ).apply {
        addPath(
            pathData = PathParser().parsePathString(pathData).toNodes(),
            fill = SolidColor(Color.Black)
        )
    }.build()

// asd_hd_icon's enabled state (activated): quantum_ic_hd.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/res/drawable/asd_hd_icon.xml
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/assets/quantum/res/drawable/quantum_ic_hd_vd_theme_24.xml
private val QuantumIcHd: ImageVector by lazy {
    build(
        "quantum_ic_hd",
        "M240,600L300,600L300,520L380,520L380,600L440,600L440,360L380,360L380,460L300,460L300,360L240,360L240,600ZM520,600L680,600Q697,600 708.5,588.5Q720,577 720,560L720,400Q720,383 708.5,371.5Q697,360 680,360L520,360L520,600ZM580,540L580,420L660,420Q660,420 660,420Q660,420 660,420L660,540Q660,540 660,540Q660,540 660,540L580,540ZM160,800Q127,800 103.5,776.5Q80,753 80,720L80,240Q80,207 103.5,183.5Q127,160 160,160L800,160Q833,160 856.5,183.5Q880,207 880,240L880,720Q880,753 856.5,776.5Q833,800 800,800L160,800ZM160,720L800,720Q800,720 800,720Q800,720 800,720L800,240Q800,240 800,240Q800,240 800,240L160,240Q160,240 160,240Q160,240 160,240L160,720Q160,720 160,720Q160,720 160,720ZM160,720Q160,720 160,720Q160,720 160,720L160,240Q160,240 160,240Q160,240 160,240L160,240Q160,240 160,240Q160,240 160,240L160,720Q160,720 160,720Q160,720 160,720L160,720Z"
    )
}

// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/assets/quantum/res/drawable/quantum_ic_network_wifi_vd_theme_24.xml
private val QuantumIcNetworkWifi: ImageVector by lazy {
    build(
        "quantum_ic_network_wifi",
        "M480,840Q438,840 409,811Q380,782 380,740Q380,698 409,669Q438,640 480,640Q522,640 551,669Q580,698 580,740Q580,782 551,811Q522,840 480,840ZM254,614L170,528Q229,469 308.5,434.5Q388,400 480,400Q572,400 651.5,435Q731,470 790,530L706,614Q662,570 604,545Q546,520 480,520Q414,520 356,545Q298,570 254,614ZM84,444L0,360Q92,266 215,213Q338,160 480,160Q622,160 745,213Q868,266 960,360L876,444Q799,367 697.5,323.5Q596,280 480,280Q364,280 262.5,323.5Q161,367 84,444Z"
    )
}

// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/assets/quantum/res/drawable/quantum_ic_enterprise_vd_theme_24.xml
private val QuantumIcEnterprise: ImageVector by lazy {
    build(
        "quantum_ic_enterprise",
        "M480,620Q513,620 536.5,596.5Q560,573 560,540Q560,507 536.5,483.5Q513,460 480,460Q447,460 423.5,483.5Q400,507 400,540Q400,573 423.5,596.5Q447,620 480,620ZM160,840Q127,840 103.5,816.5Q80,793 80,760L80,320Q80,287 103.5,263.5Q127,240 160,240L320,240L320,160Q320,127 343.5,103.5Q367,80 400,80L560,80Q593,80 616.5,103.5Q640,127 640,160L640,240L800,240Q833,240 856.5,263.5Q880,287 880,320L880,760Q880,793 856.5,816.5Q833,840 800,840L160,840ZM160,760L800,760Q800,760 800,760Q800,760 800,760L800,320Q800,320 800,320Q800,320 800,320L160,320Q160,320 160,320Q160,320 160,320L160,760Q160,760 160,760Q160,760 160,760ZM400,240L560,240L560,160Q560,160 560,160Q560,160 560,160L400,160Q400,160 400,160Q400,160 400,160L400,240ZM160,760Q160,760 160,760Q160,760 160,760L160,320Q160,320 160,320Q160,320 160,320L160,320Q160,320 160,320Q160,320 160,320L160,760Q160,760 160,760Q160,760 160,760L160,760Z"
    )
}

// autoMirrored, as its drawable.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/assets/quantum/res/drawable/quantum_ic_forward_vd_theme_24.xml
private val QuantumIcForward: ImageVector by lazy {
    build(
        "quantum_ic_forward",
        "M640,680L583,624L767,440L583,256L640,200L880,440L640,680ZM80,760L80,600Q80,517 138.5,458.5Q197,400 280,400L527,400L383,256L440,200L680,440L440,680L383,624L527,480L280,480Q230,480 195,515Q160,550 160,600L160,760L80,760Z",
        autoMirror = true
    )
}
