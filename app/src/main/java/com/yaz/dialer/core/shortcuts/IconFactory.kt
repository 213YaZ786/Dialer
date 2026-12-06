package com.yaz.dialer.core.shortcuts

import android.content.Context
import android.content.pm.ShortcutInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Paint.Align
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.net.Uri
import android.provider.ContactsContract
import android.text.TextUtils
import android.util.TypedValue
import androidx.annotation.WorkerThread
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.toArgb
import com.yaz.dialer.R
import java.io.InputStream

/**
 * Constructs the icons for dialer shortcuts. LineageOS Dialer's IconFactory (Apache-2.0, The Android Open Source
 * Project).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/shortcuts/IconFactory.java#IconFactory
 * The photo is the one Android's contacts provider gives back (decoded and re-encoded by it, as every contact photo the
 * app shows); without one, the letter tile.
 */
internal open class IconFactory(private val context: Context) {

    /**
     * Creates an icon for the provided [DialerShortcut].
     *
     * The icon is a circle which contains a photo of the contact associated with the shortcut, if available. If a
     * photo is not available, a circular colored icon with a single letter is instead created, where the letter is
     * the first letter of the contact's name. If the contact has no name, a default colored "anonymous" avatar is
     * used.
     *
     * These icons should match exactly the favorites tiles in the starred tab of the dialer application, except that
     * they are circular instead of rectangular.
     */
    @WorkerThread
    fun create(shortcut: DialerShortcut): Icon {
        return create(shortcut.getLookupUri(), shortcut.getDisplayName(), shortcut.getLookupKey())
    }

    /** Same as [create], but accepts a [ShortcutInfo]. */
    @WorkerThread
    fun create(shortcutInfo: ShortcutInfo): Icon {
        return create(
            DialerShortcut.getLookupUriFromShortcutInfo(shortcutInfo),
            DialerShortcut.getDisplayNameFromShortcutInfo(shortcutInfo),
            DialerShortcut.getLookupKeyFromShortcutInfo(shortcutInfo)
        )
    }

    @WorkerThread
    protected open fun create(lookupUri: Uri, displayName: String, lookupKey: String): Icon {
        // In testing, there was no difference between high-res and thumbnail.
        val inputStream = ContactsContract.Contacts.openContactPhotoInputStream(
            context.contentResolver, lookupUri, false /* preferHighres */
        )

        return inputStream.use { createAdaptiveIcon(displayName, lookupKey, it) }
    }

    // A photo that does not decode takes the letter tile, as a contact without one does (Icon.createWithAdaptiveBitmap
    // refuses a null bitmap).
    private fun createAdaptiveIcon(displayName: String, lookupKey: String, inputStream: InputStream?): Icon {
        val bitmap = inputStream?.let { BitmapFactory.decodeStream(it) }
        if (bitmap == null) {
            val letterTileDrawable = LetterTileDrawable(context)
            // The adaptive icons clip the drawable to a safe area inside the drawable. Scale the letter
            // so it fits inside the safe area.
            letterTileDrawable.setScale(1f / (1f + AdaptiveIconDrawable.getExtraInsetFraction()))
            letterTileDrawable.setCanonicalDialerLetterTileDetails(displayName, lookupKey)

            // launcher_shortcut_adaptive_icon_size, 108 dp:
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/shortcuts/res/values/dimens.xml
            val iconSize = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, LAUNCHER_SHORTCUT_ADAPTIVE_ICON_SIZE_DP, context.resources.displayMetrics
            ).toInt()
            return Icon.createWithAdaptiveBitmap(letterTileDrawable.getBitmap(iconSize, iconSize))
        }
        return Icon.createWithAdaptiveBitmap(bitmap)
    }

    private companion object {
        const val LAUNCHER_SHORTCUT_ADAPTIVE_ICON_SIZE_DP = 108f
    }
}

/**
 * The letter tile a shortcut without a photo shows: LineageOS Dialer's LetterTileDrawable (Apache-2.0), its drawing as
 * it is, a rectangle (SHAPE_RECTANGLE, which the launcher's mask rounds) of the tile's colour with the name's first
 * character in the middle, else the default person. Its letter and colours are the app's avatar's (ContactAvatar: the
 * name's first letter or digit, Material's list item avatar roles, primaryContainer under onPrimaryContainer), read
 * from Material You's scheme of the phone's light or dark mode, as the app's theme reads it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/lettertile/LetterTileDrawable.java#drawLetterTile
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/lettertile/LetterTileDrawable.java#getScaledBounds
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/lettertile/LetterTileDrawable.java#getBitmap
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/lettertile/LetterTileDrawable.java#setScale
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/lettertile/LetterTileDrawable.java#setLetterAndColorFromContactDetails
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/lettertile/LetterTileDrawable.java#pickColor
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/lettertile/LetterTileDrawable.java#getOpacity
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/lettertile/LetterTileDrawable.java#L134-L138
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/lettertile/res/values/dimens.xml
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/ContactAvatar.kt#ContactAvatar
 * The model's setCanonicalDialerLetterTileDetails, for the shortcut's TYPE_DEFAULT and SHAPE_RECTANGLE, comes down to
 * setLetterAndColorFromContactDetails(displayName, lookupKey).
 * not ported: ContactAvatar (the Compose avatar: its letter and colour roles are read here)
 * not ported: getDrawableForContactType (the person alone: a shortcut is always a contact, TYPE_DEFAULT)
 * not ported: setOffset, setLetter, getLetter, setColor, getColor (the call screen's and the lists' setters)
 * not ported: setContactType, getContactType, getContactTypeFromPrimitives (one type here, TYPE_DEFAULT)
 * not ported: setIsCircular, tileIsCircular, getOutline (the shortcut's tile is a rectangle the launcher masks)
 * not ported: draw, setAlpha, setColorFilter (Drawable's callbacks: getBitmap draws the tile straight on its canvas)
 */
private class LetterTileDrawable(context: Context) {

    private val paint = Paint()
    private val rect = Rect()
    private val bounds = Rect()
    private val firstChar = CharArray(1)

    private val defaultColor: Int
    private val tileFontColor: Int
    // letter_to_tile_ratio, 67 %.
    private val letterToTileRatio = 0.67f
    private val defaultPersonAvatar: Drawable

    private var scale = 1.0f
    private val offset = 0.0f
    private var color: Int
    private var letter: Char? = null

    init {
        // Material's list item avatar roles of the scheme the phone shows (ContactAvatar's ItemLeadingAvatarColor and
        // ItemLeadingAvatarLabelColor).
        val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val scheme = if (night) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        defaultColor = scheme.primaryContainer.toArgb()
        tileFontColor = scheme.onPrimaryContainer.toArgb()
        defaultPersonAvatar = checkNotNull(context.getDrawable(R.drawable.quantum_ic_person_vd_theme_24)).mutate()
        defaultPersonAvatar.setTint(tileFontColor)

        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
        paint.setTextAlign(Align.CENTER)
        paint.setAntiAlias(true)
        paint.setFilterBitmap(true)
        paint.setDither(true)
        color = defaultColor
    }

    private fun getScaledBounds(scale: Float, offset: Float): Rect {
        // The drawable should be drawn in the middle of the canvas without changing its width to
        // height ratio.
        val destRect = Rect(bounds)
        // Crop the destination bounds into a square, scaled and offset as appropriate
        val halfLength = (scale * minOf(destRect.width(), destRect.height()) / 2).toInt()

        destRect.set(
            destRect.centerX() - halfLength,
            (destRect.centerY() - halfLength + offset * destRect.height()).toInt(),
            destRect.centerX() + halfLength,
            (destRect.centerY() + halfLength + offset * destRect.height()).toInt()
        )
        return destRect
    }

    fun getBitmap(width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bounds.set(0, 0, width, height)
        val canvas = Canvas(bitmap)
        drawLetterTile(canvas)
        return bitmap
    }

    private fun drawLetterTile(canvas: Canvas) {
        // Draw background color.
        paint.setColor(color)

        val minDimension = minOf(bounds.width(), bounds.height())

        canvas.drawRect(bounds, paint)

        // Draw letter/digit only if the first character is an english letter or there's a override
        val letter = letter
        if (letter != null) {
            // Draw letter or digit.
            firstChar[0] = letter

            // Scale text by canvas bounds and user selected scaling factor
            paint.setTextSize(scale * letterToTileRatio * minDimension)
            paint.getTextBounds(firstChar, 0, 1, rect)
            paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL))
            paint.setColor(tileFontColor)

            // Draw the letter in the canvas, vertically shifted up or down by the user-defined
            // offset
            canvas.drawText(
                firstChar,
                0,
                1,
                bounds.centerX().toFloat(),
                bounds.centerY() + offset * bounds.height() - rect.exactCenterY(),
                paint
            )
        } else {
            // Draw the default image if there is no letter/digit to be drawn: the person, at the vector icons' scale
            // (VECTOR_ICON_SCALE, getDrawableForContactType's TYPE_PERSON).
            scale = VECTOR_ICON_SCALE
            val drawable = defaultPersonAvatar
            drawable.setBounds(getScaledBounds(scale, offset))
            drawable.draw(canvas)
        }
    }

    /**
     * Returns a deterministic color based on the provided contact identifier string: the app's avatar has one colour,
     * Material's primary container, for every person (the model's letter_tile_colors picked by the identifier's hash
     * left out).
     */
    @Suppress("UNUSED_PARAMETER")
    private fun pickColor(identifier: String?): Int = defaultColor

    fun getOpacity(): Int = PixelFormat.OPAQUE

    /**
     * Scale factor of the letter in the tile, as a percentage of its default size, from 0 to 2.0f. The default is
     * 1.0f.
     */
    fun setScale(scale: Float): LetterTileDrawable {
        this.scale = scale
        return this
    }

    // The app's avatar reads the name's first letter or digit (ContactAvatar), the model's first letter: the first of
    // them, upper case.
    private fun setLetterAndColorFromContactDetails(displayName: String?, identifier: String?): LetterTileDrawable {
        val first = displayName?.firstOrNull { it.isLetterOrDigit() }
        letter = if (displayName != null && !TextUtils.isEmpty(displayName) && first != null) {
            first.uppercaseChar()
        } else {
            null
        }
        color = pickColor(identifier)
        return this
    }

    fun setCanonicalDialerLetterTileDetails(displayName: String?, identifierForTileColor: String?): LetterTileDrawable {
        if (identifierForTileColor != null) {
            this.setLetterAndColorFromContactDetails(displayName, identifierForTileColor)
        } else {
            this.setLetterAndColorFromContactDetails(displayName, displayName)
        }
        return this
    }

    private companion object {
        // Scale factor for the vector icons (person) drawn instead of a letter.
        const val VECTOR_ICON_SCALE = 0.7f
    }
}
