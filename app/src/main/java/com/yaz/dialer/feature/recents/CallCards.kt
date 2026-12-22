package com.yaz.dialer.feature.recents

import android.provider.CallLog.Calls
import android.telecom.PhoneAccount
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yaz.dialer.R
import com.yaz.dialer.core.calllog.CallEntry
import com.yaz.dialer.core.calllog.CallGroup
import com.yaz.dialer.core.calllog.CallKind
import com.yaz.dialer.core.calllog.FEATURES_ASSISTED_DIALING
import com.yaz.dialer.data.calllog.CallLogCache
import com.yaz.dialer.data.calllog.TelecomUtil
import com.yaz.dialer.ui.component.LABEL_CONTRAST
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.readableOver
import com.yaz.dialer.ui.component.washedGround
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.theme.customColors
import com.yaz.dialer.ui.theme.getColorRoles
import com.yaz.dialer.ui.theme.zone

/** A card is at least this wide: its face column, a bubble of words and the call button (SMS's rule). */
internal val CARD_MIN_WIDTH = 280.dp

/** Every card is this tall at least, so the cards of a grid row stand even. */
internal val CARD_HEIGHT = 104.dp

/** The face of a person card, and the column it stands in with the name under it. */
internal val CARD_FACE_COLUMN = 80.dp

/**
 * The card's second line: the kind's glyph (KindBadge: missed red, incoming green, outgoing in the accent,
 * blocked grey), then the words: the kind's word, "×3" when the group holds several calls, ", reason" for a
 * blocked call, " (allowed)", ", 3 min 20 s" when it was answered. The time is not here: it ends the name's line
 * (CallLine). AOSP Dialer's secondary line joins type and reason in one text under the name
 * (CallLogEntryText.java,
 * https://android.googlesource.com/platform/packages/apps/Dialer/+/refs/heads/main/java/com/android/dialer/calllogutils/CallLogEntryText.java),
 * with a small call type icon before it (new_call_log_entry.xml call_type_icon); a glyph and words for each kind
 * of event as Signal's conversation list item (getThreadDisplayBody in
 * https://github.com/signalapp/Signal-Android/blob/main/app/src/main/java/org/thoughtcrime/securesms/conversationlist/ConversationListItem.java).
 * Its words wrap whole, with no line limit (point 141): no fixed height, so the largest font only makes the card
 * taller, its face and call button staying centred on it. A blocked call's
 * reason is in the secondary colour, never red. Not clickable: the card is the tap target.
 *
 * After the kind's glyph, the group's marks and under the line its account, as LineageOS's PhoneCallDetailsHelper
 * fills a call log row (Apache-2.0, The Android Open Source Project, The LineageOS Project): the video, HD, Wi-Fi,
 * assisted dialing and RTT symbols of any of its calls' features (getCallFeatures, CallTypeIconsView), then the account
 * label, "SIM 1 via 555..." when the call came through another number, in the account's own highlight colour, else the
 * secondary text colour; Telecom's label only when the phone has more than one call capable account (CallLogCache,
 * PhoneAccountUtils), wrapped whole as the call's words.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/CallCards.kt#LastCallBubble
 * not ported: Secondary2.Ellipsize (point 141)
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/PhoneCallDetailsHelper.java#setPhoneCallDetails
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogAdapter.java#L880-L915
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/res/values/dimens.xml
 * not ported: MAX_CALL_TYPE_ICONS, callCount, setDetailText (the kind's glyph is the last call's, the words count the group: ×3, ×99+)
 * not ported: setNameView (CallLine's name line), isRead's bold (CallLine bolds a group with a missed call unseen)
 */
@Composable
internal fun LastCallBubble(group: CallGroup, why: String?, allowed: Boolean, callLogCache: CallLogCache, modifier: Modifier = Modifier) {
    val call = group.first
    // Show the video, HD, Wi-Fi, assisted dialing and RTT icons if any call of the group had them.
    val callTypeIcons = getCallTypeIcons(getCallFeatures(group.calls))
    // Set the account label if it exists.
    val accountHandle = TelecomUtil.composePhoneAccountHandle(call.accountComponentName, call.accountId)
    var accountLabel = callLogCache.getAccountLabel(accountHandle)
    val viaNumber = call.viaNumber
    if (!viaNumber.isNullOrEmpty()) {
        accountLabel = if (!accountLabel.isNullOrEmpty()) {
            stringResource(R.string.call_log_via_number_phone_account, accountLabel, viaNumber)
        } else {
            stringResource(R.string.call_log_via_number, viaNumber)
        }
    }
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val blocked = call.kind == CallKind.BLOCKED
    val answered = (call.kind == CallKind.INCOMING || call.kind == CallKind.OUTGOING) && call.duration > 0
    val words = buildAnnotatedString {
        withStyle(SpanStyle(color = if (blocked) secondary else kindTint(call.kind))) { append(kindWord(call.kind)) }
        withStyle(SpanStyle(color = secondary)) {
            if (group.count > 1) append(" ${countLabel(group.count)}")
            if (blocked && why != null) append(", $why")
            if (allowed) append(" (allowed)")
            if (answered) append(", ${durationLabel(call.duration)}")
        }
    }
    Column(modifier) {
        Row(verticalAlignment = Alignment.Top) {
            KindBadge(call.kind, size = 18.dp)
            Spacer(Modifier.width(4.dp))
            // The symbols centred on the glyph's height, the words after them.
            CallTypeIconsView(callTypeIcons, Modifier.heightIn(min = 18.dp))
            Text(
                words,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
        }
        val label = accountLabel
        if (!label.isNullOrEmpty()) {
            val color = callLogCache.getAccountColor(accountHandle)
            // The accent role of the SIM's own colour (its hue at tone 40 by day, 80 by night), kept while it reads
            // on the card (its glass tint over the ground, its zone tone without glass), else the secondary text colour.
            // https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/color/MaterialColors.java#getColorRoles
            // not ported: getColorRoles (in app/src/main/java/com/yaz/dialer/ui/theme/CustomColors.kt#getColorRoles)
            // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/ZoneSurface.kt#readableOver
            // not ported: readableOver (the kit's own, called as it is)
            val glass = LocalGlass.current
            val ground = if (glass != null) {
                washedGround(glass.ground, glass.zoneTint)
            } else {
                washedGround(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.zone)
            }
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = if (color == PhoneAccount.NO_HIGHLIGHT_COLOR) {
                    secondary
                } else {
                    readableOver(ground, getColorRoles(MaterialTheme.colorScheme, color).accent, secondary, LABEL_CONTRAST)
                },
                // call_log_call_account_margin_bottom, the label's top margin under the type and date line.
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

/**
 * Determine the features which were enabled for any of the calls that make up a call log entry: CallLogAdapter's
 * getCallFeatures, the group's calls in place of the cursor's rows.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogAdapter.java#getCallFeatures
 */
internal fun getCallFeatures(calls: List<CallEntry>): Int {
    var features = 0
    for (call in calls) {
        features = features or call.features
    }
    return features
}

/**
 * The symbols setPhoneCallDetails turns on from the features: video, HD, Wi-Fi (MotorolaUtils'
 * shouldShowWifiIconInCallLog), assisted dialing (TelephonyManagerCompat.FEATURES_ASSISTED_DIALING) and RTT, each its
 * bit of the call log's FEATURES.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/PhoneCallDetailsHelper.java#setPhoneCallDetails
 * not ported: setPhoneCallDetails (its steps are LastCallBubble's above and this function's)
 */
internal fun getCallTypeIcons(features: Int): CallTypeIcons = CallTypeIcons(
    // Show the video icon if the call had video enabled.
    showVideo = (features and Calls.FEATURES_VIDEO) == Calls.FEATURES_VIDEO,
    showHd = (features and Calls.FEATURES_HD_CALL) == Calls.FEATURES_HD_CALL,
    showWifi = shouldShowWifiIconInCallLog(features),
    showAssistedDialed = (features and FEATURES_ASSISTED_DIALING) == FEATURES_ASSISTED_DIALING,
    showRtt = (features and Calls.FEATURES_RTT) == Calls.FEATURES_RTT
)

/**
 * The Wi-Fi symbol for a call over Wi-Fi: MotorolaUtils' shouldShowWifiIconInCallLog, its FEATURES_WIFI bit.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/oem/MotorolaUtils.java#shouldShowWifiIconInCallLog
 * not ported: isSupportingSprintWifiCall (the model also asks for Motorola's Sprint Wi-Fi calling app, com.motorola.sprintwfc, found only on those phones: with it the symbol would never show here)
 */
internal fun shouldShowWifiIconInCallLog(features: Int): Boolean =
    (features and Calls.FEATURES_WIFI) == Calls.FEATURES_WIFI

/**
 * A card's call button, one look wherever a card calls (Recents' cards, Helplines' cards): a round zone as large as
 * Material's minimum target, the answer's green handset. [selected] not null (a selection going) or [hidden] (a hidden
 * number) leave it greyed and inert in its place.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#CallButton
 */
@Composable
internal fun CallButton(selected: Boolean?, hidden: Boolean, callBack: () -> Unit) {
    // The call circle as large as Material's minimum target, so the whole target is the circle's own: a touch
    // beside a smaller one would land on the card first.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/InteractiveComponentSize.kt#LocalMinimumInteractiveComponentSize
    val target = LocalMinimumInteractiveComponentSize.current
    if (selected != null) {
        // A selection going: the card's own action rests, as SMS turns its cards' swipes off while
        // selecting; the button keeps its place, greyed and inert as a hidden number's below.
        ZoneSurface(shape = CircleShape, modifier = Modifier.size(target)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(AppIcons.Call, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
            }
        }
    } else if (!hidden) {
        ZoneSurface(shape = CircleShape, onClick = callBack, modifier = Modifier.size(target)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(AppIcons.Call, contentDescription = "Call", tint = customColors().answer.accent)
            }
        }
    } else {
        // A hidden number cannot be called back: the same button, greyed and inert, so every row keeps
        // its time in one column. Material 3's disabled icon: onSurface at 38 % (FilledTonalIconButtonTokens
        // DisabledColor / DisabledOpacity,
        // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FilledTonalIconButtonTokens.kt).
        ZoneSurface(shape = CircleShape, modifier = Modifier.size(target)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(AppIcons.Call, contentDescription = "Hidden number, no call back", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
            }
        }
    }
}

/**
 * A small mark on a face's bottom corner (the lock of an encrypted call): a round of the card's colour so the
 * mark reads over a photo, the icon in the accent. After SMS's FaceMark (ConversationsScreen.kt).
 */
@Composable
internal fun CallFaceMark(icon: ImageVector, description: String, modifier: Modifier = Modifier) {
    Box(contentAlignment = Alignment.Center, modifier = modifier.size(18.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)) {
        Icon(icon, contentDescription = description, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(12.dp))
    }
}

/**
 * The cards of a day (Recents) or the tiles of a row (Favorites) laid out in cells of equal width, each row as tall as
 * its tallest card (a name wrapped whole makes a card taller, its neighbours follow), the last row that is not full
 * centred: SMS's CardRow, after its SettingsScreen TileGrid (equal cells, a row of IntrinsicSize.Min whose cells fill
 * its height). [id] keys each card, as SMS's keys each conversation by its thread.
 * https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/feature/conversations/ConversationsScreen.kt#CardRow
 */
@Composable
internal fun <T> CardRow(cards: List<T>, cell: Dp, gap: Dp, id: (T) -> Any, modifier: Modifier = Modifier, card: @Composable (T, Modifier) -> Unit) {
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally)
    ) {
        cards.forEach { c -> key(id(c)) { card(c, Modifier.width(cell).fillMaxHeight()) } }
    }
}
