package com.yaz.dialer.core.calllog

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The selection of LineageOS Dialer's CallLogQueryHandler.fetchCalls checked on a fixed log: `Calls.TYPE = callType`
 * above CALL_TYPE_ALL, the account's PHONE_ACCOUNT_COMPONENT_NAME and PHONE_ACCOUNT_ID, both at once.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/database/CallLogQueryHandler.java#fetchCalls
 * not ported: fetchCalls itself (the code under test, in CallFilter.kt)
 */
class CallFilterTest {

    private val sim = "com.android.phone/com.android.services.telephony.TelephonyConnectionService"

    private fun entry(id: Long, kind: CallKind, accountId: String? = "1") =
        CallEntry(id, "0612345678", null, kind, id, 0, false, null, false, accountComponentName = accountId?.let { sim }, accountId = accountId)

    private val calls = listOf(
        entry(1, CallKind.INCOMING),
        entry(2, CallKind.OUTGOING, "2"),
        entry(3, CallKind.MISSED),
        entry(4, CallKind.REJECTED),
        entry(5, CallKind.BLOCKED, "2"),
        entry(6, CallKind.OUTGOING),
        entry(7, CallKind.INCOMING, null)
    )

    private fun fetchCalls(callType: CallKind?, accountComponentName: String? = null, accountId: String? = null) =
        calls.filter { CallLogQueryHandler.fetchCalls(it, callType, accountComponentName, accountId) }.map { it.id }

    @Test
    fun callTypeAll() = assertEquals(listOf(1L, 2, 3, 4, 5, 6, 7), fetchCalls(CallLogQueryHandler.CALL_TYPE_ALL))

    @Test
    fun callTypeEach() {
        assertEquals(listOf(1L, 7), fetchCalls(CallKind.INCOMING))
        assertEquals(listOf(2L, 6), fetchCalls(CallKind.OUTGOING))
        assertEquals(listOf(3L), fetchCalls(CallKind.MISSED))
        assertEquals(listOf(5L), fetchCalls(CallKind.BLOCKED))
    }

    @Test
    fun rejectedUnderAllOnly() {
        listOf(CallKind.INCOMING, CallKind.OUTGOING, CallKind.MISSED, CallKind.BLOCKED).forEach {
            assertEquals(false, fetchCalls(it).contains(4L))
        }
        assertEquals(true, fetchCalls(CallLogQueryHandler.CALL_TYPE_ALL).contains(4L))
    }

    @Test
    fun account() = assertEquals(listOf(2L, 5), fetchCalls(CallLogQueryHandler.CALL_TYPE_ALL, sim, "2"))

    @Test
    fun callTypeAndAccount() = assertEquals(listOf(6L), fetchCalls(CallKind.OUTGOING, sim, "1"))

    @Test
    fun accountOfAnotherComponent() = assertEquals(emptyList<Long>(), fetchCalls(CallLogQueryHandler.CALL_TYPE_ALL, "com.example/.Service", "1"))
}
