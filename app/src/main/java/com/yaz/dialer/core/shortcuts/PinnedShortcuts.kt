package com.yaz.dialer.core.shortcuts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ShortcutManager
import android.provider.ContactsContract.Contacts
import android.util.ArrayMap
import androidx.annotation.WorkerThread
import androidx.core.content.ContextCompat
import com.yaz.dialer.R

/**
 * Handles refreshing of dialer pinned shortcuts.
 *
 * Pinned shortcuts are icons that the user has dragged to their home screen from the dialer application launcher
 * shortcut menu, which is accessible by tapping and holding the dialer launcher icon from the app drawer or a home
 * screen.
 *
 * When refreshing pinned shortcuts, we check to make sure that pinned contact information is still up to date (e.g.
 * photo and name). We also check to see if the contact has been deleted from the user's contacts, and if so, we
 * disable the pinned shortcut.
 *
 * LineageOS Dialer's PinnedShortcuts (Apache-2.0, The Android Open Source Project).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/shortcuts/PinnedShortcuts.java#PinnedShortcuts
 */
internal class PinnedShortcuts(private val context: Context) {

    private class Delta {
        val shortcutIdsToDisable: MutableList<String> = ArrayList()
        val shortcutsToUpdateById: MutableMap<String, DialerShortcut> = ArrayMap()
    }

    private val shortcutInfoFactory = ShortcutInfoFactory(context, IconFactory(context))

    /**
     * Performs a "complete refresh" of pinned shortcuts. This is done by (synchronously) querying for all contacts
     * which currently have pinned shortcuts. The query results are used to compute a delta which contains a list of
     * shortcuts which need to be updated (e.g. because of name/photo changes) or disabled (if contacts were deleted).
     * Note that pinned shortcuts cannot be deleted programmatically and must be deleted by the user.
     *
     * If the delta is non-empty, it is applied by making appropriate calls to the [ShortcutManager] system service.
     *
     * This is a slow blocking call which performs file I/O and should not be performed on the main thread.
     */
    @WorkerThread
    fun refresh() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val delta = Delta()
        val shortcutManager = context.getSystemService(ShortcutManager::class.java)
        for (shortcutInfo in shortcutManager.pinnedShortcuts) {
            if (shortcutInfo.isDeclaredInManifest) {
                // We never update/disable the manifest shortcut (the "create new contact" shortcut).
                continue
            }
            if (shortcutInfo.isDynamic) {
                // If the shortcut is both pinned and dynamic, let the logic which updates dynamic shortcuts
                // handle the update. It would be problematic to try and apply the update here, because the
                // setRank is nonsensical for pinned shortcuts and therefore could not be calculated.
                continue
            }
            // Exclude shortcuts not for contacts.
            val action = shortcutInfo.intent?.action
            if (action == null || action != CallContactActivity.CALL_CONTACT) {
                continue
            }

            val lookupKey = DialerShortcut.getLookupKeyFromShortcutInfo(shortcutInfo)
            val lookupUri = DialerShortcut.getLookupUriFromShortcutInfo(shortcutInfo)

            context.contentResolver.query(lookupUri, PROJECTION, null, null, null).use { cursor ->
                if (cursor == null || !cursor.moveToNext()) {
                    delta.shortcutIdsToDisable.add(shortcutInfo.id)
                    return@use
                }

                // Note: The lookup key may have changed but we cannot refresh it because that would require
                // changing the shortcut ID, which can only be accomplished with a remove and add; but
                // pinned shortcuts cannot be added or removed.
                val shortcut = DialerShortcut.builder()
                    .setContactId(cursor.getLong(cursor.getColumnIndexOrThrow(Contacts._ID)))
                    .setLookupKey(lookupKey)
                    .setDisplayName(cursor.getString(cursor.getColumnIndexOrThrow(Contacts.DISPLAY_NAME_PRIMARY)).orEmpty())
                    .build()

                if (shortcut.needsUpdate(shortcutInfo)) {
                    delta.shortcutsToUpdateById[shortcutInfo.id] = shortcut
                }
            }
        }
        applyDelta(delta)
    }

    private fun applyDelta(delta: Delta) {
        val shortcutManager = context.getSystemService(ShortcutManager::class.java)
        val shortcutDisabledMessage = context.resources.getString(R.string.dialer_shortcut_disabled_message)
        if (delta.shortcutIdsToDisable.isNotEmpty()) {
            shortcutManager.disableShortcuts(delta.shortcutIdsToDisable, shortcutDisabledMessage)
        }
        if (delta.shortcutsToUpdateById.isNotEmpty()) {
            // Note: This call updates both pinned and dynamic shortcuts, but the delta should contain
            // no dynamic shortcuts.
            shortcutManager.updateShortcuts(shortcutInfoFactory.buildShortcutInfos(delta.shortcutsToUpdateById))
        }
    }

    private companion object {
        val PROJECTION = arrayOf(Contacts._ID, Contacts.DISPLAY_NAME_PRIMARY, Contacts.CONTACT_LAST_UPDATED_TIMESTAMP)
    }
}
