package com.yaz.dialer.feature.call

import android.content.ContentProvider
import android.content.ContentValues
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.ContactsContract
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileNotFoundException

/**
 * The colours read from a contact's picture (point 193), served as Android's contacts serve a photo. Gradients only.
 * The provider as CallScreenshotTest's TestContacts.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#CallScreenshotTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class PhotoTintsTest {

    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun photo(name: String) = "content://com.android.contacts/$name"

    @Before
    fun contacts() {
        Robolectric.buildContentProvider(Pictures::class.java).create(ContactsContract.AUTHORITY)
    }

    private fun hsv(argb: Int) = FloatArray(3).also { android.graphics.Color.colorToHSV(argb, it) }

    // A purple half and an orange half: both are read, as WallpaperColors ranks a picture's colours.
    // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-24.0/core/java/android/app/WallpaperColors.java#fromBitmap
    @Test
    fun aPictureGivesItsOwnColours() {
        val hues = photoTints(context, photo("halves")).map { hsv(it)[0] }
        assertEquals("$hues", 2, hues.size)
        assertTrue("$hues", hues.any { it in 260f..300f } && hues.any { it in 20f..45f })
    }

    // Purple to orange through the reds (the call pictures' gradient): Android reads the colours it ranks first, every
    // one on that arc.
    // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-24.0/core/java/android/app/WallpaperColors.java#fromBitmap
    @Test
    fun aGradientGivesColoursOfItsArc() {
        val hues = photoTints(context, photo("purple-orange")).map { hsv(it)[0] }
        assertTrue("$hues", hues.size in 2..3)
        assertTrue("$hues", hues.all { it >= 260f || it <= 45f })
    }

    @Test
    fun noPictureOrAnUnreadableOneOrAnotherProvidersGivesNone() {
        assertEquals(emptyList<Int>(), photoTints(context, null))
        assertEquals(emptyList<Int>(), photoTints(context, photo("missing")))
        assertEquals(emptyList<Int>(), photoTints(context, photo("garbage")))
        assertEquals(emptyList<Int>(), photoTints(context, "content://media/external/images/1"))
    }

    // A grey picture's ground stays neutral, day and night, as drawn: the wash's three channels stay close.
    @Test
    fun aGreyPictureStaysNeutral() {
        val tints = photoTints(context, photo("grey"))
        listOf(lightColorScheme(), darkColorScheme()).forEach { scheme ->
            val halos = contactWash(null, null, scheme, tints)?.halos.orEmpty()
            halos.forEach { halo ->
                val channels = listOf(halo.color.red, halo.color.green, halo.color.blue)
                assertTrue("${tints.map(Integer::toHexString)} ${halo.color}", channels.max() - channels.min() < 0.08f)
            }
        }
    }

    class Pictures : ContentProvider() {
        override fun onCreate() = true

        override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
            val name = uri.lastPathSegment
            val file = File.createTempFile("tints", ".png").apply { deleteOnExit() }
            when (name) {
                "purple-orange" -> gradient(file, 0xFF7B1FA2.toInt(), 0xFFFF8F00.toInt())
                // Two flat halves: the gradient's own two ends, with a step between them.
                "halves" -> gradient(file, 0xFF7B1FA2.toInt(), 0xFFFF8F00.toInt(), floatArrayOf(0.5f, 0.5f))
                "grey" -> gradient(file, 0xFF303030.toInt(), 0xFFD0D0D0.toInt())
                "garbage" -> file.writeText("not a picture")
                else -> throw FileNotFoundException(uri.toString())
            }
            return AssetFileDescriptor(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), 0, AssetFileDescriptor.UNKNOWN_LENGTH)
        }

        private fun gradient(file: File, from: Int, to: Int, positions: FloatArray? = null) {
            val bitmap = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawRect(0f, 0f, 600f, 800f, Paint().apply {
                shader = LinearGradient(0f, 0f, 600f, 800f, intArrayOf(from, to), positions, Shader.TileMode.CLAMP)
            })
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }
}
