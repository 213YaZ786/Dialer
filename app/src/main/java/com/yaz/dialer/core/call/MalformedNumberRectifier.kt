package com.yaz.dialer.core.call

import android.telephony.PhoneNumberUtils

/**
 * Fix common malformed number before it is dialed. Rewrite the number to the first handler that can
 * handle it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/precall/impl/MalformedNumberRectifier.java#MalformedNumberRectifier
 * (Apache-2.0)
 *
 * not ported: requiresUi (Dialer has no precall chain: the one action is called in Dialing.call)
 * not ported: runWithUi (no PreCallCoordinator here)
 * not ported: onDiscard (empty in the model, no chain to discard)
 * not ported: runWithoutUi (its tel: scheme check and CallIntentBuilder Uri left out: Dialing.call gives the
 * number as text and builds the tel: Uri itself; its handler loop is rectify below, step for step)
 * Also left out: the PreCallAction interface, the Dagger-given handler list (fixed here), the Context of handle
 * (no handler reads it).
 */
object MalformedNumberRectifier {

    /** Handler for individual rules. */
    fun interface MalformedNumberHandler {

        /** @return the number to be corrected to, null when the handler does not apply. */
        fun handle(number: String): String?
    }

    private val handlers: List<MalformedNumberHandler> = listOf(UkRegionPrefixInInternationalFormatHandler)

    /** runWithoutUi's loop: the first handler with a result wins, else the number as it is. */
    fun rectify(number: String): String {
        for (handler in handlers) {
            val result = handler.handle(number)
            if (result != null) {
                return result
            }
        }
        return number
    }

    /**
     * It is customary in UK to present numbers as "+44 (0) xx xxxx xxxx". This is actually a amalgam of
     * international (+44 xx xxxx xxxx) and regional (0xx xxxx xxxx) format, and is in fact invalid. It
     * might be rejected depending on the carrier.
     *
     * This removes the "0" region code prefix if the first dialable digits are "+440". UK short codes and
     * region codes in international format will never start with a 0.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/precall/impl/UkRegionPrefixInInternationalFormatHandler.java#handle
     * (Apache-2.0). not ported: its LogUtil line.
     */
    object UkRegionPrefixInInternationalFormatHandler : MalformedNumberHandler {

        private const val MALFORMED_PREFIX = "+440"

        override fun handle(number: String): String? {
            if (!PhoneNumberUtils.normalizeNumber(number).startsWith(MALFORMED_PREFIX)) {
                return null
            }

            // libPhoneNumber is not used because we want to keep post dial digits, and this is on the main
            // thread.
            val convertedNumber = PhoneNumberUtils.convertKeypadLettersToDigits(number)
            val result = StringBuilder()
            var prefixPosition = 0
            for (i in convertedNumber.indices) {
                val c = convertedNumber[i]
                if (c != MALFORMED_PREFIX[prefixPosition]) {
                    result.append(c)
                    continue
                }
                prefixPosition++
                if (prefixPosition == MALFORMED_PREFIX.length) {
                    result.append(convertedNumber.substring(i + 1))
                    break
                }
                result.append(c)
            }
            return result.toString()
        }
    }
}
