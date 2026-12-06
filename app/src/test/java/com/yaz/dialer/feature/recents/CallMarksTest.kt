package com.yaz.dialer.feature.recents

import android.provider.CallLog.Calls
import com.yaz.dialer.core.calllog.CallEntry
import com.yaz.dialer.core.calllog.CallKind
import com.yaz.dialer.core.calllog.FEATURES_ASSISTED_DIALING
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Requests.md point 30: the marks after a call's type, as LineageOS Dialer's PhoneCallDetailsHelper turns them on from
 * the call log's FEATURES (Apache-2.0): video, HD, Wi-Fi, assisted dialing and RTT, each its own bit, and any call of
 * the group carrying one (CallLogAdapter's getCallFeatures).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/PhoneCallDetailsHelper.java#setPhoneCallDetails
 */
class CallMarksTest {

    private fun call(id: Long, features: Int) =
        CallEntry(id, "0612345678", null, CallKind.INCOMING, id * 1000, 60, false, null, false, features = features)

    @Test
    fun noFeatureNoMark() {
        assertEquals(CallTypeIcons(), getCallTypeIcons(0))
    }

    @Test
    fun eachBitItsMark() {
        assertEquals(CallTypeIcons(showVideo = true), getCallTypeIcons(Calls.FEATURES_VIDEO))
        assertEquals(CallTypeIcons(showHd = true), getCallTypeIcons(Calls.FEATURES_HD_CALL))
        assertEquals(CallTypeIcons(showWifi = true), getCallTypeIcons(Calls.FEATURES_WIFI))
        assertEquals(CallTypeIcons(showAssistedDialed = true), getCallTypeIcons(FEATURES_ASSISTED_DIALING))
        assertEquals(CallTypeIcons(showRtt = true), getCallTypeIcons(Calls.FEATURES_RTT))
    }

    @Test
    fun bitsTogetherAllTheirMarks() {
        assertEquals(
            CallTypeIcons(showHd = true, showWifi = true),
            getCallTypeIcons(Calls.FEATURES_HD_CALL or Calls.FEATURES_WIFI)
        )
    }

    @Test
    fun otherBitsShowNothing() {
        // Pulled externally and volte are no marks of the row.
        assertEquals(CallTypeIcons(), getCallTypeIcons(Calls.FEATURES_PULLED_EXTERNALLY or Calls.FEATURES_VOLTE))
    }

    @Test
    fun wifiMarkIsTheWifiBit() {
        assertTrue(shouldShowWifiIconInCallLog(Calls.FEATURES_WIFI))
        assertTrue(shouldShowWifiIconInCallLog(Calls.FEATURES_WIFI or Calls.FEATURES_HD_CALL))
        assertFalse(shouldShowWifiIconInCallLog(Calls.FEATURES_HD_CALL))
        assertFalse(shouldShowWifiIconInCallLog(0))
    }

    @Test
    fun anyCallOfTheGroupCounts() {
        val calls = listOf(call(1, Calls.FEATURES_HD_CALL), call(2, 0), call(3, Calls.FEATURES_VIDEO))
        assertEquals(Calls.FEATURES_HD_CALL or Calls.FEATURES_VIDEO, getCallFeatures(calls))
        assertEquals(0, getCallFeatures(listOf(call(1, 0))))
        assertEquals(0, getCallFeatures(emptyList()))
    }
}
