package com.yaz.dialer.screenshot

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.icu.text.AlphabeticIndex
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Contacts
import com.yaz.dialer.core.dial.PhoneEntry
import org.robolectric.Robolectric
import java.text.Collator
import java.util.Locale

/**
 * Android's contacts provider is not on the JVM: this stand-in under its authority answers the contacts tab's loader
 * (ContactsCursorLoader: Contacts.CONTENT_URI with the address book index asked) as the provider does, for the people
 * a test serves, registered as Robolectric's guide registers a provider (Robolectric.setupContentProvider), as
 * SettingsBothWaysTest's StandInContacts. Any other query gets no cursor, as with no provider at all.
 * The rows: each contact once, DISPLAY_NAME_PRIMARY its name, DISPLAY_NAME_ALTERNATIVE the family name first and a
 * comma (NameSplitter.join, givenNameFirst false), sorted by bucket, then name, of the sort key asked, as the provider
 * rewrites SORT_KEY_PRIMARY and SORT_KEY_ALTERNATIVE (phonebook_bucket, sort_key COLLATE PHONEBOOK).
 * The index: each bucket's label and count, in that order (getFastScrollingIndexExtras), the labels those of
 * ContactLocaleUtils' ContactLocaleUtilsBase: ICU's AlphabeticIndex over the default label locales, English first, and
 * one more bucket, "#", for what starts with a number (Apache-2.0, The Android Open Source Project).
 * https://raw.githubusercontent.com/LineageOS/android_packages_providers_ContactsProvider/lineage-23.0/src/com/android/providers/contacts/ContactLocaleUtils.java#ContactLocaleUtilsBase
 * https://raw.githubusercontent.com/LineageOS/android_packages_providers_ContactsProvider/lineage-23.0/src/com/android/providers/contacts/ContactsProvider2.java#getFastScrollingIndexExtras
 * https://raw.githubusercontent.com/LineageOS/android_packages_providers_ContactsProvider/lineage-23.0/src/com/android/providers/contacts/NameSplitter.java#join
 * not ported: getLocalesForBuckets (the JVM's one locale, English, then the default label locales), HanziToPinyin (no Chinese name served), getNameLookupKeys
 */
class ContactsStandIn : ContentProvider() {

    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        if (uri == Phone.CONTENT_URI && phones.isNotEmpty()) {
            return phoneRows(projection)
        }
        if (uri.pathSegments.firstOrNull() != "contacts" || !uri.getBooleanQueryParameter(Contacts.EXTRA_ADDRESS_BOOK_INDEX, false)) {
            return null
        }
        val byAlternative = sortOrder.orEmpty().startsWith(Contacts.SORT_KEY_ALTERNATIVE)
        val contacts = people.groupBy { it.contactId }.map { (id, numbers) ->
            val name = numbers.first().name
            Contact(id, name, join(name), if (byAlternative) join(name) else name)
        }
        val collator = Collator.getInstance(Locale.ENGLISH)
        val sorted = contacts.sortedWith { a, b ->
            val bucket = getBucketIndex(a.sortKey).compareTo(getBucketIndex(b.sortKey))
            if (bucket != 0) bucket else collator.compare(a.sortKey, b.sortKey)
        }
        val columns = projection ?: arrayOf(Contacts._ID, Contacts.DISPLAY_NAME_PRIMARY)
        val cursor = MatrixCursor(columns)
        sorted.forEach { contact ->
            cursor.addRow(
                columns.map<String, Any?> { column ->
                    when (column) {
                        Contacts._ID -> contact.id
                        Contacts.DISPLAY_NAME_PRIMARY -> contact.primary
                        Contacts.DISPLAY_NAME_ALTERNATIVE -> contact.alternative
                        Contacts.PHOTO_ID -> 0L
                        Contacts.LOOKUP_KEY -> "stand-in-${contact.id}"
                        else -> null
                    }
                }.toTypedArray()
            )
        }
        // Each bucket's label and how many rows it holds, the buckets in their order.
        val labels = ArrayList<String>()
        val counts = ArrayList<Int>()
        var lastBucket = Int.MIN_VALUE
        sorted.forEach { contact ->
            val bucket = getBucketIndex(contact.sortKey)
            if (bucket == lastBucket) {
                counts[counts.lastIndex] = counts.last() + 1
            } else {
                labels += getBucketLabel(bucket)
                counts += 1
                lastBucket = bucket
            }
        }
        cursor.setExtras(
            Bundle().apply {
                putStringArray(Contacts.EXTRA_ADDRESS_BOOK_INDEX_TITLES, labels.toTypedArray())
                putIntArray(Contacts.EXTRA_ADDRESS_BOOK_INDEX_COUNTS, counts.toIntArray())
            }
        )
        return cursor
    }

    // The phone book's rows (Phone.CONTENT_URI, the dialpad's matches as SearchContactsCursorLoader reads them): one row
    // per number served, in the columns asked, the lookup key one per contact, as the provider's PHONES case answers
    // from its data view (the phone mimetype's rows, setTablesAndProjectionMapForData's columns).
    // https://raw.githubusercontent.com/LineageOS/android_packages_providers_ContactsProvider/lineage-23.0/src/com/android/providers/contacts/ContactsProvider2.java#L7006-L7018
    private fun phoneRows(projection: Array<out String>?): Cursor {
        val columns = projection ?: arrayOf(Phone._ID, Phone.NUMBER)
        val cursor = MatrixCursor(columns)
        phones.forEachIndexed { i, phone ->
            val entry = phone.entry
            cursor.addRow(
                columns.map<String, Any?> { column ->
                    when (column) {
                        Phone._ID -> i + 1L
                        Phone.TYPE -> phone.type
                        Phone.LABEL -> phone.label
                        Phone.NUMBER -> entry.number
                        Phone.DISPLAY_NAME_PRIMARY -> entry.name
                        Phone.PHOTO_ID -> 0L
                        Phone.PHOTO_URI, Phone.PHOTO_THUMBNAIL_URI -> entry.photo
                        Phone.LOOKUP_KEY -> "stand-in-${entry.contactId}"
                        Phone.CARRIER_PRESENCE -> phone.carrierPresence
                        Phone.CONTACT_ID -> entry.contactId
                        Phone.STARRED -> if (entry.starred) 1 else 0
                        Phone.SORT_KEY_PRIMARY -> entry.name
                        Phone.SORT_KEY_ALTERNATIVE -> join(entry.name)
                        else -> null
                    }
                }.toTypedArray()
            )
        }
        return cursor
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    private class Contact(val id: Long, val primary: String, val alternative: String, val sortKey: String)

    /**
     * One number of the phone book: its entry, its type (Phone.TYPE_*), a custom label, its carrier presence, the
     * columns of a phone row the provider keeps (ContactsContract.CommonDataKinds.Phone).
     * https://raw.githubusercontent.com/LineageOS/android_packages_providers_ContactsProvider/lineage-23.0/src/com/android/providers/contacts/ContactsProvider2.java#L7006-L7018
     */
    class StandInPhone(val entry: PhoneEntry, val type: Int, val label: String? = null, val carrierPresence: Int = 0)

    companion object {
        /** The people the stand-in serves, as PhoneBook's entries: one row per contact id. */
        @Volatile
        var people: List<PhoneEntry> = emptyList()

        /** The phone book's numbers with their type, label and carrier presence; none: Phone.CONTENT_URI gets no cursor. */
        @Volatile
        var phones: List<StandInPhone> = emptyList()

        /** Registers the stand-in for these people. */
        fun serve(entries: List<PhoneEntry>) {
            people = entries
            Robolectric.setupContentProvider(ContactsStandIn::class.java, ContactsContract.AUTHORITY)
        }

        private val sDefaultLabelLocales = arrayOf(
            Locale.ENGLISH, Locale.JAPANESE, Locale.KOREAN, Locale.forLanguageTag("th"), Locale.forLanguageTag("ar"),
            Locale.forLanguageTag("he"), Locale.forLanguageTag("el"), Locale.forLanguageTag("uk"), Locale.forLanguageTag("sr")
        )

        private val mAlphabeticIndex: AlphabeticIndex.ImmutableIndex<String> by lazy {
            val ai = AlphabeticIndex<String>(sDefaultLabelLocales[0]).setMaxLabelCount(300)
            for (i in 1 until sDefaultLabelLocales.size) {
                ai.addLabels(sDefaultLabelLocales[i])
            }
            ai.buildImmutableIndex()
        }
        private val mAlphabeticIndexBucketCount by lazy { mAlphabeticIndex.bucketCount }
        private val mNumberBucketIndex by lazy { mAlphabeticIndexBucketCount - 1 }

        /** The bucket of a name; a name starting with a number goes to the # bucket, put before the overflow. */
        fun getBucketIndex(name: String): Int {
            var prefixIsNumeric = false
            val length = name.length
            var offset = 0
            while (offset < length) {
                val codePoint = Character.codePointAt(name, offset)
                // Ignore standard phone number separators and identify any string that otherwise starts with a number.
                if (Character.isDigit(codePoint)) {
                    prefixIsNumeric = true
                    break
                } else if (!Character.isSpaceChar(codePoint) && codePoint != '+'.code && codePoint != '('.code &&
                    codePoint != ')'.code && codePoint != '.'.code && codePoint != '-'.code && codePoint != '#'.code
                ) {
                    break
                }
                offset += Character.charCount(codePoint)
            }
            if (prefixIsNumeric) {
                return mNumberBucketIndex
            }
            val bucket = mAlphabeticIndex.getBucketIndex(name)
            if (bucket < 0) {
                return -1
            }
            if (bucket >= mNumberBucketIndex) {
                return bucket + 1
            }
            return bucket
        }

        /** The number of buckets in use, one more than AlphabeticIndex's for phone numbers. */
        fun getBucketCount(): Int = mAlphabeticIndexBucketCount + 1

        /** The label of a bucket: "#" for the number bucket, AlphabeticIndex's for the others, "" for none. */
        fun getBucketLabel(bucketIndex: Int): String {
            var index = bucketIndex
            if (index < 0 || index >= getBucketCount()) {
                return ""
            } else if (index == mNumberBucketIndex) {
                return "#"
            } else if (index > mNumberBucketIndex) {
                --index
            }
            return mAlphabeticIndex.getBucket(index).label
        }

        /** The sort key of a name, the name itself (ContactLocaleUtilsBase). */
        fun getSortKey(name: String): String = name

        /** The family name first, a comma, then the given names; one word stays as it is. */
        fun join(name: String): String {
            val parts = name.trim().split(' ').filter { it.isNotEmpty() }
            if (parts.size < 2) return name
            return parts.last() + ", " + parts.dropLast(1).joinToString(" ")
        }

        /** The # bucket's index. */
        fun getNumberBucketIndex(): Int = mNumberBucketIndex
    }
}
