/*
 * Copyright (C) 2006 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * sendTones and _onToneChange: lib-jitsi-meet (Apache-2.0), Copyright 8x8, Inc.
 */

package com.yaz.dialer.feature.call

import android.os.Handler
import android.os.Looper
import android.os.Message
import android.telephony.PhoneNumberUtils

/**
 * Text pasted into the in-call keypad, sent tone by tone as Android's post-dial engine sends the digits after a
 * number: LineageOS's GsmCdmaConnection (frameworks/opt/telephony), its handler, processNextPostDialChar and
 * processPostDialChar, ported over Telecom's Call: one character taken, its tone played, the next one after the tone's
 * end and the gap between tones; a pause (",") waits PAUSE_DELAY_MILLIS; a character that is neither a tone nor a pause
 * is skipped. Where the radio's sendDtmf plays a tone of its own length and answers EVENT_DTMF_DONE, Telecom's Call has
 * playDtmfTone and stopDtmfTone: [sendDtmf] starts the tone, EVENT_DTMF_DONE comes the tone's duration later, when
 * [stopDtmf] ends it. Cancelled, no message is left waiting and a tone still playing is stopped.
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_opt_telephony/lineage-23.0/src/java/com/android/internal/telephony/GsmCdmaConnection.java#processNextPostDialChar
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_opt_telephony/lineage-23.0/src/java/com/android/internal/telephony/GsmCdmaConnection.java#processPostDialChar
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_opt_telephony/lineage-23.0/src/java/com/android/internal/telephony/GsmCdmaConnection.java#MyHandler
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_opt_telephony/lineage-23.0/src/java/com/android/internal/telephony/GsmCdmaConnection.java#cancelPostDial
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_opt_telephony/lineage-23.0/src/java/com/android/internal/telephony/GsmCdmaConnection.java#setPostDialState
 * not ported: acquireWakeLock, releaseWakeLock, EVENT_WAKE_LOCK_TIMEOUT (the call screen is in front while the keypad
 * sends, nothing runs once it is gone)
 * not ported: isWait, isWild (the paste keeps only tones and pauses: a wait would need its own question)
 * not ported: postDialHandler (its own TODO: the handler no longer does anything)
 * not ported: the CDMA PAUSE state (isPhoneTypeGsm decides only the pause's length here)
 * not ported: fetchDtmfToneDelay (the gap between two tones is sendTones' interToneGap, the same on every carrier)
 */
class DtmfSequence(
    looper: Looper,
    private val sendDtmf: (Char) -> Unit,
    private val stopDtmf: () -> Unit,
    private val isPhoneTypeGsm: Boolean = true,
    /** Each character taken, as notifyPostDialListenersNextChar: the state, how many are taken, how many in all. */
    private val onPostDialChar: (state: PostDialState, next: Int, length: Int) -> Unit = { _, _, _ -> }
) {

    /** Connection.PostDialState, the states this engine goes through. */
    enum class PostDialState { NOT_STARTED, STARTED, COMPLETE, CANCELLED }

    /** One sendTones call kept while others play: _dtmfTonesQueue's entry. */
    private class Tones(val tones: String, val duration: Long, val interToneGap: Long)

    private var mPostDialString: String? = null
    private var mNextPostDialChar = 0
    var mPostDialState = PostDialState.NOT_STARTED
        private set
    private var duration = TONE_LENGTH_MS
    private var mDtmfToneDelay = INTER_TONE_GAP_MS
    private var tonePlaying = false
    private val dtmfTonesQueue = ArrayDeque<Tones>()

    private val mHandler = MyHandler(looper)

    private inner class MyHandler(l: Looper) : Handler(l) {
        override fun handleMessage(msg: Message) {
            when (msg.what) {
                EVENT_NEXT_POST_DIAL, EVENT_DTMF_DELAY_DONE, EVENT_PAUSE_DONE -> processNextPostDialChar()
                EVENT_DTMF_DONE -> {
                    // Telecom's tone ends here, where the radio's sendDtmf answers.
                    tonePlaying = false
                    stopDtmf()
                    // We may need to add a delay specified by carrier between DTMF tones that are
                    // sent out.
                    mHandler.sendMessageDelayed(mHandler.obtainMessage(EVENT_DTMF_DELAY_DONE), mDtmfToneDelay)
                }
            }
        }
    }

    /**
     * Sends DTMF tones: each [duration] long, [interToneGap] between two. While others still play, they wait their turn
     * (the sender's toneBuffer not empty: _dtmfTonesQueue), else they start at once (insertDTMF).
     * https://raw.githubusercontent.com/jitsi/lib-jitsi-meet/master/modules/RTC/TraceablePeerConnection.ts#sendTones
     * not ported: getSenders, createDTMFSender, the logger lines (the DTMF sender's lookup: Telecom's Call is the sender)
     */
    fun sendTones(tones: String, duration: Long = TONE_LENGTH_MS, interToneGap: Long = INTER_TONE_GAP_MS) {
        if (mPostDialState == PostDialState.STARTED) {
            dtmfTonesQueue.addLast(Tones(tones, duration, interToneGap))
            return
        }
        insertDTMF(tones, duration, interToneGap)
    }

    /**
     * The tones finished playing: any queued tones start.
     * https://raw.githubusercontent.com/jitsi/lib-jitsi-meet/master/modules/RTC/TraceablePeerConnection.ts#_onToneChange
     * not ported: handleSuccess, handleFailure (_createOfferOrAnswer's SDP callbacks, beside it in the file: no DTMF)
     * not ported: findTrackById (a track lookup of the peer connection: Telecom's Call is the only sender)
     */
    private fun onToneChange() {
        val next = dtmfTonesQueue.removeFirstOrNull() ?: return
        insertDTMF(next.tones, next.duration, next.interToneGap)
    }

    /** RTCDTMFSender's insertDTMF: the string sent from its first character, as the connection does once connected. */
    private fun insertDTMF(tones: String, duration: Long, interToneGap: Long) {
        mHandler.removeCallbacksAndMessages(null)
        this.duration = duration
        mDtmfToneDelay = interToneGap
        mPostDialString = tones
        mNextPostDialChar = 0
        mPostDialState = PostDialState.NOT_STARTED
        processNextPostDialChar()
    }

    fun cancelPostDial() {
        setPostDialState(PostDialState.CANCELLED)
        dtmfTonesQueue.clear()
        // Telecom's tone does not end by itself: nothing left waiting, nothing left playing.
        mHandler.removeCallbacksAndMessages(null)
        if (tonePlaying) {
            tonePlaying = false
            stopDtmf()
        }
    }

    /**
     * Performs the appropriate action for a post-dial char, but does not notify application. returns false if the
     * character is invalid and should be ignored
     */
    private fun processPostDialChar(c: Char): Boolean {
        if (PhoneNumberUtils.is12Key(c)) {
            tonePlaying = true
            sendDtmf(c)
            mHandler.sendMessageDelayed(mHandler.obtainMessage(EVENT_DTMF_DONE), duration)
        } else if (isPause(c)) {
            // From TS 22.101: upon subsequent occurrences of the separator, the UE shall pause again for 3 seconds
            // before sending any further DTMF digits.
            mHandler.sendMessageDelayed(
                mHandler.obtainMessage(EVENT_PAUSE_DONE),
                if (isPhoneTypeGsm) PAUSE_DELAY_MILLIS_GSM else PAUSE_DELAY_MILLIS_CDMA
            )
        } else {
            return false
        }

        return true
    }

    private fun processNextPostDialChar() {
        val c: Char

        if (mPostDialState == PostDialState.CANCELLED) {
            return
        }

        val postDialString = mPostDialString
        if (postDialString == null || postDialString.length <= mNextPostDialChar) {
            setPostDialState(PostDialState.COMPLETE)

            // notifyMessage.arg1 is 0 on complete
            c = 0.toChar()
        } else {
            setPostDialState(PostDialState.STARTED)

            c = postDialString[mNextPostDialChar++]

            val isValid = processPostDialChar(c)

            if (!isValid) {
                // Will call processNextPostDialChar
                mHandler.obtainMessage(EVENT_NEXT_POST_DIAL).sendToTarget()
                // Don't notify application
                return
            }
        }

        notifyPostDialListenersNextChar(c)
        if (mPostDialState == PostDialState.COMPLETE) onToneChange()
    }

    private fun notifyPostDialListenersNextChar(@Suppress("UNUSED_PARAMETER") c: Char) {
        onPostDialChar(mPostDialState, mNextPostDialChar, mPostDialString?.length ?: 0)
    }

    private fun setPostDialState(s: PostDialState) {
        mPostDialState = s
    }

    private fun isPause(c: Char): Boolean = c == PhoneNumberUtils.PAUSE

    companion object {
        //***** Event Constants
        const val EVENT_DTMF_DONE = 1
        const val EVENT_PAUSE_DONE = 2
        const val EVENT_NEXT_POST_DIAL = 3
        const val EVENT_DTMF_DELAY_DONE = 5

        //***** Constants
        const val PAUSE_DELAY_MILLIS_GSM = 3L * 1000
        const val PAUSE_DELAY_MILLIS_CDMA = 2L * 1000

        /**
         * How long a tone sounds: LineageOS's DialpadFragment's TONE_LENGTH_MS, the dialer's tone that is not held.
         * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#L126
         */
        const val TONE_LENGTH_MS = 150L

        /** sendTones' default interToneGap, 200 ms. */
        const val INTER_TONE_GAP_MS = 200L

        /** What a paste may bring to the tones: the twelve keys and the pause, as processPostDialChar takes them. */
        fun isPostDialChar(c: Char): Boolean = PhoneNumberUtils.is12Key(c) || c == PhoneNumberUtils.PAUSE
    }
}
