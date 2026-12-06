package com.yaz.dialer.core.shortcuts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.util.ArrayMap
import androidx.annotation.WorkerThread
import androidx.core.content.ContextCompat

/**
 * Handles refreshing of dialer dynamic shortcuts.
 *
 * Dynamic shortcuts are the list of shortcuts which is accessible by tapping and holding the dialer launcher icon from
 * the app drawer or a home screen.
 *
 * Dynamic shortcuts are refreshed whenever the favorites tab leaves the screen. This class compares the newly updated
 * favorites tiles to the existing list of (previously published) dynamic shortcuts to compute a delta, which consists
 * of lists of shortcuts which need to be updated, added, or deleted.
 *
 * Dynamic shortcuts should mirror (in order) the contacts displayed in the favorites tab of the dialer application.
 * When selecting a dynamic shortcut, the behavior should be the same as if the user had tapped on the contact from the
 * favorites tab. Specifically, if the user has more than one phone number, a number picker should be displayed, and
 * otherwise the contact should be called directly.
 *
 * Note that an icon change by itself does not trigger a shortcut update, because it is not possible to detect an icon
 * update and we don't want to constantly force update icons, because that is an expensive operation which requires
 * storage I/O.
 *
 * However, [ShortcutRefresher] uses [updateIcons] to make sure icons are forcefully updated periodically (at most once
 * a day, when the favorites refresh them: no job runs in the background).
 *
 * LineageOS Dialer's DynamicShortcuts (Apache-2.0, The Android Open Source Project).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/shortcuts/DynamicShortcuts.java#DynamicShortcuts
 */
internal class DynamicShortcuts(private val context: Context, iconFactory: IconFactory) {

    private class Delta {
        val shortcutsToUpdateById: MutableMap<String, DialerShortcut> = ArrayMap()
        val shortcutIdsToRemove: MutableList<String> = ArrayList()
        val shortcutsToAddById: MutableMap<String, DialerShortcut> = ArrayMap()
    }

    private val shortcutInfoFactory = ShortcutInfoFactory(context, iconFactory)

    /**
     * Performs a "complete refresh" of dynamic shortcuts. This is done by comparing the provided contact information
     * with the existing dynamic shortcuts in order to compute a delta which contains shortcuts which should be added,
     * updated, or removed.
     *
     * If the delta is non-empty, it is applied by making appropriate calls to the [ShortcutManager] system service.
     *
     * This is a slow blocking call which performs file I/O and should not be performed on the main thread.
     */
    @WorkerThread
    fun refresh(contacts: List<ContactEntry>) {
        val shortcutManager = getShortcutManager(context)

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            shortcutManager.removeAllDynamicShortcuts()
            return
        }

        // Fill the available shortcuts with dynamic shortcuts up to a maximum of 3 dynamic shortcuts.
        val numDynamicShortcutsToCreate = minOf(
            MAX_DYNAMIC_SHORTCUTS,
            shortcutManager.maxShortcutCountPerActivity - shortcutManager.manifestShortcuts.size
        )

        val newDynamicShortcutsById: MutableMap<String, DialerShortcut> = ArrayMap(numDynamicShortcutsToCreate)
        var rank = 0
        for (entry in contacts) {
            if (newDynamicShortcutsById.size >= numDynamicShortcutsToCreate) {
                break
            }

            val shortcut = DialerShortcut.builder()
                .setContactId(entry.id)
                .setLookupKey(entry.lookupKey ?: continue)
                .setDisplayName(entry.getPreferredDisplayName(context))
                .setRank(rank++)
                .build()
            newDynamicShortcutsById[shortcut.getShortcutId()] = shortcut
        }

        val oldDynamicShortcuts: List<ShortcutInfo> = ArrayList(shortcutManager.dynamicShortcuts)
        val delta = computeDelta(oldDynamicShortcuts, newDynamicShortcutsById)
        applyDelta(delta)
    }

    /**
     * Forces an update of all dynamic shortcut icons. This should only be done from [ShortcutRefresher]'s periodic
     * task, as updating icons requires storage I/O.
     */
    @WorkerThread
    fun updateIcons() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val shortcutManager = getShortcutManager(context)

        val maxDynamicShortcutsToCreate =
            shortcutManager.maxShortcutCountPerActivity - shortcutManager.manifestShortcuts.size
        var count = 0

        val newShortcuts = ArrayList<ShortcutInfo>()
        for (oldInfo in shortcutManager.dynamicShortcuts) {
            newShortcuts.add(shortcutInfoFactory.withUpdatedIcon(oldInfo))
            if (++count >= maxDynamicShortcutsToCreate) {
                break
            }
        }
        shortcutManager.setDynamicShortcuts(newShortcuts)
    }

    private fun computeDelta(
        oldDynamicShortcuts: List<ShortcutInfo>,
        newDynamicShortcutsById: Map<String, DialerShortcut>
    ): Delta {
        val delta = Delta()
        if (oldDynamicShortcuts.isEmpty()) {
            delta.shortcutsToAddById.putAll(newDynamicShortcutsById)
            return delta
        }

        for (oldInfo in oldDynamicShortcuts) {
            // Check to see if the new shortcut list contains the existing shortcut.
            val newShortcut = newDynamicShortcutsById[oldInfo.id]
            if (newShortcut != null) {
                if (newShortcut.needsUpdate(oldInfo)) {
                    delta.shortcutsToUpdateById[oldInfo.id] = newShortcut
                } // else the shortcut hasn't changed, nothing to do to it
            } else {
                // The old shortcut is not in the new shortcut list, remove it.
                delta.shortcutIdsToRemove.add(oldInfo.id)
            }
        }

        // Add any new shortcuts that were not in the old shortcuts.
        for ((newId, newShortcut) in newDynamicShortcutsById) {
            if (!containsShortcut(oldDynamicShortcuts, newId)) {
                // The new shortcut was not found in the old shortcut list, so add it.
                delta.shortcutsToAddById[newId] = newShortcut
            }
        }
        return delta
    }

    private fun applyDelta(delta: Delta) {
        val shortcutManager = getShortcutManager(context)
        // Must perform remove before performing add to avoid adding more than supported by system.
        if (delta.shortcutIdsToRemove.isNotEmpty()) {
            shortcutManager.removeDynamicShortcuts(delta.shortcutIdsToRemove)
        }
        if (delta.shortcutsToUpdateById.isNotEmpty()) {
            // Note: This may update pinned shortcuts as well. Pinned shortcuts which are also dynamic
            // are not updated by the pinned shortcut logic. The reason that they are updated here
            // instead of in the pinned shortcut logic is because setRank is required and only available
            // here.
            shortcutManager.updateShortcuts(shortcutInfoFactory.buildShortcutInfos(delta.shortcutsToUpdateById))
        }
        if (delta.shortcutsToAddById.isNotEmpty()) {
            shortcutManager.addDynamicShortcuts(shortcutInfoFactory.buildShortcutInfos(delta.shortcutsToAddById))
        }
    }

    private fun containsShortcut(shortcutInfos: List<ShortcutInfo>, shortcutId: String): Boolean {
        for (oldInfo in shortcutInfos) {
            if (oldInfo.id == shortcutId) {
                return true
            }
        }
        return false
    }

    private companion object {
        const val MAX_DYNAMIC_SHORTCUTS = 3

        fun getShortcutManager(context: Context): ShortcutManager =
            context.getSystemService(ShortcutManager::class.java)
    }
}
