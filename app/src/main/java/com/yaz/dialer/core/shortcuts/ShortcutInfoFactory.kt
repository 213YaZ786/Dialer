package com.yaz.dialer.core.shortcuts

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import androidx.annotation.WorkerThread

/**
 * Creates [ShortcutInfo] objects (which are required by shortcut manager system service) from [DialerShortcut] objects
 * (which are package-private convenience data structures).
 *
 * The main work this factory does is create shortcut intents. It also delegates to the [IconFactory] to create icons.
 * LineageOS Dialer's ShortcutInfoFactory (Apache-2.0, The Android Open Source Project).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/shortcuts/ShortcutInfoFactory.java#ShortcutInfoFactory
 * The intent names the app's own CallContactActivity, not exported and without a filter: only these shortcuts reach it.
 */
internal class ShortcutInfoFactory(private val context: Context, private val iconFactory: IconFactory) {

    /**
     * Builds a list [ShortcutInfo] objects from the provided collection of [DialerShortcut] objects. This primarily
     * means setting the intent and adding the icon, which [DialerShortcut] objects do not hold.
     */
    @WorkerThread
    fun buildShortcutInfos(shortcutsById: Map<String, DialerShortcut>): List<ShortcutInfo> {
        val shortcuts = ArrayList<ShortcutInfo>(shortcutsById.size)
        for (shortcut in shortcutsById.values) {
            val intent = Intent()
            intent.setClass(context, CallContactActivity::class.java)
            intent.setData(shortcut.getLookupUri())
            intent.setAction(CallContactActivity.CALL_CONTACT)
            intent.putExtra(EXTRA_CONTACT_ID, shortcut.getContactId())

            val shortcutInfo = ShortcutInfo.Builder(context, shortcut.getShortcutId())
                .setIntent(intent)
                .setShortLabel(shortcut.getShortLabel())
                .setLongLabel(shortcut.getLongLabel())
                .setIcon(iconFactory.create(shortcut))

            if (shortcut.getRank() != DialerShortcut.NO_RANK) {
                shortcutInfo.setRank(shortcut.getRank())
            }
            shortcuts.add(shortcutInfo.build())
        }
        return shortcuts
    }

    /** Creates a copy of the provided [ShortcutInfo] but with an updated icon fetched from contacts provider. */
    @WorkerThread
    fun withUpdatedIcon(info: ShortcutInfo): ShortcutInfo {
        return ShortcutInfo.Builder(context, info.id)
            .setIntent(checkNotNull(info.intent))
            .setShortLabel(checkNotNull(info.shortLabel))
            .setLongLabel(checkNotNull(info.longLabel))
            .setRank(info.rank)
            .setIcon(iconFactory.create(info))
            .build()
    }

    companion object {
        /** Key for the contact ID extra (a long) stored as part of the shortcut intent. */
        const val EXTRA_CONTACT_ID = "contactId"
    }
}
