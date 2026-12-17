/*
 * Copyright (C) 2011 The Android Open Source Project
 * Copyright (C) 2013 Android Open Kang Project
 * Copyright (C) 2023 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Ported from LineageOS's Dialer:
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsAdapter.java#updateData
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsAdapter.java#updateDisplayedData
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/DoubleDatePickerDialog.java#DoubleDatePickerDialog
 */
package com.yaz.dialer.core.callstats

import com.yaz.dialer.R
import java.util.Calendar
import java.util.TimeZone

/**
 * Adapter class to hold and handle call stat entries: CallStatsAdapter's data without its RecyclerView. updateData
 * takes the grouped calls and sums them in the total item; updateDisplayedData keeps the items whose value of the
 * chosen type is above 0, sorted descending by duration or by count.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsAdapter.java#updateData
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsAdapter.java#updateDisplayedData
 */
class CallStatsAdapter {
    val mAllItems = ArrayList<CallStatsDetails>()
    val mShownItems = ArrayList<CallStatsDetails>()
    val mTotalItem = CallStatsDetails(null, 0, null, null, null, null, null, 0)
    val mInfoLookup = HashMap<CallStatsDetails, ContactInfo>()

    var mType = -1
        private set
    var mFilterFrom = -1L
        private set
    var mFilterTo = -1L
        private set
    var mSortByDuration = true
        private set

    private val mDurationComparator = Comparator<CallStatsDetails> { o1, o2 ->
        val duration1 = o1.getRequestedDuration(mType)
        val duration2 = o2.getRequestedDuration(mType)
        // sort descending
        duration2.compareTo(duration1)
    }
    private val mCountComparator = Comparator<CallStatsDetails> { o1, o2 ->
        val count1 = o1.getRequestedCount(mType)
        val count2 = o2.getRequestedCount(mType)
        // sort descending
        count2.compareTo(count1)
    }

    fun updateData(calls: Map<ContactInfo, CallStatsDetails>, from: Long, to: Long) {
        mInfoLookup.clear()
        mFilterFrom = from
        mFilterTo = to

        mAllItems.clear()
        mTotalItem.reset()

        for ((key, call) in calls) {
            mAllItems.add(call)
            mTotalItem.mergeWith(call)
            mInfoLookup[call] = key
        }
    }

    fun updateDisplayedData(type: Int, sortByDuration: Boolean) {
        mType = type
        mSortByDuration = sortByDuration

        mShownItems.clear()

        for (call in mAllItems) {
            if (sortByDuration && call.getRequestedDuration(type) > 0) {
                mShownItems.add(call)
            } else if (!sortByDuration && call.getRequestedCount(type) > 0) {
                mShownItems.add(call)
            }
        }

        mShownItems.sortWith(if (sortByDuration) mDurationComparator else mCountComparator)
    }

    fun getItemCount(): Int = mShownItems.size

    /*
     * not ported: mContextMenuListener (copy number and edit before call: the number's page has both)
     * not ported: invalidateCache (no ContactInfoCache: the screen asks the app's PhoneIndex, as Recents)
     * not ported: startCache (the same)
     * not ported: pauseCache (the same)
     * not ported: onCreateViewHolder (the screen's lazy list)
     * not ported: onBindViewHolder (the screen's card: its updateFromInfo is the PhoneIndex lookup)
     * not ported: getItemClickIntent (the details are a dialog of the screen)
     * not ported: getTotalCallCountString (the screen's header, on its Resources)
     * not ported: getFullDurationString (the same)
     */
}

/**
 * The quick ranges of DoubleDatePickerDialog: the current month, quarter and year, the last week, month, quarter and
 * year, each a start date moved back from today (QUICKSELECTIONS' adjustStartDate), the range then running from that
 * day's start to the end of today, as onItemSelected sets the two pickers and tryNotifyDateSet reads them
 * (getMillisForPicker). [now] is the clock's time, given so a test sets it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/DoubleDatePickerDialog.java#DoubleDatePickerDialog
 * not ported: Fragment (no DialogFragment: the period pill's menu)
 * not ported: onCreateDialog (the same)
 * not ported: onStart (the same)
 * not ported: createArguments (the same)
 * not ported: onDateSet (the pill's choice goes to the route)
 * not ported: OnDateSetListener (the same)
 * not ported: onClick (no OK and Cancel: a menu row is the choice)
 * not ported: onNothingSelected (a menu picks or closes)
 * not ported: onDateChanged (no DatePicker: a Material date picker is a new Material control the app refuses)
 * not ported: setValues (the same)
 * not ported: resetPickers (the same)
 * not ported: setPicker (the same)
 * not ported: updateOkButtonState (the same; a quick range always starts before it ends)
 * not ported: tryNotifyDateSet (its reading of the pickers is getMillisForPicker below)
 * not ported: onSaveInstanceState (the route keeps the choice with rememberSaveable)
 * not ported: onRestoreInstanceState (the same)
 * not ported: getView (the quick selection spinner's ArrayAdapter: the menu draws its rows)
 * not ported: view (the same)
 */
object DoubleDatePickerDialog {

    fun interface QuickSelection {
        fun adjustStartDate(date: Calendar)
    }

    @JvmField
    val QUICKSELECTION_ENTRIES = intArrayOf(
        R.string.date_qs_currentmonth,
        R.string.date_qs_currentquarter,
        R.string.date_qs_currentyear,
        R.string.date_qs_lastweek,
        R.string.date_qs_lastmonth,
        R.string.date_qs_lastquarter,
        R.string.date_qs_lastyear
    )

    private val QUICKSELECTIONS = arrayOf(
        QuickSelection { date -> date.set(Calendar.DAY_OF_MONTH, 1) },
        QuickSelection { date ->
            val currentMonth = date.get(Calendar.MONTH)
            date.set(Calendar.MONTH, currentMonth - (currentMonth % 3))
            date.set(Calendar.DAY_OF_MONTH, 1)
        },
        QuickSelection { date ->
            date.set(Calendar.MONTH, 0)
            date.set(Calendar.DAY_OF_MONTH, 1)
        },
        QuickSelection { date -> date.add(Calendar.WEEK_OF_YEAR, -1) },
        QuickSelection { date -> date.add(Calendar.MONTH, -1) },
        QuickSelection { date -> date.add(Calendar.MONTH, -3) },
        QuickSelection { date -> date.add(Calendar.YEAR, -1) }
    )

    /** The range of quick selection [pos] (an index of [QUICKSELECTION_ENTRIES]) at [now], as from to to. */
    fun onItemSelected(pos: Int, now: Long, zone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> {
        val sel = QUICKSELECTIONS[pos]
        val from = Calendar.getInstance(zone)
        from.timeInMillis = now
        val millisTo = from.timeInMillis
        sel.adjustStartDate(from)
        val millisFrom = from.timeInMillis

        return getMillisForPicker(millisFrom, now, false, zone) to getMillisForPicker(millisTo, now, true, zone)
    }

    /**
     * A picker's day read back: its year, month and day on a calendar of the clock's time ([now], as the model's
     * Calendar.getInstance), the hour, minute and second set to 0, plus a day less a millisecond for the end of the day.
     */
    private fun getMillisForPicker(picker: Long, now: Long, endOfDay: Boolean, zone: TimeZone): Long {
        val day = Calendar.getInstance(zone)
        day.timeInMillis = picker
        val c = Calendar.getInstance(zone)
        c.timeInMillis = now
        c.set(Calendar.YEAR, day.get(Calendar.YEAR))
        c.set(Calendar.MONTH, day.get(Calendar.MONTH))
        c.set(Calendar.DAY_OF_MONTH, day.get(Calendar.DAY_OF_MONTH))
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)

        var millis = c.timeInMillis
        if (endOfDay) {
            millis += 24L * 60L * 60L * 1000L - 1L
        }

        return millis
    }
}
