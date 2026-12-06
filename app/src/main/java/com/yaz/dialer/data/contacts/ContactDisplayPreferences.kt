package com.yaz.dialer.data.contacts

import com.yaz.dialer.data.settings.SettingsStore
import kotlinx.serialization.Serializable

/**
 * Handles name ordering of a contact (given name first or family name first). Ported from LineageOS Dialer
 * (Apache-2.0, The Android Open Source Project):
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contacts/displaypreference/ContactDisplayPreferences.java#ContactDisplayPreferences
 * not ported: StringResEnum, getStringRes, getValue, fromValue (each choice a string resource for Android's ListPreference there; here each is kept by its enum name in settings.json, as the app's other choices)
 */
interface ContactDisplayPreferences {

    /** Order when displaying the name. */
    @Serializable
    enum class DisplayOrder {
        /**
         * The default display order of a name. For western names it will be "Given Family". For unstructured names like
         * east asian this will be the only order. Android's ContactsContract.Contacts.DISPLAY_NAME_PRIMARY.
         */
        PRIMARY,

        /**
         * The alternative display order of a name. For western names it will be "Family, Given". For unstructured names
         * like east asian this order will be ignored and treated as primary. Android's
         * ContactsContract.Contacts.DISPLAY_NAME_ALTERNATIVE.
         */
        ALTERNATIVE
    }

    /**
     * Order when sorting the name. In some conventions, names are displayed as given name first, but sorted by family
     * name.
     */
    @Serializable
    enum class SortOrder {
        /** Sort by the default display order of a name, Android's DISPLAY_NAME_PRIMARY. */
        BY_PRIMARY,

        /** Sort by the alternative display order of a name, Android's DISPLAY_NAME_ALTERNATIVE. */
        BY_ALTERNATIVE
    }

    fun getDisplayOrder(): DisplayOrder

    fun setDisplayOrder(displayOrder: DisplayOrder)

    fun getSortOrder(): SortOrder

    fun setSortOrder(sortOrder: SortOrder)

    /** Selects display name based on [DisplayOrder]. */
    fun getDisplayName(primaryName: String?, alternativeName: String?): String? {
        if (alternativeName.isNullOrEmpty()) {
            return primaryName
        }
        return when (getDisplayOrder()) {
            DisplayOrder.PRIMARY -> primaryName
            DisplayOrder.ALTERNATIVE -> alternativeName
        }
    }

    /** Selects sort name based on [SortOrder]. */
    fun getSortName(primaryName: String?, alternativeName: String?): String? {
        if (alternativeName.isNullOrEmpty()) {
            return primaryName
        }
        return when (getSortOrder()) {
            SortOrder.BY_PRIMARY -> primaryName
            SortOrder.BY_ALTERNATIVE -> alternativeName
        }
    }
}

/**
 * Implementation of [ContactDisplayPreferences] backed by the app's settings store, settings.json, where the model is
 * backed by its default SharedPreferences: a choice never made reads PRIMARY and BY_PRIMARY, the Settings defaults, as
 * the model answers when its key is absent. Ported from LineageOS Dialer (Apache-2.0, The Android Open Source Project):
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contacts/displaypreference/ContactDisplayPreferencesImpl.java#ContactDisplayPreferencesImpl
 * not ported: migrate, translateLegacyDisplayOrder, translateLegacySortOrder (they move the old Contacts app's file of these choices; Dialer never kept them before)
 */
class ContactDisplayPreferencesImpl(private val sharedPreferences: SettingsStore) : ContactDisplayPreferences {

    override fun getDisplayOrder(): ContactDisplayPreferences.DisplayOrder = sharedPreferences.current.displayOrder

    override fun setDisplayOrder(displayOrder: ContactDisplayPreferences.DisplayOrder) {
        sharedPreferences.update { it.copy(displayOrder = displayOrder) }
    }

    override fun getSortOrder(): ContactDisplayPreferences.SortOrder = sharedPreferences.current.sortOrder

    override fun setSortOrder(sortOrder: ContactDisplayPreferences.SortOrder) {
        sharedPreferences.update { it.copy(sortOrder = sortOrder) }
    }
}
