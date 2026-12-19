package com.yaz.dialer.feature.dialpad

import android.annotation.SuppressLint
import android.content.Context
import android.util.TypedValue
import android.widget.EditText
import android.widget.TextView

/**
 * EditText which resizes dynamically with respect to text length. LineageOS Dialer's ResizingTextEditText
 * (Apache-2.0, The Android Open Source Project, The LineageOS Project), ported as it is.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/widget/ResizingTextEditText.java#ResizingTextEditText
 * Its two sizes come from the layout's XML in the model: android:textSize, read back by getTextSize() as
 * originalTextSize, and resizing_text_min_size, read through R.styleable.ResizingText with originalTextSize as its
 * default. Here no XML inflates the widget, so the screen hands both in, in pixels, from the theme's type scale:
 * [textSize] is set first, as the XML's textSize is, then read back; [minTextSize] defaults to it as getDimension does.
 * Its base, androidx.appcompat's AppCompatEditText, is the platform's EditText here: the app takes no appcompat.
 */
@SuppressLint("AppCompatCustomView")
open class ResizingTextEditText(context: Context, textSize: Float, minTextSize: Float = textSize) : EditText(context) {

    private val originalTextSize: Int
    private val minTextSize: Int

    init {
        this.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize)
        originalTextSize = this.textSize.toInt()
        this.minTextSize = minTextSize.toInt()
    }

    override fun onTextChanged(text: CharSequence?, start: Int, lengthBefore: Int, lengthAfter: Int) {
        super.onTextChanged(text, start, lengthBefore, lengthAfter)
        ViewUtil.resizeText(this, originalTextSize, minTextSize)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        ViewUtil.resizeText(this, originalTextSize, minTextSize)
    }
}

/**
 * Provides static functions to work with views: LineageOS Dialer's ViewUtil (Apache-2.0), its resizeText alone, the
 * one ResizingTextEditText calls.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/ViewUtil.java#resizeText
 */
internal object ViewUtil {

    fun resizeText(textView: TextView, originalTextSize: Int, minTextSize: Int) {
        val paint = textView.paint
        val width = textView.width
        if (width == 0) {
            return
        }
        textView.setTextSize(TypedValue.COMPLEX_UNIT_PX, originalTextSize.toFloat())
        val ratio = width / paint.measureText(textView.text.toString())
        if (ratio <= 1.0f) {
            textView.setTextSize(
                TypedValue.COMPLEX_UNIT_PX, maxOf(minTextSize.toFloat(), originalTextSize * ratio)
            )
        }
    }
}
