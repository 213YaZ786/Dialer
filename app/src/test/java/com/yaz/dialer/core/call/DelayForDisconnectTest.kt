package com.yaz.dialer.core.call

import android.telecom.Call
import android.telecom.DisconnectCause
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Requests.md point 86: how long an ended call stays on screen, one case per cause of LineageOS InCallUI's
 * CallList#getDelayForDisconnect (Apache-2.0).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getDelayForDisconnect
 */
class DelayForDisconnectTest {

    private fun delayFor(cause: Int) = getDelayForDisconnect(Call.STATE_DISCONNECTED, cause)

    @Test fun local() = assertEquals(200, delayFor(DisconnectCause.LOCAL))

    @Test fun remote() = assertEquals(2000, delayFor(DisconnectCause.REMOTE))

    @Test fun error() = assertEquals(2000, delayFor(DisconnectCause.ERROR))

    @Test fun rejected() = assertEquals(0, delayFor(DisconnectCause.REJECTED))

    @Test fun missed() = assertEquals(0, delayFor(DisconnectCause.MISSED))

    @Test fun canceled() = assertEquals(0, delayFor(DisconnectCause.CANCELED))

    @Test fun unknown() = assertEquals(5000, delayFor(DisconnectCause.UNKNOWN))

    @Test fun busy() = assertEquals(5000, delayFor(DisconnectCause.BUSY))

    @Test fun restricted() = assertEquals(5000, delayFor(DisconnectCause.RESTRICTED))

    @Test fun other() = assertEquals(5000, delayFor(DisconnectCause.OTHER))

    @Test fun answeredElsewhere() = assertEquals(5000, delayFor(DisconnectCause.ANSWERED_ELSEWHERE))

    @Test fun callPulled() = assertEquals(5000, delayFor(DisconnectCause.CALL_PULLED))

    @Test(expected = IllegalStateException::class)
    fun notDisconnected() {
        getDelayForDisconnect(Call.STATE_ACTIVE, DisconnectCause.LOCAL)
    }
}
