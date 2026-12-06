package com.yaz.dialer.feature.recents

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When "Edit before call" is offered (requests.md point 19), LineageOS's onCreateContextMenu: not for a number that
 * cannot be called (hidden, payphone or unknown presentation, an empty number, the legacy "-1", "-2", "-3"), nor for a
 * SIP address ("@", or "%40" URI-escaped); for every number that can be dialled, a short code or a sender in letters too.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogListItemViewHolder.java#L966-L1031
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumberutil/PhoneNumberHelper.java#canPlaceCallsTo
 */
class EditBeforeCallTest {

    @Test
    fun aNumberThatCanBeDialledIsOffered() {
        assertTrue(canEditBeforeCall("+33612345678", hidden = false))
        assertTrue(canEditBeforeCall("5550199", hidden = false))
        assertTrue(canEditBeforeCall("38600", hidden = false))
        assertTrue(canEditBeforeCall("AMAZON", hidden = false))
    }

    @Test
    fun aNumberThatCannotBeCalledIsNot() {
        assertFalse(canEditBeforeCall("", hidden = true))
        assertFalse(canEditBeforeCall("+33612345678", hidden = true))
        assertFalse(canEditBeforeCall("", hidden = false))
        assertFalse(canEditBeforeCall("-1", hidden = false))
        assertFalse(canEditBeforeCall("-2", hidden = false))
        assertFalse(canEditBeforeCall("-3", hidden = false))
    }

    @Test
    fun aSipAddressIsNot() {
        assertFalse(canEditBeforeCall("alice@sip.example.org", hidden = false))
        assertFalse(canEditBeforeCall("alice%40sip.example.org", hidden = false))
    }
}
