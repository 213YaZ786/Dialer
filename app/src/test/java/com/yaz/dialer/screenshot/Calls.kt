package com.yaz.dialer.screenshot

import android.provider.CallLog
import com.yaz.dialer.core.calllog.CallEntry
import com.yaz.dialer.core.calllog.CallKind
import com.yaz.dialer.core.calllog.FEATURES_ASSISTED_DIALING
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.core.dial.T9

/**
 * The fixed people and calls every picture draws, as Frontr's PostCardScreenshotTest hands fixed posts to the real
 * card, dated from the clock
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/PostCardScreenshotTest.kt#PostCardScreenshotTest
 * The edge cases of a list of people and calls (YAZ's note): a very long name, an Arabic name, a number with no name,
 * a number of another country, a hidden number, a sender in letters, a short code, ×99+ missed calls, a call over an
 * hour, a blocked sales call. No photo: each face is the app's monogram, never a face.
 */
internal object Calls {

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR

    private fun person(id: Long, name: String, number: String, starred: Boolean = false) =
        PhoneEntry(contactId = id, name = name, number = number, digits = T9.clean(number), photo = null, starred = starred)

    const val LONG_NUMBER = "+33612345678"
    const val ARABIC_NUMBER = "+213551234567"
    const val SALES_NUMBER = "+33162123456"

    /** The phone's contacts: three favourites, one of them the longest name, one in Arabic. */
    val people = listOf(
        person(1, "Marie-Christine Delacroix-Beaumont de la Tour-d'Auvergne", LONG_NUMBER, starred = true),
        person(2, "يوسف بن علي", ARABIC_NUMBER, starred = true),
        person(3, "Joëlle Martin", "+33698765432"),
        person(4, "Valentina Ivanova", "+79161234567", starred = true),
        person(5, "Kenji Watanabe", "+819012345678"),
        person(6, "Amazigh Ait Ali", "+213661234567"),
        person(7, "Sofia Rossi", "+393331234567"),
        person(8, "Bob", "5550199")
    )

    private fun call(
        id: Long, number: String, kind: CallKind, ago: Long, duration: Long = 0, isNew: Boolean = false,
        name: String? = null, hidden: Boolean = false, blockReason: Int = 0, screenedBy: String? = null,
        sim: String? = null, features: Int = 0, via: String? = null
    ) = CallEntry(
        id = id, number = number, cachedName = name, kind = kind, date = FIXED_NOW - ago, duration = duration,
        isNew = isNew, location = null, hidden = hidden, blockReason = blockReason, screenedBy = screenedBy,
        accountComponentName = sim?.let { SIM_SERVICE }, accountId = sim, features = features, viaNumber = via
    )

    /** The SIMs' connection service, as the call log names a call's account (PHONE_ACCOUNT_COMPONENT_NAME). */
    const val SIM_SERVICE = "com.android.phone/com.android.services.telephony.TelephonyConnectionService"

    /**
     * Calls over two SIMs ("1" and "2") with the features the call log keeps (requests.md point 30): HD over Wi-Fi, a
     * video call, a call with no feature, RTT yesterday, an assisted dialing call and one that came through another
     * number, older; today, yesterday and older, so each day header shows once. Fixed calls handed to the real list,
     * as Frontr's PostCardScreenshotTest hands fixed posts to the real card.
     * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/PostCardScreenshotTest.kt#PostCardScreenshotTest
     */
    fun simLog(): List<CallEntry> = listOf(
        call(1, "+33698765432", CallKind.INCOMING, 20 * MINUTE, duration = 300, name = "Joëlle Martin", sim = "1",
            features = CallLog.Calls.FEATURES_HD_CALL or CallLog.Calls.FEATURES_WIFI),
        call(2, "+79161234567", CallKind.OUTGOING, 2 * HOUR, duration = 95, name = "Valentina Ivanova", sim = "2",
            features = CallLog.Calls.FEATURES_VIDEO or CallLog.Calls.FEATURES_HD_CALL),
        call(3, "+33611223344", CallKind.MISSED, 3 * HOUR, sim = "1"),
        call(4, "+393331234567", CallKind.OUTGOING, DAY + 2 * HOUR, duration = 40, name = "Sofia Rossi", sim = "2",
            features = CallLog.Calls.FEATURES_RTT),
        call(5, "+819012345678", CallKind.OUTGOING, 3 * DAY, duration = 610, name = "Kenji Watanabe", sim = "1",
            features = FEATURES_ASSISTED_DIALING),
        call(6, "+213661234567", CallKind.INCOMING, 5 * DAY, duration = 75, name = "Amazigh Ait Ali", sim = "2",
            via = "+33123456789")
    )

    /**
     * The call log, newest first. [screener] is the app's own package (with ".debug" in a debug build), so the sales
     * call reads as turned away by Dialer itself.
     */
    fun log(screener: String): List<CallEntry> = listOf(
        call(1, LONG_NUMBER, CallKind.INCOMING, 20 * MINUTE, duration = 3725, name = "Marie-Christine Delacroix-Beaumont de la Tour-d'Auvergne"),
        call(2, SALES_NUMBER, CallKind.BLOCKED, 45 * MINUTE, blockReason = CallLog.Calls.BLOCK_REASON_CALL_SCREENING_SERVICE, screenedBy = screener),
        call(3, "", CallKind.MISSED, HOUR, isNew = true, hidden = true),
        call(4, ARABIC_NUMBER, CallKind.OUTGOING, 2 * HOUR, duration = 340, name = "يوسف بن علي"),
        call(5, "AMAZON", CallKind.INCOMING, 3 * HOUR, duration = 42),
        call(6, "38600", CallKind.OUTGOING, 4 * HOUR, duration = 75)
    ) + (0 until 100).map { i ->
        // A hundred missed calls in a row from one number: one line, ×99+.
        call(100L + i, "+819012345678", CallKind.MISSED, 5 * HOUR + i * MINUTE, isNew = true, name = "Kenji Watanabe")
    } + listOf(
        call(7, "+33611223344", CallKind.MISSED, DAY + 2 * HOUR),
        call(8, "+14155550123", CallKind.INCOMING, DAY + 5 * HOUR, duration = 610),
        call(9, LONG_NUMBER, CallKind.OUTGOING, 2 * DAY, duration = 128, name = "Marie-Christine Delacroix-Beaumont de la Tour-d'Auvergne"),
        call(10, ARABIC_NUMBER, CallKind.INCOMING, 3 * DAY, duration = 905, name = "يوسف بن علي"),
        call(11, ARABIC_NUMBER, CallKind.MISSED, 4 * DAY, name = "يوسف بن علي"),
        call(12, "+33698765432", CallKind.OUTGOING, 6 * DAY, duration = 61, name = "Joëlle Martin"),
        call(13, "+33698765432", CallKind.INCOMING, 9 * DAY, duration = 233, name = "Joëlle Martin"),
        call(14, "5550199", CallKind.REJECTED, 20 * DAY, name = "Bob")
    )
}
