package com.yaz.dialer.core.calllog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LineageOS Dialer's CallLogAdapter rule checked on fixed groups: a selected row deletes every call of its group
 * (getCallIds), the rows not selected keep theirs, nothing selected deletes nothing.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogAdapter.java#deleteSelectedItems
 * not ported: deleteSelectedItems and getCallIds themselves (the code under test, in CallLogSelection.kt)
 */
class CallLogSelectionTest {

    private fun entry(id: Long, number: String) =
        CallEntry(id, number, null, CallKind.INCOMING, 100 - id, 0, false, null, false)

    // Three rows: three calls of one number, one call alone, two calls of another number.
    private val groups = listOf(
        CallGroup(listOf(entry(1, "0612345678"), entry(2, "0612345678"), entry(3, "0612345678"))),
        CallGroup(listOf(entry(4, "0698765432"))),
        CallGroup(listOf(entry(5, "0711111111"), entry(6, "0711111111")))
    )

    private fun deleted(selectedItems: Set<Long>): List<Long>? {
        var ids: List<Long>? = null
        deleteSelectedItems(selectedItems, groups) { ids = it }
        return ids
    }

    @Test
    fun getCallIdsCopiesTheGroup() =
        assertEquals(listOf(1L, 2, 3), getCallIds(groups[0], groups[0].count).asList())

    @Test
    fun aSelectedRowDeletesItsWholeGroup() =
        assertEquals(listOf(1L, 2, 3), deleted(setOf(1L)))

    @Test
    fun severalRowsDeleteTheirGroupsOnly() =
        assertEquals(listOf(1L, 2, 3, 5, 6), deleted(setOf(5L, 1L)))

    @Test
    fun onlyAGroupsKeyCounts() = assertEquals(null, deleted(setOf(2L, 6L)))

    @Test
    fun nothingSelectedDeletesNothing() = assertEquals(null, deleted(emptySet()))

    @Test
    fun everyRowSelectedDeletesEveryCall() {
        val ids = deleted(setOf(1L, 4L, 5L)).orEmpty()
        assertEquals(6, ids.size)
        assertTrue(ids.containsAll(listOf(1L, 2, 3, 4, 5, 6)))
    }
}
