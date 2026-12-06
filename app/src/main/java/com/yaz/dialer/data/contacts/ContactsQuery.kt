package com.yaz.dialer.data.contacts

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.ContactsContract.Contacts
import android.text.TextUtils
import android.util.Log

/**
 * Cursor Loader for the contacts tab: Android's contacts that have a number, named and sorted as Settings' Name format
 * and Sort by choose, with the address book index (each letter and how many contacts it holds) in the cursor's extras.
 * Ported from LineageOS Dialer (Apache-2.0, The Android Open Source Project):
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsCursorLoader.java#ContactsCursorLoader
 * The model is an androidx CursorLoader whose loadInBackground runs the query its constructor hands up (uri,
 * projection, selection, sort order); here [loadInBackground] runs that same query on the caller's thread (the tab calls
 * it off the main thread) and the cursor is read at once by [updateCursor], then closed. The phone book (PhoneBook) stays
 * the numbers' source: this reads only what the model has more, the names in either order, the sort key order and the
 * index, never kept beyond the screen showing them.
 */
class ContactsCursorLoader(
    private val context: Context,
    private val preferences: ContactDisplayPreferences,
    private val hasPhoneNumbers: Boolean
) {

    private var uri: Uri = buildUri("")

    /** The model's query: its uri, projection, selection and the sort key's ascending order. */
    fun loadInBackground(): ContactsCursor? =
        context.contentResolver.query(
            uri,
            getProjection(preferences),
            getWhere(preferences, hasPhoneNumbers),
            null,
            getSortKey(preferences) + " ASC"
        )?.use(::updateCursor)

    /** Update cursor loader to filter contacts based on the provided query. */
    fun setQuery(query: String) {
        uri = buildUri(query)
    }

    companion object {
        const val CONTACT_ID = 0
        const val CONTACT_DISPLAY_NAME = 1
        const val CONTACT_PHOTO_ID = 2
        const val CONTACT_PHOTO_URI = 3
        const val CONTACT_LOOKUP_KEY = 4

        val CONTACTS_PROJECTION_DISPLAY_NAME_PRIMARY = arrayOf(
            Contacts._ID, // 0
            Contacts.DISPLAY_NAME_PRIMARY, // 1
            Contacts.PHOTO_ID, // 2
            Contacts.PHOTO_THUMBNAIL_URI, // 3
            Contacts.LOOKUP_KEY, // 4
        )

        val CONTACTS_PROJECTION_DISPLAY_NAME_ALTERNATIVE = arrayOf(
            Contacts._ID, // 0
            Contacts.DISPLAY_NAME_ALTERNATIVE, // 1
            Contacts.PHOTO_ID, // 2
            Contacts.PHOTO_THUMBNAIL_URI, // 3
            Contacts.LOOKUP_KEY, // 4
        )

        fun getProjection(preferences: ContactDisplayPreferences): Array<String> =
            when (preferences.getDisplayOrder()) {
                ContactDisplayPreferences.DisplayOrder.PRIMARY -> CONTACTS_PROJECTION_DISPLAY_NAME_PRIMARY
                ContactDisplayPreferences.DisplayOrder.ALTERNATIVE -> CONTACTS_PROJECTION_DISPLAY_NAME_ALTERNATIVE
            }

        fun getWhere(preferences: ContactDisplayPreferences, hasPhoneNumbers: Boolean): String {
            var where = getProjection(preferences)[CONTACT_DISPLAY_NAME] + " IS NOT NULL"
            if (hasPhoneNumbers) {
                where += " AND " + Contacts.HAS_PHONE_NUMBER + "=1"
            }
            return where
        }

        fun getSortKey(preferences: ContactDisplayPreferences): String =
            when (preferences.getSortOrder()) {
                ContactDisplayPreferences.SortOrder.BY_PRIMARY -> Contacts.SORT_KEY_PRIMARY
                ContactDisplayPreferences.SortOrder.BY_ALTERNATIVE -> Contacts.SORT_KEY_ALTERNATIVE
            }

        private fun buildUri(query: String): Uri {
            val baseUri: Uri.Builder = if (TextUtils.isEmpty(query)) {
                Contacts.CONTENT_URI.buildUpon()
            } else {
                Contacts.CONTENT_FILTER_URI.buildUpon().appendPath(query)
            }
            return baseUri.appendQueryParameter(Contacts.EXTRA_ADDRESS_BOOK_INDEX, "true").build()
        }

        /**
         * What the adapter takes of the cursor: the list of contact sublist headers and the number of contacts under
         * each, from the extras, and the rows, read here once since the cursor is closed after. Ported from the model's
         * adapter (Apache-2.0, The Android Open Source Project):
         * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsAdapter.java#updateCursor
         * not ported: notifyDataSetChanged (the tab draws again from the returned cursor)
         */
        fun updateCursor(cursor: Cursor): ContactsCursor {
            val headers = cursor.extras.getStringArray(Contacts.EXTRA_ADDRESS_BOOK_INDEX_TITLES) ?: emptyArray()
            val counts = cursor.extras.getIntArray(Contacts.EXTRA_ADDRESS_BOOK_INDEX_COUNTS) ?: IntArray(0)
            val sum = counts.sum()
            if (sum != cursor.count) {
                Log.e("ContactsAdapter", "Count sum ($sum) != cursor count (${cursor.count}).")
            }
            val rows = ArrayList<ContactRow>(cursor.count)
            while (cursor.moveToNext()) {
                rows += ContactRow(
                    contactId = getContactId(cursor),
                    displayName = getDisplayName(cursor),
                    photoId = getPhotoId(cursor),
                    photoUri = getPhotoUri(cursor),
                    contactUri = getContactUri(cursor)
                )
            }
            return ContactsCursor(rows, headers, counts)
        }

        // The columns of a row, as the model's adapter reads them (Apache-2.0, The Android Open Source Project):
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsAdapter.java#L185-L207
        private fun getDisplayName(cursor: Cursor): String = cursor.getString(CONTACT_DISPLAY_NAME).orEmpty()

        private fun getPhotoId(cursor: Cursor): Long = cursor.getLong(CONTACT_PHOTO_ID)

        private fun getPhotoUri(cursor: Cursor): Uri? {
            val photoUri = cursor.getString(CONTACT_PHOTO_URI)
            return if (photoUri == null) null else Uri.parse(photoUri)
        }

        private fun getContactUri(cursor: Cursor): Uri? {
            val contactId = getContactId(cursor)
            val lookupKey = cursor.getString(CONTACT_LOOKUP_KEY)
            return Contacts.getLookupUri(contactId, lookupKey)
        }

        private fun getContactId(cursor: Cursor): Long = cursor.getLong(CONTACT_ID)
    }
}

/** The cursor as the adapter holds it once read: its rows in the loader's order, the index of its extras. */
class ContactsCursor(
    val rows: List<ContactRow>,
    // List of contact sublist headers.
    val headers: Array<String>,
    // Number of contacts that correspond to each header in headers.
    val counts: IntArray
) {
    fun getCount(): Int = rows.size
}

/** One row of the cursor, the columns of the loader's projection. */
data class ContactRow(val contactId: Long, val displayName: String, val photoId: Long, val photoUri: Uri?, val contactUri: Uri?)
