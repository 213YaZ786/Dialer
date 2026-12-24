package com.yaz.dialer.feature.recents

import android.content.Context
import android.provider.CallLog
import android.text.format.DateFormat
import com.yaz.dialer.core.call.PrefixRules
import com.yaz.dialer.core.calllog.CallEntry
import com.yaz.dialer.data.settings.BlockedPrefix
import com.yaz.dialer.core.dial.SalesCalls
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.yaz.dialer.core.calllog.CallKind
import com.yaz.dialer.ui.theme.customColors
import com.yaz.dialer.ui.icon.AppIcons
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Today's date in the phone's zone, as OpenJDK's LocalDate.now(Clock): the clock's instant read once, taken as a date
 * in the clock's zone (ofInstant). The instant is System.currentTimeMillis, the time Robolectric's
 * ShadowSystem.currentTimeMillis fixes in our instrumented package, so every day label reads the tests' clock;
 * java.time's own now() reads the JDK's clock, which Robolectric never sees.
 * https://raw.githubusercontent.com/openjdk/jdk/master/src/java.base/share/classes/java/time/LocalDate.java#now
 * (GPL-2.0 with the Classpath exception: only the mechanism, nothing copied)
 */
fun today(): LocalDate = Instant.ofEpochMilli(System.currentTimeMillis()).atZone(ZoneId.systemDefault()).toLocalDate()

/** How a day reads above its calls: Today, Yesterday, Monday, 12 September. */
fun dayLabel(day: LocalDate, today: LocalDate = today()): String = when {
    day == today -> "Today"
    day == today.minusDays(1) -> "Yesterday"
    day.isAfter(today.minusDays(7)) -> day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
    day.year == today.year -> day.format(DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault()))
    else -> day.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault()))
}

/**
 * Recents' day groups, LineageOS Dialer's CallLogGroupBuilder (Apache-2.0, The Android Open Source Project): the calls
 * which occurred "Today", "Yesterday", or "Older" (Recents' headers, getGroupDescription), and DAY_GROUP_NONE when
 * there is no previous day group (the start of the list).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogGroupBuilder.java#L45-L56
 */
const val DAY_GROUP_NONE = -1
/** Day grouping for calls which occurred today. */
const val DAY_GROUP_TODAY = 0
/** Day grouping for calls which occurred yesterday. */
const val DAY_GROUP_YESTERDAY = 1
/** Day grouping for calls which occurred before last week. */
const val DAY_GROUP_OTHER = 2

/**
 * Given a call date and the current date, determine which date group the call belongs in: CallLogGroupBuilder's
 * getDayGroup on contacts' DateUtils.getDayDifference. The model's TIME_ZONE is ZoneId.systemDefault() read once
 * when its class loads; here [timeZone] is read at each call by default, so a zone changed while the app runs moves the
 * groups with it, as today() reads it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogGroupBuilder.java#getDayGroup
 *
 * @param date The call date.
 * @param now The current date.
 * @return The date group the call belongs in.
 */
fun getDayGroup(date: Long, now: Long, timeZone: ZoneId = ZoneId.systemDefault()): Int {
    val days = getDayDifference(timeZone, date, now)

    return if (days == 0) {
        DAY_GROUP_TODAY
    } else if (days == 1) {
        DAY_GROUP_YESTERDAY
    } else {
        DAY_GROUP_OTHER
    }
}

/**
 * Determine the difference, in days between two dates: the absolute number of calendar days between their dates in
 * [timeZone].
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/util/DateUtils.java#getDayDifference
 */
fun getDayDifference(timeZone: ZoneId, date1: Long, date2: Long): Int {
    val localDate1 = Instant.ofEpochMilli(date1).atZone(timeZone).toLocalDate()
    val localDate2 = Instant.ofEpochMilli(date2).atZone(timeZone).toLocalDate()
    return abs(ChronoUnit.DAYS.between(localDate2, localDate1).toInt())
}

/** The time of day, in 24 hours or with AM and PM as the phone is set. */
fun timeLabel(context: Context, millis: Long): String = DateFormat.getTimeFormat(context).format(Date(millis))

/** 45 s, 3 min 20 s, 1 h 05 min; a negative duration reads 0 s. */
fun durationLabel(seconds: Long): String {
    val s = seconds.coerceAtLeast(0)
    return when {
        s < 60 -> "$s s"
        s < 3600 -> if (s % 60 == 0L) "${s / 60} min" else "${s / 60} min ${s % 60} s"
        else -> "%d h %02d min".format(java.util.Locale.ROOT, s / 3600, (s % 3600) / 60)
    }
}

/**
 * "×3" for a group of calls, "×99+" from a hundred on so a long run never widens the line: Material's badge
 * cut at its maxCharacterCount with a "+" (BadgeDrawable, DEFAULT_EXCEED_MAX_BADGE_NUMBER_SUFFIX,
 * https://github.com/material-components/material-components-android/blob/master/lib/java/com/google/android/material/badge/BadgeDrawable.java).
 */
fun countLabel(count: Int): String = if (count > 99) "×99+" else "×$count"

fun kindLabel(kind: CallKind): String = when (kind) {
    CallKind.INCOMING -> "Incoming call"
    CallKind.OUTGOING -> "Outgoing call"
    CallKind.MISSED -> "Missed call"
    CallKind.REJECTED -> "Declined call"
    CallKind.BLOCKED -> "Blocked call"
    CallKind.VOICEMAIL -> "Voicemail"
}

fun kindIcon(kind: CallKind): ImageVector = when (kind) {
    CallKind.INCOMING -> AppIcons.ArrowIn
    CallKind.OUTGOING -> AppIcons.ArrowOut
    CallKind.MISSED -> AppIcons.Missed
    CallKind.REJECTED -> AppIcons.CallEnd
    CallKind.BLOCKED -> AppIcons.Block
    CallKind.VOICEMAIL -> AppIcons.Voicemail
}

/** The short word under a name: what the last call of the line was. */
fun kindWord(kind: CallKind): String = when (kind) {
    CallKind.INCOMING -> "Incoming"
    CallKind.OUTGOING -> "Outgoing"
    CallKind.MISSED -> "Missed"
    CallKind.REJECTED -> "Declined"
    CallKind.BLOCKED -> "Blocked"
    CallKind.VOICEMAIL -> "Voicemail"
}

/**
 * Why a blocked call was blocked, in two or three words after "Blocked".
 * The call log keeps one system reason (CallLog.Calls.BLOCK_REASON_*,
 * https://developer.android.com/reference/android/provider/CallLog.Calls#BLOCK_REASON_CALL_SCREENING_SERVICE),
 * and for a screening app only that it was one, so what this app turned
 * away is told from the number: hidden, in a sales range, else faked.
 */
fun blockedWhy(
    reason: Int, ours: Boolean, hidden: Boolean, salesRange: Boolean, otherApp: String? = null, prefix: String? = null
): String? = when (reason) {
    CallLog.Calls.BLOCK_REASON_CALL_SCREENING_SERVICE -> when {
        !ours -> otherApp?.let { "by $it" } ?: "screening app"
        hidden -> "hidden number"
        // Screening checks the user's prefixes before the sales ranges.
        prefix != null -> "prefix $prefix"
        salesRange -> "sales call"
        else -> "faked number"
    }
    CallLog.Calls.BLOCK_REASON_BLOCKED_NUMBER -> "blocked number"
    CallLog.Calls.BLOCK_REASON_UNKNOWN_NUMBER -> "unknown number"
    CallLog.Calls.BLOCK_REASON_RESTRICTED_NUMBER -> "hidden number"
    CallLog.Calls.BLOCK_REASON_PAY_PHONE -> "payphone"
    CallLog.Calls.BLOCK_REASON_NOT_IN_CONTACTS -> "not in contacts"
    else -> null
}

/** [blockedWhy] for a line of the log. */
fun blockedWhy(context: Context, call: CallEntry, prefixes: List<BlockedPrefix> = emptyList()): String? {
    if (call.kind != CallKind.BLOCKED) return null
    val country = SalesCalls.country(context)
    // The prefix as the user's country writes a number, never the raw "+3328103": DialFormat's AsYouTypeFormatter
    // (libphonenumber), fed the label's digits; a label that is not a plain number stays as typed.
    val prefix = if (call.hidden) null else PrefixRules.match(prefixes, call.number, country)?.label?.let { label ->
        val digits = label.filterNot(Char::isWhitespace)
        val plain = digits.isNotEmpty() && digits.withIndex().all { (i, c) -> c in '0'..'9' || (c == '+' && i == 0) }
        if (plain) com.yaz.dialer.feature.dialpad.DialFormat.asYouType(digits, country.orEmpty().ifEmpty { "ZZ" }) else label
    }
    val ours = call.screenedBy == context.packageName
    val other = if (ours || call.screenedBy == null) null else runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(call.screenedBy, 0)).toString()
    }.getOrNull()
    return blockedWhy(
        call.blockReason, ours, call.hidden,
        salesRange = !call.hidden && SalesCalls.isSalesCall(call.number, country),
        otherApp = other,
        prefix = prefix
    )
}

/**
 * Each kind of call its own colour, read before the words: missed in red,
 * answered in green, placed in the accent, turned away in grey.
 */
@Composable
fun kindTint(kind: CallKind): Color = when (kind) {
    CallKind.MISSED -> com.yaz.dialer.ui.glass.LocalGlass.current?.errorTint ?: MaterialTheme.colorScheme.error
    CallKind.INCOMING -> customColors().answer.accent
    CallKind.OUTGOING -> MaterialTheme.colorScheme.primary
    CallKind.VOICEMAIL -> MaterialTheme.colorScheme.tertiary
    CallKind.REJECTED, CallKind.BLOCKED -> MaterialTheme.colorScheme.onSurfaceVariant
}
