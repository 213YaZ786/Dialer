package com.yaz.dialer.core.shortcuts

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Requests.md point 26: the launcher's shortcuts of the favourites, kept by DynamicShortcuts' delta as the model's
 * DynamicShortcuts#refresh computes and applies it (added, updated when the name or the rank moves, removed when the
 * contact left the favourites; three at most; all removed without the contacts permission), on Robolectric's
 * ShortcutManager, as its ShadowShortcutManagerTest drives it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/shortcuts/DynamicShortcuts.java#refresh
 * https://github.com/robolectric/robolectric/blob/master/robolectric/src/test/java/org/robolectric/shadows/ShadowShortcutManagerTest.java
 * The icon is a fixed one: the contact's photo is read from Android's contacts provider, absent on the JVM.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class DynamicShortcutsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val shortcutManager: ShortcutManager get() = context.getSystemService(ShortcutManager::class.java)

    /** IconFactory with the photo read left out: one small bitmap for every contact. */
    private class StandInIcons(context: Context) : IconFactory(context) {
        override fun create(lookupUri: Uri, displayName: String, lookupKey: String): Icon =
            Icon.createWithBitmap(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
    }

    // A favourite as ShortcutRefresher.speedDialUiItemsToContactEntries gives it, its lookup key read.
    private fun entry(id: Long, name: String, lookupKey: String? = "key$id"): ContactEntry = ContactEntry().apply {
        this.id = id
        namePrimary = name
        this.lookupKey = lookupKey
    }

    private fun refresh(vararg entries: ContactEntry) =
        DynamicShortcuts(context, StandInIcons(context)).refresh(entries.toList())

    private fun shown(): List<Triple<String, String, Int>> =
        shortcutManager.dynamicShortcuts.sortedBy { it.rank }.map { Triple(it.id, it.shortLabel.toString(), it.rank) }

    @Before
    fun allowContacts() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.READ_CONTACTS)
    }

    @Test
    fun `the first favourites become shortcuts, three at most, in their order`() {
        refresh(entry(1, "Ana"), entry(2, "Bob"), entry(3, "Chloé"), entry(4, "Dan"), entry(5, "Eve"))
        assertEquals(
            listOf(Triple("key1", "Ana", 0), Triple("key2", "Bob", 1), Triple("key3", "Chloé", 2)),
            shown()
        )
        // Each one calls its contact through CallContactActivity, the lookup URI its data.
        val first = shortcutManager.dynamicShortcuts.single { it.id == "key1" }
        assertEquals(CallContactActivity.CALL_CONTACT, first.intent?.action)
        assertEquals(CallContactActivity::class.java.name, first.intent?.component?.className)
        assertEquals(Uri.parse("content://com.android.contacts/contacts/lookup/key1/1"), first.intent?.data)
        assertEquals(1L, first.intent?.getLongExtra(ShortcutInfoFactory.EXTRA_CONTACT_ID, -1))
    }

    @Test
    fun `a contact without a lookup key gets no shortcut`() {
        refresh(entry(1, "Ana", lookupKey = null), entry(2, "Bob"))
        assertEquals(listOf(Triple("key2", "Bob", 0)), shown())
    }

    @Test
    fun `a new name or a new rank updates, a contact gone is removed, a new one added`() {
        refresh(entry(1, "Ana"), entry(2, "Bob"), entry(3, "Chloé"))
        refresh(entry(2, "Bob"), entry(1, "Ana Maria"), entry(4, "Dan"))
        assertEquals(
            listOf(Triple("key2", "Bob", 0), Triple("key1", "Ana Maria", 1), Triple("key4", "Dan", 2)),
            shown()
        )
    }

    @Test
    fun `nothing changed leaves the shortcuts as they are`() {
        refresh(entry(1, "Ana"), entry(2, "Bob"))
        // The shadow keeps the very ShortcutInfo given: an update or a new add would put another one in its place.
        val before = shortcutManager.dynamicShortcuts.associateBy { it.id }
        refresh(entry(1, "Ana"), entry(2, "Bob"))
        val after = shortcutManager.dynamicShortcuts.associateBy { it.id }
        assertEquals(before.keys, after.keys)
        assertTrue(before.all { (id, info) -> after[id] === info })
    }

    @Test
    fun `no favourites removes them all`() {
        refresh(entry(1, "Ana"), entry(2, "Bob"))
        refresh()
        assertTrue(shortcutManager.dynamicShortcuts.isEmpty())
    }

    @Test
    fun `without the contacts permission every shortcut goes`() {
        refresh(entry(1, "Ana"), entry(2, "Bob"))
        shadowOf(context as Application).denyPermissions(Manifest.permission.READ_CONTACTS)
        refresh(entry(1, "Ana"), entry(2, "Bob"))
        assertTrue(shortcutManager.dynamicShortcuts.isEmpty())
    }

    // The model's count: three, or fewer when the launcher's room per activity, less the manifest's, is smaller.
    @Test
    fun `the launcher's room caps the count`() {
        shadowOf(shortcutManager).setMaxShortcutCountPerActivity(2)
        refresh(entry(1, "Ana"), entry(2, "Bob"), entry(3, "Chloé"))
        assertEquals(listOf("key1", "key2"), shown().map { it.first })
    }
}
