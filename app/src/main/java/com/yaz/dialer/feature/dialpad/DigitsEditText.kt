package com.yaz.dialer.feature.dialpad

import android.content.Context
import android.graphics.Rect
import android.text.InputType
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager

/**
 * EditText which suppresses IME show up. LineageOS Dialer's DigitsEditText (Apache-2.0, The Android Open Source
 * Project, The LineageOS Project), ported as it is: the dialpad's digits, which the keys, Delete and Android's own
 * text toolbar edit (its long press: Paste, Cut, Copy, Select all), never the soft keyboard.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DigitsEditText.java#DigitsEditText
 * Its constructor takes the layout's AttributeSet in the model; here the sizes the XML gives (ResizingTextEditText).
 */
class DigitsEditText(context: Context, textSize: Float, minTextSize: Float) :
    ResizingTextEditText(context, textSize, minTextSize) {

    init {
        inputType = inputType or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        showSoftInputOnFocus = false
    }

    override fun onFocusChanged(focused: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(focused, direction, previouslyFocusedRect)
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager?
        if (imm != null && imm.isActive(this)) {
            imm.hideSoftInputFromWindow(applicationWindowToken, 0)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val ret = super.onTouchEvent(event)
        // Must be done after super.onTouchEvent()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager?
        if (imm != null && imm.isActive(this)) {
            imm.hideSoftInputFromWindow(applicationWindowToken, 0)
        }
        return ret
    }
}
