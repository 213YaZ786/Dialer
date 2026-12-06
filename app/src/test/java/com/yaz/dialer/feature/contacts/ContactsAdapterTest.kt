package com.yaz.dialer.feature.contacts

import android.database.MatrixCursor
import android.os.Bundle
import android.provider.ContactsContract.Contacts
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.dial.People
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.data.contacts.ContactDisplayPreferences
import com.yaz.dialer.data.contacts.ContactDisplayPreferences.DisplayOrder
import com.yaz.dialer.data.contacts.ContactDisplayPreferences.SortOrder
import com.yaz.dialer.data.contacts.ContactDisplayPreferencesImpl
import com.yaz.dialer.data.contacts.ContactRow
import com.yaz.dialer.data.contacts.ContactsCursor
import com.yaz.dialer.data.contacts.ContactsCursorLoader
import com.yaz.dialer.data.settings.SettingsStore
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The contacts tab as LineageOS Dialer's ContactsAdapter binds it and its display options choose (Apache-2.0, The
 * Android Open Source Project): the header shown on each sublist's first row only, the add row first under "+", the
 * Name format choosing the name column and Sort by the sort key, both kept in the app's settings store.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsAdapter.java#onBindViewHolder
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsCursorLoader.java#ContactsCursorLoader
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contacts/displaypreference/ContactDisplayPreferences.java#ContactDisplayPreferences
 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36])
class ContactsAdapterTest {

    private fun row(id: Long, name: String) = ContactRow(id, name, 0L, null, null)

    // Three sublists: A holds two rows, B one, C three, as the provider's index extras count them.
    private val cursor = ContactsCursor(
        listOf(row(1, "Amazigh"), row(2, "Anna"), row(3, "Bob"), row(4, "Chen"), row(5, "Clara"), row(6, "Cyril")),
        arrayOf("A", "B", "C"),
        intArrayOf(2, 1, 3)
    )

    private fun bound(adapter: ContactsAdapter, positions: IntRange) =
        positions.map { position -> ContactViewHolder().also { adapter.onBindViewHolder(it, position) } }

    @Test
    fun theAddRowComesFirstUnderPlus() {
        val adapter = ContactsAdapter(cursor, Header.ADD_CONTACT)
        assertEquals(7, adapter.getItemCount())
        assertEquals(ADD_CONTACT_VIEW_TYPE, adapter.getItemViewType(0))
        assertEquals(CONTACT_VIEW_TYPE, adapter.getItemViewType(1))
        assertEquals("+", adapter.getHeaderString(0))
        assertEquals(listOf("A", "A", "B", "C", "C", "C"), (1..6).map(adapter::getHeaderString))
    }

    @Test
    fun theHeaderShowsOnEachSublistsFirstRowOnly() {
        val holders = bound(ContactsAdapter(cursor, Header.ADD_CONTACT), 1..6)
        assertEquals(listOf(true, false, true, true, false, false), holders.map { it.showHeader })
        assertEquals(listOf("A", "A", "B", "C", "C", "C"), holders.map { it.headerText })
        assertEquals(listOf("Amazigh", "Anna", "Bob", "Chen", "Clara", "Cyril"), holders.map { it.name })
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L), holders.map { it.contactId })
    }

    @Test
    fun withoutTheAddRowTheFirstContactShowsItsHeader() {
        val adapter = ContactsAdapter(cursor, Header.NONE)
        assertEquals(6, adapter.getItemCount())
        assertEquals(CONTACT_VIEW_TYPE, adapter.getItemViewType(0))
        assertEquals(listOf(true, false, true, true, false, false), bound(adapter, 0..5).map { it.showHeader })
    }

    @Test
    fun beforeTheCursorOnlyTheAddRowIsThere() {
        val adapter = ContactsAdapter(null, Header.ADD_CONTACT)
        assertEquals(1, adapter.getItemCount())
        assertEquals(ADD_CONTACT_VIEW_TYPE, adapter.getItemViewType(0))
        assertEquals(emptyList<String>(), adapter.getHeaders())
    }

    @Test
    fun aCursorWithoutItsIndexNamesNoHeader() {
        val adapter = ContactsAdapter(ContactsCursor(listOf(row(1, "Amazigh")), emptyArray(), IntArray(0)), Header.ADD_CONTACT)
        assertEquals("", adapter.getHeaderString(1))
    }

    @Test
    fun eachRowKnowsItsPlaceInItsSublist() {
        val adapter = ContactsAdapter(cursor, Header.ADD_CONTACT)
        assertEquals(listOf(0 to 2, 1 to 2, 0 to 1, 0 to 3, 1 to 3, 2 to 3), (1..6).map(adapter::getSegment))
        assertEquals(listOf("A", "B", "C"), adapter.getHeaders())
        assertEquals(listOf(1, 3, 4), listOf("A", "B", "C").map(adapter::getPositionForHeader))
        assertEquals("add", adapter.getItemKey(0))
        assertEquals("person/4", adapter.getItemKey(4))
    }

    private fun entry(id: Long, name: String) =
        PhoneEntry(contactId = id, name = name, number = "+3361234567$id", digits = "+3361234567$id", photo = null, starred = false)

    @Test
    fun aSearchKeepsTheCountsOfTheRowsItFinds() {
        val people = People.of(listOf("Amazigh", "Anna", "Bob", "Chen", "Clara", "Cyril").mapIndexed { i, name -> entry(i + 1L, name) })
        val all = shownCursor(cursor, people, "")
        assertEquals(6, all.cursor.getCount())
        assertArrayEquals(intArrayOf(2, 1, 3), all.cursor.counts)
        val found = shownCursor(cursor, people, "c")
        assertEquals(listOf(4L, 5L, 6L), found.cursor.rows.map { it.contactId })
        assertArrayEquals(arrayOf("C"), found.cursor.headers)
        assertArrayEquals(intArrayOf(3), found.cursor.counts)
        // A contact the phone book does not hold (no number read yet) leaves its sublist's count.
        val withoutBob = shownCursor(cursor, people.filter { it.id != 3L }, "")
        assertArrayEquals(arrayOf("A", "C"), withoutBob.cursor.headers)
        assertArrayEquals(intArrayOf(2, 3), withoutBob.cursor.counts)
        assertEquals("Chen", withoutBob.people[4L]?.name)
    }

    @Test
    fun theCursorsNameIsTheOneShown() {
        val people = People.of(listOf(entry(1, "Joëlle Martin")))
        val shown = shownCursor(ContactsCursor(listOf(row(1, "Martin, Joëlle")), arrayOf("M"), intArrayOf(1)), people, "")
        assertEquals("Martin, Joëlle", shown.people[1L]?.name)
    }

    private class Chosen(var display: DisplayOrder, var sort: SortOrder) : ContactDisplayPreferences {
        override fun getDisplayOrder() = display
        override fun setDisplayOrder(displayOrder: DisplayOrder) {
            display = displayOrder
        }
        override fun getSortOrder() = sort
        override fun setSortOrder(sortOrder: SortOrder) {
            sort = sortOrder
        }
    }

    @Test
    fun nameFormatPicksTheNameColumnAndSortByTheSortKey() {
        val first = Chosen(DisplayOrder.PRIMARY, SortOrder.BY_PRIMARY)
        assertArrayEquals(ContactsCursorLoader.CONTACTS_PROJECTION_DISPLAY_NAME_PRIMARY, ContactsCursorLoader.getProjection(first))
        assertEquals(Contacts.SORT_KEY_PRIMARY, ContactsCursorLoader.getSortKey(first))
        assertEquals("display_name IS NOT NULL AND has_phone_number=1", ContactsCursorLoader.getWhere(first, true))
        assertEquals("display_name IS NOT NULL", ContactsCursorLoader.getWhere(first, false))

        val last = Chosen(DisplayOrder.ALTERNATIVE, SortOrder.BY_ALTERNATIVE)
        assertArrayEquals(ContactsCursorLoader.CONTACTS_PROJECTION_DISPLAY_NAME_ALTERNATIVE, ContactsCursorLoader.getProjection(last))
        assertEquals(Contacts.SORT_KEY_ALTERNATIVE, ContactsCursorLoader.getSortKey(last))
        assertEquals("display_name_alt IS NOT NULL AND has_phone_number=1", ContactsCursorLoader.getWhere(last, true))

        // Each choice alone: names first name first, sorted by last name.
        val mixed = Chosen(DisplayOrder.PRIMARY, SortOrder.BY_ALTERNATIVE)
        assertEquals(Contacts.DISPLAY_NAME_PRIMARY, ContactsCursorLoader.getProjection(mixed)[ContactsCursorLoader.CONTACT_DISPLAY_NAME])
        assertEquals(Contacts.SORT_KEY_ALTERNATIVE, ContactsCursorLoader.getSortKey(mixed))
    }

    @Test
    fun theDisplayAndSortNamesFollowTheChoices() {
        val chosen = Chosen(DisplayOrder.PRIMARY, SortOrder.BY_PRIMARY)
        assertEquals("Joëlle Martin", chosen.getDisplayName("Joëlle Martin", "Martin, Joëlle"))
        assertEquals("Joëlle Martin", chosen.getSortName("Joëlle Martin", "Martin, Joëlle"))
        chosen.setDisplayOrder(DisplayOrder.ALTERNATIVE)
        chosen.setSortOrder(SortOrder.BY_ALTERNATIVE)
        assertEquals("Martin, Joëlle", chosen.getDisplayName("Joëlle Martin", "Martin, Joëlle"))
        assertEquals("Martin, Joëlle", chosen.getSortName("Joëlle Martin", "Martin, Joëlle"))
        // No alternative name: the primary one, whatever the choice.
        assertEquals("Bob", chosen.getDisplayName("Bob", null))
        assertEquals("Bob", chosen.getSortName("Bob", ""))
    }

    @Test
    fun theChoicesAreKeptInTheSettingsStore() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val store = SettingsStore(context)
        val preferences = ContactDisplayPreferencesImpl(store)
        assertEquals(DisplayOrder.PRIMARY, preferences.getDisplayOrder())
        assertEquals(SortOrder.BY_PRIMARY, preferences.getSortOrder())
        preferences.setDisplayOrder(DisplayOrder.ALTERNATIVE)
        preferences.setSortOrder(SortOrder.BY_ALTERNATIVE)
        assertEquals(DisplayOrder.ALTERNATIVE, store.current.displayOrder)
        assertEquals(SortOrder.BY_ALTERNATIVE, store.current.sortOrder)
        // Read back from settings.json by a new store, as the app opening again.
        val again = ContactDisplayPreferencesImpl(SettingsStore(context))
        assertEquals(DisplayOrder.ALTERNATIVE, again.getDisplayOrder())
        assertEquals(SortOrder.BY_ALTERNATIVE, again.getSortOrder())
        again.setDisplayOrder(DisplayOrder.PRIMARY)
        again.setSortOrder(SortOrder.BY_PRIMARY)
        assertEquals(DisplayOrder.PRIMARY, ContactDisplayPreferencesImpl(SettingsStore(context)).getDisplayOrder())
    }

    @Test
    fun theLoaderReadsItsCursorsRowsAndIndex() {
        val matrix = MatrixCursor(ContactsCursorLoader.CONTACTS_PROJECTION_DISPLAY_NAME_PRIMARY)
        matrix.addRow(arrayOf<Any?>(7L, "Amazigh Ait Ali", 0L, null, "lookup7"))
        matrix.addRow(arrayOf<Any?>(8L, "Bob", 0L, null, "lookup8"))
        matrix.setExtras(
            Bundle().apply {
                putStringArray(Contacts.EXTRA_ADDRESS_BOOK_INDEX_TITLES, arrayOf("A", "B"))
                putIntArray(Contacts.EXTRA_ADDRESS_BOOK_INDEX_COUNTS, intArrayOf(1, 1))
            }
        )
        val read = ContactsCursorLoader.updateCursor(matrix)
        assertEquals(listOf(7L, 8L), read.rows.map { it.contactId })
        assertEquals(listOf("Amazigh Ait Ali", "Bob"), read.rows.map { it.displayName })
        assertArrayEquals(arrayOf("A", "B"), read.headers)
        assertArrayEquals(intArrayOf(1, 1), read.counts)
    }
}
