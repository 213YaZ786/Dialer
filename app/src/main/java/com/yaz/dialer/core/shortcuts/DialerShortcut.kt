package com.yaz.dialer.core.shortcuts

import android.content.pm.ShortcutInfo
import android.net.Uri
import android.provider.ContactsContract.Contacts

/**
 * Convenience data structure.
 *
 * This differs from [ShortcutInfo] in that it doesn't hold an icon or intent, and provides convenience methods for
 * doing things like constructing labels. LineageOS Dialer's DialerShortcut (Apache-2.0, The Android Open Source
 * Project), its AutoValue class and builder as a Kotlin class and its builder.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/shortcuts/DialerShortcut.java#DialerShortcut
 */
internal class DialerShortcut private constructor(
    private val contactId: Long,
    private val lookupKey: String,
    private val displayName: String,
    private val rank: Int
) {

    /**
     * Contact ID from contacts provider. Note that this a numeric row ID from the ContactsContract.Contacts._ID
     * column.
     */
    fun getContactId(): Long = contactId

    /**
     * Lookup key from contacts provider. An example lookup key is: "0r8-47392D". This is the value from
     * ContactsContract.Contacts.LOOKUP_KEY.
     */
    fun getLookupKey(): String = lookupKey

    /** Display name from contacts provider. */
    fun getDisplayName(): String = displayName

    /**
     * Rank for dynamic shortcuts. This value should be positive or [NO_RANK].
     *
     * For floating shortcuts (pinned shortcuts with no corresponding dynamic shortcut), setRank has no meaning and the
     * setRank may be set to [NO_RANK].
     */
    fun getRank(): Int = rank

    /** The short label for the shortcut. Used when pinning shortcuts, for example. */
    fun getShortLabel(): String {
        // Be sure to update getDisplayNameFromShortcutInfo when updating this.
        return getDisplayName()
    }

    /**
     * The long label for the shortcut. Used for shortcuts displayed when pressing and holding the app launcher icon,
     * for example.
     */
    fun getLongLabel(): String = getDisplayName()

    /**
     * The id used to identify launcher shortcuts. Used for updating/deleting shortcuts.
     *
     * Lookup keys are used for shortcut IDs. See [getLookupKey].
     *
     * If you change this, you probably also need to change [getLookupKeyFromShortcutInfo].
     */
    fun getShortcutId(): String = getLookupKey()

    /**
     * Contacts provider URI which uses the contact lookup key.
     *
     * Lookup URIs are constructed from lookup key and contact ID. Here is an example lookup URI where lookup key is
     * "0r8-47392D" and contact ID is 8:
     *
     * "content://com.android.contacts/contacts/lookup/0r8-47392D/8"
     */
    fun getLookupUri(): Uri = Contacts.getLookupUri(getContactId(), getLookupKey())

    /**
     * Given an existing shortcut with the same shortcut ID, returns true if the existing shortcut needs to be updated,
     * e.g. if the contact's name or rank has changed.
     *
     * Does not detect photo updates.
     */
    fun needsUpdate(oldInfo: ShortcutInfo): Boolean {
        if (this.getRank() != NO_RANK && oldInfo.rank != this.getRank()) {
            return true
        }
        if (oldInfo.shortLabel?.toString() != this.getShortLabel()) {
            return true
        }
        if (oldInfo.longLabel?.toString() != this.getLongLabel()) {
            return true
        }
        return false
    }

    class Builder {
        private var contactId: Long? = null
        private var lookupKey: String? = null
        private var displayName: String? = null
        private var rank: Int? = null

        /** Sets the contact ID. This should be a value from the contact provider's Contact._ID column. */
        fun setContactId(value: Long): Builder = apply { contactId = value }

        /** Sets the lookup key. This should be a contact lookup key as provided by the contact provider. */
        fun setLookupKey(value: String): Builder = apply { lookupKey = value }

        /** Sets the display name. This should be a value provided by the contact provider. */
        fun setDisplayName(value: String): Builder = apply { displayName = value }

        /**
         * Sets the rank for the shortcut, used for ordering dynamic shortcuts. This is required for dynamic shortcuts
         * but unused for floating shortcuts because rank has no meaning for floating shortcuts. (Floating shortcuts
         * are shortcuts which are pinned but have no corresponding dynamic shortcut.)
         */
        fun setRank(value: Int): Builder = apply { rank = value }

        /** Builds the immutable [DialerShortcut] object from this builder (AutoValue's checks: every property set). */
        fun build(): DialerShortcut = DialerShortcut(
            contactId = checkNotNull(contactId) { "Missing required properties: contactId" },
            lookupKey = checkNotNull(lookupKey) { "Missing required properties: lookupKey" },
            displayName = checkNotNull(displayName) { "Missing required properties: displayName" },
            rank = checkNotNull(rank) { "Missing required properties: rank" }
        )
    }

    companion object {
        /** Marker value indicates that shortcut has no setRank. Used by pinned shortcuts. */
        const val NO_RANK = -1

        /** The display name for the provided shortcut. */
        fun getDisplayNameFromShortcutInfo(shortcutInfo: ShortcutInfo): String = shortcutInfo.shortLabel.toString()

        /**
         * Returns the contact lookup key from the provided [ShortcutInfo].
         *
         * Lookup keys are used for shortcut IDs. See [getLookupKey].
         */
        fun getLookupKeyFromShortcutInfo(shortcutInfo: ShortcutInfo): String {
            return shortcutInfo.id // Lookup keys are used for shortcut IDs.
        }

        /**
         * Returns the lookup URI from the provided [ShortcutInfo].
         *
         * Lookup URIs are constructed from lookup key and contact ID. Here is an example lookup URI where lookup key
         * is "0r8-47392D" and contact ID is 8:
         *
         * "content://com.android.contacts/contacts/lookup/0r8-47392D/8"
         */
        fun getLookupUriFromShortcutInfo(shortcutInfo: ShortcutInfo): Uri {
            val contactId = shortcutInfo.intent?.getLongExtra(ShortcutInfoFactory.EXTRA_CONTACT_ID, -1) ?: -1
            if (contactId == -1L) {
                throw IllegalStateException("No contact ID found for shortcut: " + shortcutInfo.id)
            }
            val lookupKey = getLookupKeyFromShortcutInfo(shortcutInfo)
            return Contacts.getLookupUri(contactId, lookupKey)
        }

        fun builder(): Builder = Builder().setRank(NO_RANK)
    }
}
