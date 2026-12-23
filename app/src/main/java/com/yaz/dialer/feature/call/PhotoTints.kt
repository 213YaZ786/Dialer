/*
 * getWallpaperColor is ported from Android's SystemUI (MediaControlPanel):
 * Copyright (C) 2020 The Android Open Source Project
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

import android.app.WallpaperColors
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The side WallpaperColors reads a picture at (MAX_WALLPAPER_EXTRACTION_AREA, 112 x 112): nothing larger is decoded.
private const val ExtractionSide = 112

/**
 * The colours of a contact's picture, as SystemUI's media player reads an artwork's: this method should be called from
 * a background thread, WallpaperColors.fromBitmap takes a good amount of time. Only Android's contacts provider is
 * read, sampled down as ContactAvatar decodes the same photo.
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-24.0/packages/SystemUI/src/com/android/systemui/media/controls/ui/controller/MediaControlPanel.java#getWallpaperColor
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/ContactAvatar.kt#ContactAvatar
 * not ported: ContactAvatar (in app/src/main/java/com/yaz/dialer/ui/component/ContactAvatar.kt#ContactAvatar)
 */
internal fun getWallpaperColor(context: Context, artworkIcon: Uri?): WallpaperColors? {
    if (artworkIcon != null && artworkIcon.authority == ContactsContract.AUTHORITY) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(artworkIcon)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= ExtractionSide && bounds.outHeight / (sample * 2) >= ExtractionSide) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val artworkBitmap = context.contentResolver.openInputStream(artworkIcon)?.use { BitmapFactory.decodeStream(it, null, options) }
        if (artworkBitmap != null) {
            if (artworkBitmap.isRecycled) {
                return null
            }
            return WallpaperColors.fromBitmap(artworkBitmap)
        }
    }
    return null
}

/** The ARGB of a picture's colours, the most present first; none for no picture or one that cannot be read. */
internal fun photoTints(context: Context, photo: String?): List<Int> = runCatching {
    getWallpaperColor(context, photo?.let { Uri.parse(it) })
        ?.let { listOfNotNull(it.primaryColor, it.secondaryColor, it.tertiaryColor) }
        ?.map { it.toArgb() }
}.getOrNull().orEmpty()

/** [photoTints] of [photo], read off the main thread: null while it is being read. */
@Composable
internal fun rememberPhotoTints(photo: String?): List<Int>? {
    if (photo == null) return emptyList()
    val context = LocalContext.current
    return key(photo) {
        val tints by produceState<List<Int>?>(null, photo) {
            value = withContext(Dispatchers.IO) { photoTints(context, photo) }
        }
        tints
    }
}
