package com.yaz.dialer.feature.call

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * The pasted tones' engine on Robolectric's paused main looper, its clock moved by hand (ShadowLooper's idleFor runs
 * every message due within the time given, the clock advanced to each): the order of the tones, each 150 ms long and
 * 200 ms apart, the comma's 3 s pause (GsmCdmaConnection's PAUSE_DELAY_MILLIS_GSM), the end; then a cancel in the
 * middle of a tone stops it and nothing more is sent.
 * https://raw.githubusercontent.com/robolectric/robolectric/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowLooper.java#idleFor
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_opt_telephony/lineage-23.0/src/java/com/android/internal/telephony/GsmCdmaConnection.java#processNextPostDialChar
 * not ported: idleFor (Robolectric's own, called as it is), processNextPostDialChar (DtmfSequence's, tested here)
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class DtmfSequenceTest {

    private val events = mutableListOf<String>()
    private var start = 0L

    private fun at() = SystemClock.uptimeMillis() - start

    private fun newSequence() = DtmfSequence(
        Looper.getMainLooper(),
        sendDtmf = { c -> events += "play $c at ${at()}" },
        stopDtmf = { events += "stop at ${at()}" },
        onPostDialChar = { state, _, _ -> if (state == DtmfSequence.PostDialState.COMPLETE) events += "complete at ${at()}" }
    )

    private fun idleFor(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    @Test
    fun tonesInOrderWithThePause() {
        val sequence = newSequence()
        start = SystemClock.uptimeMillis()
        sequence.sendTones("12,3")
        idleFor(5000)
        assertEquals(
            listOf(
                "play 1 at 0", "stop at 150",
                "play 2 at 350", "stop at 500",
                "play 3 at 3700", "stop at 3850",
                "complete at 4050"
            ),
            events
        )
        assertEquals(DtmfSequence.PostDialState.COMPLETE, sequence.mPostDialState)
    }

    @Test
    fun cancelStopsTheToneAndTheRest() {
        val sequence = newSequence()
        start = SystemClock.uptimeMillis()
        sequence.sendTones("123")
        idleFor(400)
        sequence.cancelPostDial()
        idleFor(5000)
        assertEquals(listOf("play 1 at 0", "stop at 150", "play 2 at 350", "stop at 400"), events)
        assertEquals(DtmfSequence.PostDialState.CANCELLED, sequence.mPostDialState)
    }

    @Test
    fun tonesSentWhileOthersPlayWaitTheirTurn() {
        val sequence = newSequence()
        start = SystemClock.uptimeMillis()
        sequence.sendTones("1")
        sequence.sendTones("2")
        idleFor(2000)
        assertEquals(
            listOf("play 1 at 0", "stop at 150", "complete at 350", "play 2 at 350", "stop at 500", "complete at 700"),
            events
        )
    }

    @Test
    fun onlyTonesAndPausesArePasted() {
        assertEquals("12,3*#", "a1-2 ,3*#+".filter(DtmfSequence::isPostDialChar))
    }
}
