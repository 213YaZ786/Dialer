/*
 * Copyright (C) 2019-2023 The LineageOS Project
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
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/HelplineActivity.java#HelplineActivity
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/HelplineAdapter.java#onBindViewHolder
 * drawn with Dialer's own Recents page and card and Settings' frame and dialogs:
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#RecentsScreen
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#CallLine
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/settings/SettingsScreen.kt#SettingsScreen
 * not ported: RecentsScreen (its grid only), CallLine (its card only), SettingsScreen (its frame and dialogs only)
 * not ported: onBindViewHolder (bind below), initiateCall (HelplinesRoute's lambda of that name), Callback (below)
 * not ported: onLoadListProgress (no percentage), onLoadCompleted (the list is HelplinesScreen's parameter)
 * not ported: onPause (HelplinesRoute's LifecycleEventEffect on ON_PAUSE), showUi (HelplinesRoute's produceState)
 * not ported: getPrefs (no first launch dialog), prefs (the same), showHelp (the next point), showMoreInfo (the same)
 * not ported: onPageFinished, shouldOverrideUrlLoading (in app/src/main/java/com/yaz/dialer/feature/helplines/HelplineSite.kt#createWebViewClient)
 */
package com.yaz.dialer.feature.helplines

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import com.yaz.dialer.R
import com.yaz.dialer.core.call.Dialing
import com.yaz.dialer.core.helplines.HelplineItem
import com.yaz.dialer.feature.settings.FadedEdgeBox
import com.yaz.dialer.core.helplines.HelplineUtils
import com.yaz.dialer.core.helplines.LoadHelplinesTask
import com.yaz.dialer.feature.recents.CARD_MIN_WIDTH
import com.yaz.dialer.feature.recents.CardRow
import com.yaz.dialer.feature.recents.CallButton
import com.yaz.dialer.ui.component.EmptyZone
import com.yaz.dialer.ui.component.FloatingFrame
import com.yaz.dialer.ui.component.FloatingTop
import com.yaz.dialer.ui.component.LoadingMark
import com.yaz.dialer.ui.component.PageGutter
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.ZoneAlertDialog
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.component.rememberPermissionAsk
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.component.LocalLeftHanded

/**
 * The route of the helplines: HelplineActivity's showUi (the list loaded off the main thread, the LoadingMark until it
 * comes) and its listener's initiateCall (the call placed, then the screen left: "we don't want to leave traces of the
 * call"), and its onPause, which leaves the screen as soon as the activity pauses.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/HelplineActivity.java#HelplineActivity
 * not ported: onCreate (Compose's own views and insets), onCreateOptionsMenu (no top bar), onOptionsItemSelected (same)
 * not ported: showHelp, showMoreInfo, getPrefs (the first launch dialog "These are safe to call" and its More: the
 * promise is the system's on LineageOS, the next point).
 *
 * The empty view says its cause (requests.md point 137): the phone permission refused, the ask as Recents' refused call
 * history (rememberPermissionAsk, the list read again once allowed); no SIM, the model's line; a SIM whose country has
 * no entry, its own line. Android's permission dialog pauses the activity: while it is up, onPause does not leave.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#RecentsScreen
 * not ported: RecentsScreen, pickGroup (point 137: its ask and its refused empty view only)
 *
 * [onLeave] pops this screen; [onDial] gives a number to the dialpad when the call cannot be placed (no call permission),
 * as NumberScreen's Call does.
 */
@Composable
fun HelplinesRoute(onLeave: () -> Unit, onDial: (String) -> Unit) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    var allowed by remember { mutableStateOf(canReadPhoneState(context)) }
    var asking by remember { mutableStateOf(false) }
    // showUi: LoadHelplinesTask on the subscriptions, the list when it completes (null while it loads), again once allowed.
    val helplineList by produceState<List<HelplineItem>?>(null, allowed) {
        value = LoadHelplinesTask(context).execute()
    }
    // Null while it is read: the page keeps its loading mark until both are known.
    val hasSubscriptionInfos by produceState<Boolean?>(null, allowed) {
        value = LoadHelplinesTask(context).hasSubscriptionInfos()
    }
    val ask = rememberPermissionAsk(
        arrayOf(Manifest.permission.READ_PHONE_STATE),
        title = "Phone access is off",
        message = "Allow Phone for Dialer in Android's settings",
        onRefused = {
            asking = false
            haptics.reject()
        }
    ) {
        asking = false
        allowed = canReadPhoneState(context)
    }
    // onPause: finish(). The activity's own lifecycle, so a dialog of this screen (its own window) never closes it.
    val activity = LocalActivity.current as? LifecycleOwner
    if (activity != null) {
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE, lifecycleOwner = activity) { if (!asking) onLeave() }
    }
    HelplinesScreen(
        helplineList = if (hasSubscriptionInfos == null) null else helplineList,
        initiateCall = { number ->
            // Start the call and finish this screen - we don't want to leave traces of the call
            if (Dialing.call(context, number)) onLeave() else onDial(number)
        },
        allowed = allowed,
        hasSubscriptionInfos = hasSubscriptionInfos == true,
        onAllow = {
            asking = true
            ask()
        }
    )
}

private fun canReadPhoneState(context: Context): Boolean =
    context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

/**
 * The helplines as cards in as many columns as the width holds (Recents' grid), each card the model's item_helpline
 * bound by HelplineAdapter's bind; a tap shows the model's details dialog. [helplineList] null: loading (Recents'
 * LoadingMark); empty: the model's empty view on EmptyZone.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/HelplineAdapter.java#onBindViewHolder
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#RecentsScreen
 * not ported: update (Compose redraws the list it is given), onCreateViewHolder (the lazy list's), getItemCount (same)
 * From RecentsScreen: its filters, selection, day groups, undo bar, search and side dock are left out (none here).
 */
@Composable
fun HelplinesScreen(
    helplineList: List<HelplineItem>?,
    initiateCall: (String) -> Unit,
    initialDetails: HelplineItem? = null,
    // The empty view's cause: the phone permission ([allowed], [onAllow] asks it), then a SIM read or not.
    allowed: Boolean = true,
    hasSubscriptionInfos: Boolean = false,
    onAllow: () -> Unit = {}
) {
    var mDialog by remember { mutableStateOf(initialDetails) }
    val listState = rememberLazyListState()
    FloatingFrame(
        bottom = 0.dp,
        scroll = listState,
        // The title alone, centred, no back arrow: the system back leaves (Settings' frame).
        top = { FloatingTop(stringResource(R.string.helplines_name)) }
    ) { padding ->
        when {
            helplineList == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                LoadingMark(size = 72.dp)
            }
            // onLoadCompleted: an empty result shows the empty view, by its cause (Recents' refused view, then the model's).
            helplineList.isEmpty() && !allowed -> EmptyZone(
                title = stringResource(R.string.helplines_not_allowed),
                message = "",
                icon = AppIcons.Support,
                actionLabel = stringResource(R.string.helplines_allow),
                onAction = onAllow,
                modifier = Modifier.fillMaxSize().padding(padding)
            )
            helplineList.isEmpty() && hasSubscriptionInfos -> EmptyZone(
                title = stringResource(R.string.helplines_empty_country),
                message = "",
                icon = AppIcons.Support,
                modifier = Modifier.fillMaxSize().padding(padding)
            )
            helplineList.isEmpty() -> EmptyZone(
                title = stringResource(R.string.helplines_empty_title),
                message = stringResource(R.string.helplines_empty_message),
                icon = AppIcons.NoSim,
                modifier = Modifier.fillMaxSize().padding(padding)
            )
            else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                // Recents' grid: as many columns as fit, each card at least CARD_MIN_WIDTH, one column on a phone held
                // upright, no wider than Recents' line (its LINE_WIDTH, 640 dp).
                val gap = 8.dp
                val inner = maxWidth - PageGutter * 2
                val columns = ((inner + gap) / (CARD_MIN_WIDTH + gap)).toInt().coerceIn(1, 4)
                val cell = (inner - gap * (columns - 1)) / columns
                val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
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
                    if (columns == 1) {
                        items(helplineList) { item ->
                            bind(item, Modifier.widthIn(max = 640.dp).fillMaxWidth(), initiateCall) { mDialog = it }
                        }
                    } else {
                        items(helplineList.chunked(columns)) { row ->
                            CardRow(row, cell, gap, id = { System.identityHashCode(it) }) { item, m ->
                                bind(item, m, initiateCall) { mDialog = it }
                            }
                        }
                    }
                }
            }
        }
    }
    mDialog?.let { helplineItem -> onItemClicked(helplineItem) { mDialog = null } }
}

/**
 * HelplineAdapter's ViewHolder.bind: the name (or "Unknown organization"), the categories, the languages when there
 * are any, the call button only for a number; a tap on the card its details. Drawn as Recents' CallLine: ZoneSurface on
 * Material's extraLarge corner, the call button at the end, at the start for a left hand (Settings' Left-handed).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/HelplineAdapter.java#bind
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#CallLine
 * From CallLine: its face, time, kind badge, long press menu, selection and blocked reason are left out (a helpline has
 * none of them).
 */
@Composable
private fun bind(item: HelplineItem, modifier: Modifier, initiateCall: (String) -> Unit, onItemClicked: (HelplineItem) -> Unit) {
    val res = LocalContext.current.resources
    val haptics = rememberHaptics()
    val shape = MaterialTheme.shapes.extraLarge
    val name = item.name.ifEmpty { stringResource(R.string.unknown_helpline_name) }
    val categories = remember(item) { HelplineUtils.getCategories(res, item) }
    val languages = remember(item) { HelplineUtils.getLanguages(res, item) }
    val number = item.item.number
    val leftHanded = LocalLeftHanded.current
    ZoneSurface(
        shape = shape,
        modifier = modifier.clip(shape).clickable(onClickLabel = "Details") {
            haptics.tick()
            onItemClicked(item)
        }
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = if (leftHanded) 10.dp else 20.dp, end = if (leftHanded) 20.dp else 10.dp, top = 14.dp, bottom = 14.dp)
            ) {
                // Recents' call button, one look for every card that calls: its size, its round zone, the answer's green.
                // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#CallButton
                @Composable
                fun CallButton() {
                    if (number.isNotEmpty()) CallButton(selected = null, hidden = false, callBack = { initiateCall(number) })
                }
                if (leftHanded) {
                    CallButton()
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    if (categories.isNotEmpty()) Text(
                        categories,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (languages.isNotEmpty()) Text(
                        languages,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!leftHanded) {
                    Spacer(Modifier.width(12.dp))
                    CallButton()
                }
            }
        }
    }
}

/**
 * The listener's onItemClicked: dialog_helpline_details, each row a small label above its value, an empty one hidden
 * (fillOrHideDialogRow), one OK; drawn on ZoneAlertDialog with QuietButton as Settings' dialogs. An https website is
 * underlined and its tap shows it in the model's WebView dialog (HelplineSite.kt), this dialog dismissed as the model
 * dismisses mDialog; any other address stays text that can be selected.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/HelplineActivity.java#HelplineActivity
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/settings/SettingsScreen.kt#SettingsScreen
 */
@Composable
private fun onItemClicked(helplineItem: HelplineItem, onDismiss: () -> Unit) {
    val res = LocalContext.current.resources
    val item = helplineItem.item
    var website by remember { mutableStateOf<String?>(null) }
    website?.let { content ->
        HelplineSiteDialog(content, onDismiss = onDismiss)
        return
    }
    ZoneAlertDialog(
        onDismissRequest = onDismiss,
        text = {
            // Long details, or the 200 % font, scroll inside the dialog as Settings' long dialogs do, OK kept in reach.
            // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/ChoiceDialog.kt#ChoiceDialog
            // not ported: ChoiceDialog (in app/src/main/java/com/yaz/dialer/feature/settings/SettingsScreen.kt#FadedEdgeBox)
            FadedEdgeBox(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                fillOrHideDialogRow(helplineItem.name, stringResource(R.string.helpline_name))
                fillOrHideDialogRow(item.organization, stringResource(R.string.helpline_org))
                fillOrHideDialogRow(remember(helplineItem) { HelplineUtils.getCategories(res, helplineItem) }, stringResource(R.string.helpline_categories))
                fillOrHideDialogRow(item.number, stringResource(R.string.helpline_number))
                fillOrHideDialogRow(item.website, stringResource(R.string.helpline_website), isUrl = true) { website = it }
            }
        },
        confirmButton = { QuietButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } }
    )
}

/**
 * One row of the details: its header above its content, both hidden when the content is empty. A website the WebView may
 * show (isHttpsSite) is underlined (UNDERLINE_TEXT_FLAG) and its tap runs [onClick] with it, the model's
 * setOnClickListener.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/HelplineActivity.java#fillOrHideDialogRow
 * not ported: initiateCall, onCreate, onCreateOptionsMenu, onItemClicked, onLoadCompleted, onLoadListProgress, onOptionsItemSelected, onPause, prefs, getPrefs, showHelp, showMoreInfo, showUi, setupInsets (in app/src/main/java/com/yaz/dialer/feature/helplines/HelplinesScreen.kt#HelplinesRoute)
 * not ported: shouldOverrideUrlLoading, onPageFinished (in app/src/main/java/com/yaz/dialer/feature/helplines/HelplineSite.kt#createWebViewClient)
 */
@Composable
private fun fillOrHideDialogRow(content: String?, header: String, isUrl: Boolean = false, onClick: (String) -> Unit = {}) {
    if (content.isNullOrEmpty()) return
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(header, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
        if (isUrl && isHttpsSite(content)) {
            Text(
                content,
                style = MaterialTheme.typography.bodyLarge.copy(textDecoration = TextDecoration.Underline),
                textAlign = TextAlign.Center,
                modifier = Modifier.clickable(role = Role.Button) { onClick(content) }
            )
        } else if (isUrl) {
            SelectionContainer {
                Text(content, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
        } else {
            Text(content, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
    }
}
