/*
 * Copyright (C) 2017 The Android Open Source Project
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
 * limitations under the License
 */

package com.yaz.dialer.feature.call

import android.text.Editable
import android.text.Spannable
import android.text.SpannableString
import android.text.method.DialerKeyListener
import android.view.KeyEvent
import android.view.View

/**
 * Key listener specialized to deal with Dtmf codes: LineageOS InCallUI's DtmfKeyListener, ported as it is.
 *
 * This listener will listen for valid Dtmf characters, and in response will inform the associated presenter of the
 * character. As an implementation of [DialerKeyListener], this class will listen for **hardware keyboard** events.
 *
 * From legacy documentation:
 * - Ignores the backspace since it is irrelevant.
 * - Allow ONLY valid DTMF characters to generate a tone and be sent as a DTMF code.
 * - All other remaining characters are handled by the superclass.
 * - This code is purely here to handle events from the hardware keyboard while the DTMF dialpad is up.
 *
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/DtmfKeyListener.java#DtmfKeyListener
 * not ported: the LogUtil lines (the app logs nothing of a call)
 */
class DtmfKeyListener(private val presenter: DialpadPresenter) : DialerKeyListener() {

    /** Overrides the characters used in [DialerKeyListener.CHARACTERS] These are the valid dtmf characters. */
    override fun getAcceptedChars(): CharArray = VALID_DTMF_CHARACTERS

    override fun backspace(view: View, content: Editable, keyCode: Int, event: KeyEvent): Boolean = false

    /**
     * Responds to keyDown events by firing a Dtmf tone, if the given event corresponds is a [VALID_DTMF_CHARACTERS].
     *
     * @return `true` if the event was handled.
     */
    override fun onKeyDown(view: View, content: Editable, keyCode: Int, event: KeyEvent): Boolean {
        if (!super.onKeyDown(view, content, keyCode, event)) {
            return false
        }

        return onKeyDown(event)
    }

    /** Version of [onKeyDown] used when a View/Editable isn't available. */
    fun onKeyDown(event: KeyEvent): Boolean {
        if (event.repeatCount != 0) {
            return false
        }

        val c = lookup(event, EMPTY_SPANNABLE).toChar()

        if (!ok(getAcceptedChars(), c)) {
            return false
        }

        presenter.processDtmf(c)
        return true
    }

    /**
     * Responds to keyUp events by stopping any playing Dtmf tone if the given event corresponds is a
     * [VALID_DTMF_CHARACTERS].
     *
     * Null events also stop the Dtmf tone.
     *
     * @return `true` if the event was handled
     */
    override fun onKeyUp(view: View, content: Editable, keyCode: Int, event: KeyEvent): Boolean {
        super.onKeyUp(view, content, keyCode, event)

        return onKeyUp(event)
    }

    /**
     * Handle individual keyup events.
     *
     * @param event is the event we are trying to stop. If this is null, then we just force-stop the last tone without
     * checking if the event is an acceptable dialer event.
     */
    fun onKeyUp(event: KeyEvent?): Boolean {
        if (event == null) {
            return true
        }

        val c = lookup(event, EMPTY_SPANNABLE).toChar()

        if (!ok(getAcceptedChars(), c)) {
            return false
        }

        presenter.stopDtmf()
        return true
    }

    private companion object {
        /** Overrides the characters used in [DialerKeyListener.CHARACTERS] These are the valid dtmf characters. */
        val VALID_DTMF_CHARACTERS = charArrayOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '#', '*')

        /**
         * Spannable used to call [DialerKeyListener.lookup], so it's not necessary to copy the implementation.
         *
         * The Spannable is only used to determine which meta keys are pressed, e.g. shift, alt, see
         * [android.text.method.MetaKeyKeyListener.getMetaState], so using a placeholder value is fine here.
         */
        val EMPTY_SPANNABLE: Spannable = SpannableString("")
    }
}
