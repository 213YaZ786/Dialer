package com.yaz.dialer.core.calllog

/**
 * Which calls Recents lists under its filters: LineageOS Dialer's CallLogQueryHandler.fetchCalls (Apache-2.0, The
 * Android Open Source Project), its `where` read as a predicate over the log already loaded. A call type above
 * CALL_TYPE_ALL adds `Calls.TYPE = callType` (here the call's [CallKind]); the account chosen in Recents' filters adds
 * the call's PHONE_ACCOUNT_COMPONENT_NAME and PHONE_ACCOUNT_ID being that account's. A declined call (REJECTED_TYPE)
 * has no type of its own in the model's filter, so it shows under All only.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/database/CallLogQueryHandler.java#fetchCalls
 * not ported: Voicemails.DELETED, newOnly, newerThan, the voicemail selection clause and the exclusion of
 * VOICEMAIL_TYPE under all (no voicemail tab here), the Duo video clause (Google's app), the limit and the sort (the
 * log is read whole, newest first, by CallHistory), startQuery and its token (the predicate runs on the list loaded)
 */
object CallLogQueryHandler {

    /** No type chosen. */
    val CALL_TYPE_ALL: CallKind? = null

    /**
     * True when [entry] passes the chosen [callType] (CALL_TYPE_ALL for all) and the chosen account, given as its
     * [accountComponentName] (the handle's component, flattened as the call log keeps it) and [accountId], both null
     * for all accounts.
     */
    fun fetchCalls(entry: CallEntry, callType: CallKind?, accountComponentName: String?, accountId: String?): Boolean {
        val where = ArrayList<Boolean>()
        if (callType != CALL_TYPE_ALL) {
            where.add(entry.kind == callType)
        }
        if (accountComponentName != null) {
            where.add(entry.accountComponentName == accountComponentName && entry.accountId == accountId)
        }
        return where.all { it }
    }
}
