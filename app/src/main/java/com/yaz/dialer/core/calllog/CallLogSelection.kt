package com.yaz.dialer.core.calllog

/**
 * What a selection of Recents deletes, after LineageOS Dialer's CallLogAdapter (Apache-2.0, The Android Open Source
 * Project): its selectedItems are deleted one by one by deleteSelectedItems, and a row of the log stands for every
 * call of its group, the ids getCallIds copies from the rows of the group. Here [selectedItems] are the keys of the
 * cards taken (a group's newest call id, as the list keys its cards) and each one deletes the ids of its whole group.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogAdapter.java#deleteSelectedItems
 * not ported: CallLogAsyncTaskUtil.deleteVoicemail and voicemailUri (no visual voicemail here: the ids go to [delete],
 * Recents' UndoDelete), LogUtil.i (no personal data in logs)
 */
fun deleteSelectedItems(selectedItems: Set<Long>, groups: List<CallGroup>, delete: (List<Long>) -> Unit) {
    val callIds = ArrayList<Long>()
    for (group in groups) {
        if (group.first.id in selectedItems) {
            callIds.addAll(getCallIds(group, group.count).asList())
        }
    }
    if (callIds.isNotEmpty()) delete(callIds)
}

/**
 * @param groupSize Number of calls associated with the current call log row.
 * @return Array of call Ids.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogAdapter.java#getCallIds
 * not ported: the cursor's position kept and restored (the group holds its calls as a list)
 */
fun getCallIds(group: CallGroup, groupSize: Int): LongArray {
    val ids = LongArray(groupSize)
    // Copy the ids of the rows in the group.
    for (index in 0 until groupSize) {
        ids[index] = group.calls[index].id
    }
    return ids
}
