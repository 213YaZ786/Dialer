package com.yaz.dialer.data.calllog

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CallLog
import android.provider.CallLog.Calls
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The clear of the whole call log (requests.md point 20), LineageOS Dialer's ClearCallLogWorker: every row of
 * Calls.CONTENT_URI deleted, then the change told on that URI.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/ClearCallLogDialog.java#ClearCallLogWorker
 * Android's call log stands in a provider of the test on its authority, as NumberScreenshotTest's TestBlocked stands
 * for the blocked numbers (Robolectric.buildContentProvider(...).create(authority)); the change told is read from
 * Robolectric's ShadowContentResolver.getNotifiedUris.
 * https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowContentResolver.java
 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36])
class ClearCallLogWorkerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun everyCallIsDeletedAndTheLogToldOfIt() {
        val log = Robolectric.buildContentProvider(TestCallLog::class.java).create(CallLog.AUTHORITY).get()
        log.rows += listOf(1L, 2L, 3L, 100L)

        ClearCallLogWorker(context).doInBackground()

        assertTrue(log.rows.isEmpty())
        assertEquals(listOf<String?>(null), log.selections)
        context.contentResolver.query(Calls.CONTENT_URI, arrayOf(Calls._ID), null, null, null)!!.use { assertEquals(0, it.count) }
        assertTrue(shadowOf(context.contentResolver).notifiedUris.any { it.uri == Calls.CONTENT_URI })
    }

    @Test
    fun anEmptyLogStaysEmpty() {
        val log = Robolectric.buildContentProvider(TestCallLog::class.java).create(CallLog.AUTHORITY).get()

        ClearCallLogWorker(context).doInBackground()

        assertTrue(log.rows.isEmpty())
        assertTrue(shadowOf(context.contentResolver).notifiedUris.any { it.uri == Calls.CONTENT_URI })
    }

    /** Android's call log: a list of ids; a delete with no selection takes them all, as the provider does. */
    class TestCallLog : ContentProvider() {
        val rows = mutableListOf<Long>()
        val selections = mutableListOf<String?>()

        override fun onCreate() = true

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor =
            MatrixCursor(arrayOf(Calls._ID)).apply { rows.forEach { addRow(arrayOf<Any>(it)) } }

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            selections += selection
            val deleted = if (selection == null) rows.size else 0
            if (selection == null) rows.clear()
            return deleted
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }
}
