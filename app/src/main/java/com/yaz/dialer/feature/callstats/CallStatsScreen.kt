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
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsFragment.java#CallStatsFragment
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsListItemViewHolder.java#setDetails
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsListItemViewHolder.java#getDetailValue
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsListItemViewHolder.java#getCallCountString
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsListItemViewHolder.java#getDurationString
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsDetailActivity.java#CallStatsDetailActivity
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/widget/LinearColorBar.java#onDraw
 * drawn with Dialer's own Recents filter pills and person card (and the app's Helplines page, its frame, grid and dialog):
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#Filters
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#CallLine
 * not ported: Filters (its pills and menu only), CallLine (its card only)
 * not ported: callBack (CallLine's call button: a statistics card has none, Call is in its details)
 * not ported: details (the card's parameter of that name)
 * not ported: fetchCalls (CallStatsRoute's produceState calls CallStatsQueryHandler.fetchCalls)
 * not ported: onCallsFetched (CallStatsScreen's adapter: updateData then updateDisplayedData)
 * not ported: onDateSet (CallStatsRoute's lambda of that name)
 * not ported: onFilterChanged (CallStatsRoute's lambda of that name)
 * not ported: refreshData (CallStatsRoute's LifecycleResumeEffect)
 * not ported: updateEmptyVisibilityAndMessage (CallStatsScreen's when: permission, loading, empty)
 * not ported: updateData (CallStatsDetail's body)
 * not ported: onDraw (LinearColorBar's Canvas below)
 */
package com.yaz.dialer.feature.callstats

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.provider.CallLog.Calls
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telecom.PhoneAccountHandle
import android.text.TextUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yaz.dialer.R
import com.yaz.dialer.core.call.Dialing
import com.yaz.dialer.core.calllog.CallKind
import com.yaz.dialer.core.callstats.CallStatsAdapter
import com.yaz.dialer.core.callstats.CallStatsDetails
import com.yaz.dialer.core.callstats.CallStatsQueryHandler
import com.yaz.dialer.core.callstats.ContactInfo
import com.yaz.dialer.core.callstats.DoubleDatePickerDialog
import com.yaz.dialer.core.dial.ContactLook
import com.yaz.dialer.core.dial.Numbers
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.core.dial.PrivateNames
import com.yaz.dialer.core.dial.T9
import com.yaz.dialer.data.calllog.PhoneAccountUtils
import com.yaz.dialer.data.calllog.TelecomUtil
import com.yaz.dialer.data.contacts.PhoneBook
import com.yaz.dialer.data.contacts.PhoneIndex
import com.yaz.dialer.feature.contacts.ItemLeadingAvatarSize
import com.yaz.dialer.feature.recents.CARD_MIN_WIDTH
import com.yaz.dialer.feature.recents.CardRow
import com.yaz.dialer.feature.recents.kindIcon
import com.yaz.dialer.feature.recents.kindTint
import com.yaz.dialer.ui.component.ContactAvatar
import com.yaz.dialer.ui.component.EmptyZone
import com.yaz.dialer.ui.component.FloatingFrame
import com.yaz.dialer.ui.component.FloatingTop
import com.yaz.dialer.ui.component.LoadingMark
import com.yaz.dialer.ui.component.MenuPill
import com.yaz.dialer.ui.component.PageGutter
import com.yaz.dialer.ui.component.DropdownMenuGroup
import com.yaz.dialer.ui.component.GlassMenu
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.SelectableDropdownMenuItem
import com.yaz.dialer.ui.component.WholeText
import com.yaz.dialer.ui.component.ZoneAlertDialog
import com.yaz.dialer.feature.settings.FadedEdgeBox
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.component.rememberPermissionAsk
import com.yaz.dialer.ui.icon.AppIcons
import java.text.NumberFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

/** The model's mCallTypeFilter for every type. */
const val CALL_TYPE_ALL = -1

/** The period pill's All time: no date filter (mFilterFrom and mFilterTo at -1). */
const val ALL_TIME = -1

/**
 * The statistics page, CallStatsFragment's life: its filters (account, call type, period, sort) kept across a rotation;
 * the calls fetched off the main thread (CallStatsQueryHandler.fetchCalls on Dispatchers.IO) again when the account or
 * the period changes, as onFilterChanged and onDateSet call fetchCalls; the type and the sort only redraw
 * (updateDisplayedData); the call log or the contacts changed while away, read again on the return (mObserver, onResume
 * and refreshData).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsFragment.java#CallStatsFragment
 * not ported: onCreate (the route's remembers; the adapter is the screen's)
 * not ported: onCreateView (Compose)
 * not ported: onViewCreated (Compose)
 * not ported: onCreateOptionsMenu (no top bar: the sort and the period are pills)
 * not ported: onOptionsItemSelected (the pills' menus)
 * not ported: onEmptyViewActionButtonClicked (EmptyZone's Allow, the app's rememberPermissionAsk)
 * not ported: permissionLauncher (the same)
 * not ported: onPause (no ContactInfoCache to pause)
 * not ported: onDestroy (DisposableEffect unregisters the observer)
 * not ported: updateHeader's date_filter line (the period pill names the range; formatDateRange writes an en dash)
 *
 * [onDial] gives a number to the dialpad when the call cannot be placed, as Helplines' route.
 */
@Composable
fun CallStatsRoute(onDial: (String) -> Unit) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val book: PhoneBook = koinInject()
    val contacts by book.entries.collectAsState()
    var mHasReadCallLogPermission by remember { mutableStateOf(hasReadCallLog(context)) }
    var mAccountFilter by rememberSaveable { mutableStateOf<PhoneAccountHandle?>(null) }
    var mCallTypeFilter by rememberSaveable { mutableIntStateOf(CALL_TYPE_ALL) }
    var mPeriod by rememberSaveable { mutableIntStateOf(ALL_TIME) }
    var mFilterFrom by rememberSaveable { mutableLongStateOf(-1L) }
    var mFilterTo by rememberSaveable { mutableLongStateOf(-1L) }
    var mSortByDuration by rememberSaveable { mutableStateOf(true) }
    var mRefreshDataRequired by remember { mutableStateOf(false) }
    var refreshes by remember { mutableIntStateOf(0) }

    // mObserver: the call log or the contacts changed, the data is read again at the next resume.
    DisposableEffect(context) {
        val mObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                mRefreshDataRequired = true
            }
        }
        val cr = context.contentResolver
        try {
            cr.registerContentObserver(CallLog.CONTENT_URI, true, mObserver)
            cr.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, mObserver)
        } catch (e: SecurityException) {
            // A provider that refuses to be followed: the page is read again only when reopened.
        }
        onDispose { cr.unregisterContentObserver(mObserver) }
    }
    // onResume: the permission given meanwhile, or a change seen, fetch again (refreshData).
    LifecycleResumeEffect(Unit) {
        val hasReadCallLogPermission = hasReadCallLog(context)
        if (!mHasReadCallLogPermission && hasReadCallLogPermission) {
            mRefreshDataRequired = true
        }
        mHasReadCallLogPermission = hasReadCallLogPermission
        if (mRefreshDataRequired) {
            refreshes++
            mRefreshDataRequired = false
        }
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) { if (book.canRead()) book.refresh() }
    val ask = rememberPermissionAsk(
        arrayOf(Manifest.permission.READ_CALL_LOG),
        title = "Call history is off",
        message = "Allow Call logs for Dialer in Android's settings",
        onRefused = { haptics.reject() }
    ) { mHasReadCallLogPermission = hasReadCallLog(context) }

    // fetchCalls: on the worker thread, then onCallsFetched's data (null until it is back: mDataLoaded false).
    val calls by produceState<Map<ContactInfo, CallStatsDetails>?>(null, mHasReadCallLogPermission, mFilterFrom, mFilterTo, mAccountFilter, refreshes) {
        value = if (!mHasReadCallLogPermission) emptyMap() else withContext(Dispatchers.IO) {
            CallStatsQueryHandler(context.applicationContext).fetchCalls(mFilterFrom, mFilterTo, mAccountFilter)
        }
    }
    val accounts = remember(context, mHasReadCallLogPermission) { createAccountAdapter(context) }

    CallStatsScreen(
        calls = calls,
        hasReadCallLogPermission = mHasReadCallLogPermission,
        callTypeFilter = mCallTypeFilter,
        accountFilter = mAccountFilter,
        accounts = accounts,
        period = mPeriod,
        filterFrom = mFilterFrom,
        filterTo = mFilterTo,
        sortByDuration = mSortByDuration,
        contacts = contacts,
        onFilterChanged = { account, callType ->
            mAccountFilter = account
            mCallTypeFilter = callType
        },
        onDateSet = { period ->
            mPeriod = period
            if (period == ALL_TIME) {
                mFilterFrom = -1L
                mFilterTo = -1L
            } else {
                val (from, to) = DoubleDatePickerDialog.onItemSelected(period, System.currentTimeMillis())
                mFilterFrom = from
                mFilterTo = to
            }
        },
        onSortChanged = { mSortByDuration = it },
        onAllow = ask,
        initiateCall = { number -> if (!Dialing.call(context, number)) onDial(number) }
    )
}

private fun hasReadCallLog(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED

/**
 * The calling accounts the statistics filter on, as FilterSpinnerHelper's createAccountAdapter (Recents' copy): Telecom's
 * call capable accounts, each named by PhoneAccountUtils' label, an account without a label skipped.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/FilterSpinnerHelper.java#createAccountAdapter
 * not ported: the "all accounts" item (All calls clears the account), the ArrayAdapter (the kit's menu draws the items)
 */
private fun createAccountAdapter(context: Context): List<Pair<PhoneAccountHandle, String>> {
    val items = ArrayList<Pair<PhoneAccountHandle, String>>()
    for (account in TelecomUtil.getCallCapablePhoneAccounts(context)) {
        val displayName = PhoneAccountUtils.getAccountLabel(context, account)
        if (!TextUtils.isEmpty(displayName)) {
            items.add(account to displayName!!)
        }
    }
    return items
}

/**
 * The statistics drawn from the data and the choices it is given (a test draws it with fixed data): the title, the
 * total line (updateHeader), the three pills, then one card per number in as many columns as the width holds
 * (Helplines' grid); a card's tap its details. [calls] null: loading; the model's empty view
 * (updateEmptyVisibilityAndMessage) on EmptyZone.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsFragment.java#CallStatsFragment
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CallStatsScreen(
    calls: Map<ContactInfo, CallStatsDetails>?,
    hasReadCallLogPermission: Boolean,
    callTypeFilter: Int,
    accountFilter: PhoneAccountHandle?,
    accounts: List<Pair<PhoneAccountHandle, String>>,
    period: Int,
    filterFrom: Long,
    filterTo: Long,
    sortByDuration: Boolean,
    contacts: List<PhoneEntry>,
    onFilterChanged: (PhoneAccountHandle?, Int) -> Unit,
    onDateSet: (Int) -> Unit,
    onSortChanged: (Boolean) -> Unit,
    onAllow: () -> Unit,
    initiateCall: (String) -> Unit,
    initialDetails: Int? = null,
    initialMenu: Int? = null
) {
    val res = LocalContext.current.resources
    val index = remember(contacts, PrivateNames.version.intValue) { PhoneIndex(contacts) }
    // onCallsFetched: the adapter's data, then what is shown for the type and the sort.
    val mAdapter = remember(calls, filterFrom, filterTo) {
        CallStatsAdapter().apply { if (calls != null) updateData(calls, filterFrom, filterTo) }
    }
    val shown = remember(mAdapter, callTypeFilter, sortByDuration) {
        mAdapter.updateDisplayedData(callTypeFilter, sortByDuration)
        mAdapter.mShownItems.toList()
    }
    val mDataLoaded = calls != null
    var mDialog by remember { mutableStateOf(initialDetails?.let { shown.getOrNull(it) }) }
    val listState = rememberLazyListState()

    fun isListEmpty() = mDataLoaded && shown.isEmpty()

    FloatingFrame(
        bottom = 0.dp,
        scroll = listState,
        top = { FloatingTop(stringResource(R.string.call_stats_title)) }
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val gap = 8.dp
            val inner = maxWidth - PageGutter * 2
            val columns = ((inner + gap) / (CARD_MIN_WIDTH + gap)).toInt().coerceIn(1, 4)
            val cell = (inner - gap * (columns - 1)) / columns
            val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            // Each card moves in place when a filter or the sort changes the list, by LazyItemScope's animateItem on the
            // theme's MotionScheme.expressive() specs, as Recents' cards: the fades on defaultEffectsSpec, the move on
            // defaultSpatialSpec (Apache-2.0, The Android Open Source Project). A card's key is its number with its
            // presentation, the same across two reads of the log; a second card of the same key (two hidden numbers)
            // takes its rank after it. A row of cards is keyed by every card it holds.
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/lazy/LazyItemScope.kt#animateItem
            // not ported: animateItem (platform: Compose's own modifier, called with the scheme's specs)
            val motionScheme = MaterialTheme.motionScheme
            val shownKeys = remember(shown) {
                val seen = HashMap<String, Int>()
                shown.map { details ->
                    val key = "stat/${details.numberPresentation}/${details.number.orEmpty()}"
                    val rank = (seen[key] ?: 0) + 1
                    seen[key] = rank
                    details to if (rank == 1) key else "$key/$rank"
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = PageGutter, end = PageGutter,
                    top = padding.calculateTopPadding() + gap,
                    bottom = padding.calculateBottomPadding() + bottom + 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(gap),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item(key = "header") {
                    Column(
                        Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // updateHeader: the total of the type shown, hidden while the list is empty. A missed or blocked
                        // call has no duration (getRequestedDuration counts them), so its total is the count alone.
                        if (hasReadCallLogPermission && mDataLoaded && !isListEmpty()) {
                            val callCount = getCallCountString(res, mAdapter.mTotalItem.getRequestedCount(callTypeFilter).toLong())
                            val countOnly = callTypeFilter == Calls.MISSED_TYPE || callTypeFilter == Calls.BLOCKED_TYPE
                            Text(
                                if (countOnly) stringResource(R.string.call_stats_header_total_callsonly, callCount)
                                else stringResource(
                                    R.string.call_stats_header_total, callCount,
                                    getDurationString(res, mAdapter.mTotalItem.getRequestedDuration(callTypeFilter), false)
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                        if (hasReadCallLogPermission) Filters(
                            callTypeFilter, accountFilter, accounts, period, sortByDuration,
                            onFilterChanged, onDateSet, onSortChanged, initialMenu
                        )
                    }
                }
                when {
                    // updateEmptyVisibilityAndMessage: without the permission, its ask.
                    !hasReadCallLogPermission -> item(key = "empty") {
                        EmptyZone(
                            title = "Call history not allowed",
                            message = "",
                            icon = AppIcons.Recents,
                            actionLabel = "Allow",
                            onAction = onAllow,
                            modifier = Modifier.fillParentMaxHeight(0.7f)
                        )
                    }
                    !mDataLoaded -> item(key = "loading") {
                        Box(Modifier.fillParentMaxHeight(0.7f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            LoadingMark(size = 72.dp)
                        }
                    }
                    isListEmpty() -> item(key = "empty") {
                        EmptyZone(
                            title = stringResource(
                                if (filterFrom > 0 || filterTo > 0) R.string.call_stats_empty_in_range else R.string.call_stats_empty
                            ),
                            message = "",
                            icon = AppIcons.Recents,
                            modifier = Modifier.fillParentMaxHeight(0.7f)
                        )
                    }
                    columns == 1 -> items(shownKeys, key = { (_, key) -> key }) { (details, _) ->
                        CallStatsListItem(
                            details, shown.first(), mAdapter.mTotalItem, callTypeFilter, sortByDuration, index,
                            Modifier.animateItem(
                                fadeInSpec = motionScheme.defaultEffectsSpec(),
                                placementSpec = motionScheme.defaultSpatialSpec(),
                                fadeOutSpec = motionScheme.defaultEffectsSpec()
                            ).widthIn(max = 640.dp).fillMaxWidth()
                        ) { mDialog = it }
                    }
                    else -> items(shownKeys.chunked(columns), key = { row -> row.joinToString("+") { it.second } }) { row ->
                        CardRow(row, cell, gap, id = { it.second }, modifier = Modifier.animateItem(
                            fadeInSpec = motionScheme.defaultEffectsSpec(),
                            placementSpec = motionScheme.defaultSpatialSpec(),
                            fadeOutSpec = motionScheme.defaultEffectsSpec()
                        )) { (details, _), m ->
                            CallStatsListItem(details, shown.first(), mAdapter.mTotalItem, callTypeFilter, sortByDuration, index, m) { mDialog = it }
                        }
                    }
                }
            }
        }
    }
    mDialog?.let { details ->
        CallStatsDetail(details, mAdapter.mTotalItem, index, initiateCall) { mDialog = null }
    }
}

/**
 * The three pills of the head, as Recents' filters: the type (with the SIM when there are several, FilterSpinnerHelper's
 * two spinners in one menu), the sort (the options menu's sort_by_duration and sort_by_count) and the period
 * (DoubleDatePickerDialog's quick selection, with All time for reset_date_filter). Each pill names its choice and is in
 * the accent while it is not the default. The pill lifted to the middle over the blurred page, the choices as rows with
 * the chosen one checked, a row acting in its tap (PillMenu closes itself before the action).
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#Filters
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Filters(
    callTypeFilter: Int,
    accountFilter: PhoneAccountHandle?,
    accounts: List<Pair<PhoneAccountHandle, String>>,
    period: Int,
    sortByDuration: Boolean,
    onFilterChanged: (PhoneAccountHandle?, Int) -> Unit,
    onDateSet: (Int) -> Unit,
    onSortChanged: (Boolean) -> Unit,
    initialMenu: Int?
) {
    var typeExpanded by rememberSaveable { mutableStateOf(false) }
    var sortExpanded by rememberSaveable { mutableStateOf(false) }
    var periodExpanded by rememberSaveable { mutableStateOf(false) }
    // A menu asked open from the start (a picture of it) opens once.
    LaunchedEffect(initialMenu) {
        when (initialMenu) {
            0 -> typeExpanded = true
            1 -> sortExpanded = true
            2 -> periodExpanded = true
        }
    }
    val types = listOf(
        CALL_TYPE_ALL to stringResource(R.string.call_stats_all),
        Calls.INCOMING_TYPE to stringResource(R.string.call_stats_incoming),
        Calls.OUTGOING_TYPE to stringResource(R.string.call_stats_outgoing),
        Calls.MISSED_TYPE to stringResource(R.string.call_stats_missed),
        Calls.BLOCKED_TYPE to stringResource(R.string.call_stats_blocked)
    )
    val sorts = listOf(true to stringResource(R.string.call_stats_sort_by_duration), false to stringResource(R.string.call_stats_sort_by_count))
    val periods = listOf(ALL_TIME to stringResource(R.string.call_stats_all_time)) +
        DoubleDatePickerDialog.QUICKSELECTION_ENTRIES.mapIndexed { i, id -> i to stringResource(id) }
    val shownAccounts = if (accounts.size > 1) accounts else emptyList()
    val accountLabel = shownAccounts.firstOrNull { it.first == accountFilter }?.second

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    ) {
        // Each pill opens the kit's GlassMenu under it, the pill never moving (points 124, 168); the rows are the
        // fragment's filter, sort and date choices.
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/GlassMenu.kt#GlassMenu
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsFragment.java#onFilterChanged
        // not ported: GlassMenu (the kit's copy in ui/component, called as it is)
        // not ported: onFilterChanged (in app/src/main/java/com/yaz/dialer/feature/callstats/CallStatsScreen.kt#CallStatsScreen)
        Box {
            MenuPill(
                icon = kindOf(callTypeFilter)?.let(::kindIcon) ?: AppIcons.Call,
                label = if (callTypeFilter == CALL_TYPE_ALL && accountLabel != null) accountLabel
                else types.first { it.first == callTypeFilter }.second,
                expanded = typeExpanded,
                onClick = { typeExpanded = true },
                accent = callTypeFilter != CALL_TYPE_ALL || accountFilter != null,
                trailingIcon = AppIcons.ExpandMore
            )
            // The types one group, the SIMs a second when there are several.
            GlassMenu(expanded = typeExpanded, onDismissRequest = { typeExpanded = false }) {
                val count = if (shownAccounts.isEmpty()) 1 else 2
                DropdownMenuGroup(index = 0, count = count) {
                    types.forEach { (type, label) ->
                        SelectableDropdownMenuItem(
                            selected = callTypeFilter == type,
                            onClick = {
                                typeExpanded = false
                                onFilterChanged(if (type == CALL_TYPE_ALL) null else accountFilter, type)
                            },
                            text = label
                        )
                    }
                }
                if (shownAccounts.isNotEmpty()) {
                    DropdownMenuGroup(index = 1, count = count) {
                        shownAccounts.forEach { (account, label) ->
                            SelectableDropdownMenuItem(
                                selected = accountFilter == account,
                                onClick = {
                                    typeExpanded = false
                                    onFilterChanged(if (accountFilter == account) null else account, callTypeFilter)
                                },
                                text = label
                            )
                        }
                    }
                }
            }
        }
        Box {
            MenuPill(
                icon = Sort,
                label = sorts.first { it.first == sortByDuration }.second,
                expanded = sortExpanded,
                onClick = { sortExpanded = true },
                trailingIcon = AppIcons.ExpandMore
            )
            GlassMenu(expanded = sortExpanded, onDismissRequest = { sortExpanded = false }) {
                DropdownMenuGroup(index = 0, count = 1) {
                    sorts.forEach { (byDuration, label) ->
                        SelectableDropdownMenuItem(
                            selected = sortByDuration == byDuration,
                            onClick = {
                                sortExpanded = false
                                onSortChanged(byDuration)
                            },
                            text = label
                        )
                    }
                }
            }
        }
        Box {
            MenuPill(
                icon = CalendarMonth,
                label = periods.first { it.first == period }.second,
                expanded = periodExpanded,
                onClick = { periodExpanded = true },
                accent = period != ALL_TIME,
                trailingIcon = AppIcons.ExpandMore
            )
            // All time one group, the quick selections a second.
            GlassMenu(expanded = periodExpanded, onDismissRequest = { periodExpanded = false }) {
                DropdownMenuGroup(index = 0, count = 2) {
                    SelectableDropdownMenuItem(
                        selected = period == periods.first().first,
                        onClick = {
                            periodExpanded = false
                            onDateSet(periods.first().first)
                        },
                        text = periods.first().second
                    )
                }
                DropdownMenuGroup(index = 1, count = 2) {
                    periods.drop(1).forEach { (pos, label) ->
                        SelectableDropdownMenuItem(
                            selected = period == pos,
                            onClick = {
                                periodExpanded = false
                                onDateSet(pos)
                            },
                            text = label
                        )
                    }
                }
            }
        }
    }
}

/** The call log's type as the app's kind, for its glyph and colour; null for every type. */
private fun kindOf(type: Int): CallKind? = when (type) {
    Calls.INCOMING_TYPE -> CallKind.INCOMING
    Calls.OUTGOING_TYPE -> CallKind.OUTGOING
    Calls.MISSED_TYPE -> CallKind.MISSED
    Calls.BLOCKED_TYPE -> CallKind.BLOCKED
    else -> null
}

/** How the screen names a number: the app's contact first (PhoneIndex, as Recents), then the log's cached name. */
private class Shown(val name: String?, val displayNumber: String, val photo: String?, val look: ContactLook.Look?)

@Composable
private fun rememberShown(details: CallStatsDetails, index: PhoneIndex): Shown {
    val context = LocalContext.current
    return remember(details, index) {
        val number = details.number.orEmpty()
        val hidden = details.numberPresentation != Calls.PRESENTATION_ALLOWED || number.isEmpty()
        val contact = if (hidden) null else index.find(T9.clean(number))
        val name = (contact?.name ?: details.name)?.takeIf { it.isNotBlank() }
        // AOSP's primary text for a number without a name, as Recents' CallLine: "Private number", the formatted
        // number, else "Unknown".
        val displayNumber = if (hidden) "Private number" else Numbers.format(context, number).ifBlank { "Unknown" }
        Shown(name, displayNumber, contact?.photo, contact?.look)
    }
}

/**
 * CallStatsListItemViewHolder's setDetails drawn as Recents' person card: the face, the name (or the number), its share
 * at the end ("12.3 %", or the count for missed or blocked calls sorted by duration), under the name the bar scaled to
 * the first item and split by type, then the number's label and number (or the place told from it). A tap: the details.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsListItemViewHolder.java#setDetails
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#CallLine
 * not ported: create (the card is a composable)
 * not ported: onClick (the card's clickable)
 * not ported: loadDialerThumbnailOrPhoto (ContactAvatar, as Recents)
 * not ported: LetterTileDrawable's types (no voicemail or business tile)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CallStatsListItem(
    details: CallStatsDetails,
    first: CallStatsDetails,
    total: CallStatsDetails,
    type: Int,
    byDuration: Boolean,
    index: PhoneIndex,
    modifier: Modifier,
    onClick: (CallStatsDetails) -> Unit
) {
    val res = LocalContext.current.resources
    val haptics = rememberHaptics()
    val shape = MaterialTheme.shapes.extraLarge
    val shown = rememberShown(details, index)
    val locale = LocalConfiguration.current.locales[0]

    // Only show a label if the number is shown and it is not a SIP address, and only for a number the log knew a
    // contact of (an unnamed row caches no type: its 0 would read "Custom").
    val numberFormattedLabel = if (!details.number.isNullOrEmpty() && !details.number.contains("@") &&
        !details.name.isNullOrEmpty() && (details.numberType != 0 || !details.numberLabel.isNullOrEmpty())
    ) Phone.getTypeLabel(res, details.numberType, details.numberLabel)?.toString() else null

    val nameText: String
    val numberText: String?
    val labelText: String?
    if (shown.name.isNullOrEmpty()) {
        nameText = shown.displayNumber
        numberText = details.geocode?.takeIf { it.isNotEmpty() }
        labelText = null
    } else {
        nameText = shown.name
        numberText = shown.displayNumber
        labelText = numberFormattedLabel
    }

    var `in` = 0f
    var out = 0f
    var missed = 0f
    var blocked = 0f
    val ratio = getDetailValue(details, type, byDuration) / getDetailValue(first, type, byDuration)

    when (type) {
        Calls.INCOMING_TYPE -> `in` = ratio
        Calls.OUTGOING_TYPE -> out = ratio
        Calls.MISSED_TYPE -> missed = ratio
        Calls.BLOCKED_TYPE -> blocked = ratio
        else -> {
            val full = getDetailValue(details, type, byDuration)
            `in` = getDetailValue(details, Calls.INCOMING_TYPE, byDuration) * ratio / full
            out = getDetailValue(details, Calls.OUTGOING_TYPE, byDuration) * ratio / full
            if (!byDuration) {
                missed = getDetailValue(details, Calls.MISSED_TYPE, byDuration) * ratio / full
                blocked = getDetailValue(details, Calls.BLOCKED_TYPE, byDuration) * ratio / full
            }
        }
    }

    val percentText = if (byDuration && type == Calls.MISSED_TYPE) {
        getCallCountString(res, details.missedCount.toLong())
    } else if (byDuration && type == Calls.BLOCKED_TYPE) {
        getCallCountString(res, details.blockedCount.toLong())
    } else {
        val percent = getDetailValue(details, type, byDuration) * 100f / getDetailValue(total, type, byDuration)
        NumberFormat.getPercentInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }.format(percent / 100.0)
    }

    ZoneSurface(
        shape = shape,
        modifier = modifier.clip(shape).clickable(onClickLabel = "Details") {
            haptics.tick()
            onClick(details)
        }
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 12.dp, end = 20.dp, top = 12.dp, bottom = 12.dp)
            ) {
                ContactAvatar(shown.name, shown.photo, ItemLeadingAvatarSize, look = shown.look)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    // The name whole on the card's width, on the lines it needs.
                    WholeText(
                        nameText,
                        style = MaterialTheme.typography.titleMedium.copy(
                            textDirection = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextDirection.Rtl else TextDirection.Ltr
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    // The bar (CallStatsBarStyle: 4 dp high, 6 dp above and below) and the share at the card's end, on the
                    // bar's line so the name keeps the whole width (a long number is one word); never cut.
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        LinearColorBar(`in`, out, missed, blocked, Modifier.weight(1f).padding(vertical = 6.dp).height(4.dp))
                        Text(
                            percentText,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.End,
                            // A least width holding "100.0 %", so every card's bar is as long and the bars compare.
                            modifier = Modifier.padding(start = 8.dp).widthIn(min = 56.dp).width(IntrinsicSize.Max)
                        )
                    }
                    // The model's label and number views side by side, wrapping as two pieces: a number is never split
                    // over two lines (its spaces made non-breaking).
                    if (labelText != null || numberText != null) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOfNotNull(labelText, numberText?.replace(' ', ' ')).forEach {
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsListItemViewHolder.java#getDetailValue */
private fun getDetailValue(details: CallStatsDetails, type: Int, byDuration: Boolean): Float {
    return if (byDuration) {
        details.getRequestedDuration(type).toFloat()
    } else {
        details.getRequestedCount(type).toFloat()
    }
}

/** https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsListItemViewHolder.java#getCallCountString */
internal fun getCallCountString(res: Resources, count: Long): String {
    return res.getQuantityString(R.plurals.call_stats_call, count.toInt(), count.toInt())
}

/**
 * A duration in hours, minutes and seconds, each part shown only when it counts; without seconds rounded to the
 * minute. The model's rounding carries 60 minutes into an hour without taking them from the minutes ("1 hr 60 mins"):
 * here they are taken.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsListItemViewHolder.java#getDurationString
 */
internal fun getDurationString(res: Resources, duration: Long, includeSeconds: Boolean): String {
    var rest = duration
    var hours = (rest / 3600).toInt()
    rest -= hours.toLong() * 3600
    var minutes = (rest / 60).toInt()
    rest -= minutes.toLong() * 60
    val seconds = rest.toInt()

    if (!includeSeconds) {
        if (seconds >= 30) {
            minutes++
        }
        if (minutes >= 60) {
            hours++
            minutes -= 60
        }
    }

    val dispHours = hours > 0
    val dispMinutes = minutes > 0 || (!includeSeconds && hours == 0)
    val dispSeconds = includeSeconds && (seconds > 0 || (hours == 0 && minutes == 0))

    val hourString = if (dispHours) res.getQuantityString(R.plurals.call_stats_hour, hours, hours) else null
    val minuteString = if (dispMinutes) res.getQuantityString(R.plurals.call_stats_minute, minutes, minutes) else null
    val secondString = if (dispSeconds) res.getQuantityString(R.plurals.call_stats_second, seconds, seconds) else null

    val index = ((if (dispHours) 4 else 0) or (if (dispMinutes) 2 else 0) or (if (dispSeconds) 1 else 0)) - 1
    val formats = res.getStringArray(R.array.call_stats_duration)
    return String.format(formats[index], hourString, minuteString, secondString)
}

/**
 * LinearColorBar's onDraw on a Canvas: the incoming, outgoing, missed and blocked parts from the start, each as wide as
 * its ratio of the width, the rest in the background colour, all inside a pill (the clip path of onSizeChanged). The
 * colours are the ones Recents gives each kind (kindTint); the background Material's outlineVariant. Drawn from the end
 * in a right-to-left layout.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/widget/LinearColorBar.java#onDraw
 * not ported: LinearColorBar's constructor (its styled attributes are the theme's colours)
 * not ported: setRatios (the parameters)
 * not ported: onSizeChanged (its clip path is made here from the size)
 */
@Composable
private fun LinearColorBar(mFirstRatio: Float, mSecondRatio: Float, mThirdRatio: Float, mFourthRatio: Float, modifier: Modifier) {
    val mBlueColor = kindTint(CallKind.INCOMING)
    val mGreenColor = kindTint(CallKind.OUTGOING)
    val mRedColor = kindTint(CallKind.MISSED)
    val mOrangeColor = kindTint(CallKind.BLOCKED)
    val mBackgroundColor = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        val rtl = layoutDirection == LayoutDirection.Rtl
        scale(if (rtl) -1f else 1f, 1f) {
            var width = size.width.toInt()
            val h = size.height

            var left = 0

            var right = left + (width * mFirstRatio).toInt()
            val right2 = right + (width * mSecondRatio).toInt()
            val right3 = right2 + (width * mThirdRatio).toInt()
            val right4 = right3 + (width * mFourthRatio).toInt()

            val mClipPath = Path().apply {
                addRoundRect(RoundRect(0f, 0f, size.width, h, CornerRadius(h / 2, h / 2)))
            }
            clipPath(mClipPath) {
                fun drawPart(from: Int, to: Int, color: Color) =
                    drawRect(color, topLeft = Offset(from.toFloat(), 0f), size = Size((to - from).toFloat(), h))

                if (left < right) {
                    drawPart(left, right, mBlueColor)
                    width -= (right - left)
                    left = right
                }

                right = right2

                if (left < right) {
                    drawPart(left, right, mGreenColor)
                    width -= (right - left)
                    left = right
                }

                right = right3

                if (left < right) {
                    drawPart(left, right, mRedColor)
                    width -= (right - left)
                    left = right
                }

                right = right4

                if (left < right) {
                    drawPart(left, right, mOrangeColor)
                    width -= (right - left)
                    left = right
                }

                right = left + width
                if (left < right) {
                    drawPart(left, right, mBackgroundColor)
                }
            }
        }
    }
}

/**
 * CallStatsDetailActivity's page as a dialog (ZoneAlertDialog, as Helplines' details): the person, then the model's
 * call_stats_detail_info, each line a small label above its value: the durations (this number and of total, each with
 * its bar, then incoming and outgoing with their share), the average call duration (incoming, outgoing), the counts
 * (this number and of total, then incoming, outgoing, missed, blocked); a section without a value hidden. Call places
 * the call (onClick's call_back_button), OK closes.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsDetailActivity.java#CallStatsDetailActivity
 * not ported: onCreate (the dialog's slots)
 * not ported: onResume (the name is PhoneIndex's, already current)
 * not ported: UpdateContactTask (the same)
 * not ported: execute (the same)
 * not ported: onLongClick (Call via: the number page's)
 * not ported: onHomeSelected (no toolbar)
 * not ported: onClick's copy and edit before call (the number page has both)
 */
@Composable
private fun CallStatsDetail(
    mData: CallStatsDetails,
    mTotalData: CallStatsDetails,
    index: PhoneIndex,
    initiateCall: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val res = LocalContext.current.resources
    val locale = LocalConfiguration.current.locales[0]
    val shown = rememberShown(mData, index)
    val mNumber = mData.number.orEmpty()
    // PhoneNumberHelper.canPlaceCallsTo: allowed, not empty, not a legacy unknown number.
    val canPlaceCallsTo = mData.numberPresentation == Calls.PRESENTATION_ALLOWED && mNumber.isNotEmpty() &&
        mNumber !in setOf("-1", "-2", "-3")
    val callLocationOrType = if (!shown.name.isNullOrEmpty()) {
        if (!mData.name.isNullOrEmpty() && (mData.numberType != 0 || !mData.numberLabel.isNullOrEmpty()))
            Phone.getTypeLabel(res, mData.numberType, mData.numberLabel)?.toString() else null
    } else mData.geocode?.takeIf { it.isNotEmpty() }
    val percentFormat = remember(locale) { NumberFormat.getPercentInstance(locale) }

    // DetailLine's updatePercent: the share, rounded to a whole percent.
    fun updatePercent(value: Long, total: Long): String = percentFormat.format(Math.round(100f * value / total) / 100.0)

    ZoneAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(shown.name ?: shown.displayNumber) },
        text = {
            // A dialog's scrolling body fades at its cut edges (point 170), as PrefixDialog's does.
            FadedEdgeBox(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // mCallerNumber: the type and the number under a name, else the place told from the number.
                val callerNumber = if (!shown.name.isNullOrEmpty()) listOfNotNull(callLocationOrType, shown.displayNumber.replace(' ', ' '))
                else listOfNotNull(callLocationOrType)
                if (callerNumber.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                        callerNumber.forEach {
                            Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        }
                    }
                }

                // updateData's durations: the section shown only with a duration.
                val totalDuration = mData.getFullDuration()
                if (totalDuration != 0L) DetailSection(stringResource(R.string.call_stats_title_durations)) {
                    DetailLine(
                        stringResource(R.string.call_stats_title_for_number), getDurationString(res, totalDuration, true),
                        bar = updateBar(mData.inDuration, mData.outDuration, 0, 0, totalDuration)
                    )
                    DetailLine(
                        stringResource(R.string.call_stats_title_of_total),
                        getDurationString(res, mTotalData.getFullDuration(), true),
                        updatePercent(totalDuration, mTotalData.getFullDuration()),
                        updateBar(mData.inDuration, mData.outDuration, 0, 0, mTotalData.getFullDuration())
                    )
                    updateFromDurations(stringResource(R.string.call_stats_incoming), mData.inDuration, totalDuration, res, ::updatePercent)
                    updateFromDurations(stringResource(R.string.call_stats_outgoing), mData.outDuration, totalDuration, res, ::updatePercent)
                }

                if (mData.incomingCount > 0 || mData.outgoingCount > 0) DetailSection(stringResource(R.string.call_stats_title_average_duration)) {
                    updateAsAverage(stringResource(R.string.call_stats_incoming), mData.inDuration, mData.incomingCount, res)
                    updateAsAverage(stringResource(R.string.call_stats_outgoing), mData.outDuration, mData.outgoingCount, res)
                }

                val totalCount = mData.getTotalCount()
                DetailSection(stringResource(R.string.call_stats_title_count)) {
                    DetailLine(
                        stringResource(R.string.call_stats_title_for_number), getCallCountString(res, totalCount.toLong()),
                        bar = updateBar(
                            mData.incomingCount.toLong(), mData.outgoingCount.toLong(), mData.missedCount.toLong(),
                            mData.blockedCount.toLong(), totalCount.toLong()
                        )
                    )
                    DetailLine(
                        stringResource(R.string.call_stats_title_of_total),
                        getCallCountString(res, mTotalData.getTotalCount().toLong()),
                        updatePercent(totalCount.toLong(), mTotalData.getTotalCount().toLong()),
                        updateBar(
                            mData.incomingCount.toLong(), mData.outgoingCount.toLong(), mData.missedCount.toLong(),
                            mData.blockedCount.toLong(), mTotalData.getTotalCount().toLong()
                        )
                    )
                    updateFromCounts(stringResource(R.string.call_stats_incoming), mData.incomingCount, totalCount, res, ::updatePercent)
                    updateFromCounts(stringResource(R.string.call_stats_outgoing), mData.outgoingCount, totalCount, res, ::updatePercent)
                    updateFromCounts(stringResource(R.string.call_stats_missed), mData.missedCount, totalCount, res, ::updatePercent)
                    updateFromCounts(stringResource(R.string.call_stats_blocked), mData.blockedCount, totalCount, res, ::updatePercent)
                }
            }
        },
        dismissButton = if (canPlaceCallsTo) {
            { QuietButton(onClick = { initiateCall(mNumber) }) { Text("Call") } }
        } else null,
        confirmButton = { QuietButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } }
    )
}

/** A section of the details: its title above its lines. */
@Composable
private fun DetailSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
        content()
    }
}

/** One DetailLine: its label above its value and share, and its bar when it has one (CallStatsDetailBarStyle: 6 dp). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailLine(label: String, value: String, percent: String? = null, bar: FloatArray? = null) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
            if (percent != null) Text(percent, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (bar != null) {
            LinearColorBar(bar[0], bar[1], bar[2], bar[3], Modifier.fillMaxWidth().padding(vertical = 8.dp).height(6.dp))
        }
    }
}

/** https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsDetailActivity.java#updateBar */
private fun updateBar(value1: Long, value2: Long, value3: Long, value4: Long, total: Long): FloatArray =
    floatArrayOf(value1.toFloat() / total, value2.toFloat() / total, value3.toFloat() / total, value4.toFloat() / total)

/** DetailLine's updateFromCounts: hidden for no call of its type while there are calls. */
@Composable
private fun updateFromCounts(label: String, count: Int, totalCount: Int, res: Resources, updatePercent: (Long, Long) -> String) {
    if (count == 0 && totalCount > 0) {
        return
    }
    DetailLine(label, getCallCountString(res, count.toLong()), if (totalCount > 0) updatePercent(count.toLong(), totalCount.toLong()) else null)
}

/** DetailLine's updateFromDurations: hidden without a duration of its type. */
@Composable
private fun updateFromDurations(label: String, duration: Long, totalDuration: Long, res: Resources, updatePercent: (Long, Long) -> String) {
    if (duration == 0L && totalDuration >= 0) {
        return
    }
    DetailLine(label, getDurationString(res, duration, true), updatePercent(duration, totalDuration))
}

/** DetailLine's updateAsAverage: the duration over the count, no share; hidden without a call of its type. */
@Composable
private fun updateAsAverage(label: String, duration: Long, count: Int, res: Resources) {
    if (count == 0) {
        return
    }
    val averageDuration = Math.round(duration.toFloat() / count.toFloat()).toLong()
    DetailLine(label, getDurationString(res, averageDuration, true))
}

/**
 * Material Symbols' sort (outlined, 960 grid, mirrored in right to left), for the sort pill, drawn as the app's icons.
 * https://raw.githubusercontent.com/google/material-design-icons/master/symbols/android/sort/materialsymbolsoutlined/sort_24px.xml
 */
private val Sort: ImageVector by lazy {
    ImageVector.Builder(
        name = "Sort", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 960f, viewportHeight = 960f, autoMirror = true
    ).apply {
        addPath(
            pathData = PathParser().parsePathString(
                "M120,720L120,640L360,640L360,720L120,720ZM120,520L120,440L600,440L600,520L120,520ZM120,320L120,240L840,240L840,320L120,320Z"
            ).toNodes(),
            fill = SolidColor(Color.Black)
        )
    }.build()
}

/**
 * Material Symbols' calendar_month (outlined, 960 grid), for the period pill.
 * https://raw.githubusercontent.com/google/material-design-icons/master/symbols/android/calendar_month/materialsymbolsoutlined/calendar_month_24px.xml
 */
private val CalendarMonth: ImageVector by lazy {
    ImageVector.Builder(
        name = "CalendarMonth", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 960f, viewportHeight = 960f
    ).apply {
        addPath(
            pathData = PathParser().parsePathString(
                "M200,880Q167,880 143.5,856.5Q120,833 120,800L120,240Q120,207 143.5,183.5Q167,160 200,160L240,160L240,80L320,80L320,160L640,160L640,80L720,80L720,160L760,160Q793,160 816.5,183.5Q840,207 840,240L840,800Q840,833 816.5,856.5Q793,880 760,880L200,880ZM200,800L760,800Q760,800 760,800Q760,800 760,800L760,400L200,400L200,800Q200,800 200,800Q200,800 200,800ZM200,320L760,320L760,240Q760,240 760,240Q760,240 760,240L200,240Q200,240 200,240Q200,240 200,240L200,320ZM200,320L200,240Q200,240 200,240Q200,240 200,240L200,240Q200,240 200,240Q200,240 200,240L200,320L200,320ZM480,560Q463,560 451.5,548.5Q440,537 440,520Q440,503 451.5,491.5Q463,480 480,480Q497,480 508.5,491.5Q520,503 520,520Q520,537 508.5,548.5Q497,560 480,560ZM320,560Q303,560 291.5,548.5Q280,537 280,520Q280,503 291.5,491.5Q303,480 320,480Q337,480 348.5,491.5Q360,503 360,520Q360,537 348.5,548.5Q337,560 320,560ZM640,560Q623,560 611.5,548.5Q600,537 600,520Q600,503 611.5,491.5Q623,480 640,480Q657,480 668.5,491.5Q680,503 680,520Q680,537 668.5,548.5Q657,560 640,560ZM480,720Q463,720 451.5,708.5Q440,697 440,680Q440,663 451.5,651.5Q463,640 480,640Q497,640 508.5,651.5Q520,663 520,680Q520,697 508.5,708.5Q497,720 480,720ZM320,720Q303,720 291.5,708.5Q280,697 280,680Q280,663 291.5,651.5Q303,640 320,640Q337,640 348.5,651.5Q360,663 360,680Q360,697 348.5,708.5Q337,720 320,720ZM640,720Q623,720 611.5,708.5Q600,697 600,680Q600,663 611.5,651.5Q623,640 640,640Q657,640 668.5,651.5Q680,663 680,680Q680,697 668.5,708.5Q657,720 640,720Z"
            ).toNodes(),
            fill = SolidColor(Color.Black)
        )
    }.build()
}
