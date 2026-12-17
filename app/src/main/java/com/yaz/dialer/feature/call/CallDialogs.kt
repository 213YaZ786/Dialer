package com.yaz.dialer.feature.call

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.yaz.dialer.R
import com.yaz.dialer.core.call.CallDialog
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.Dialing
import com.yaz.dialer.core.call.DisconnectDialogContent
import com.yaz.dialer.core.call.EnableWifiCallingPrompt
import com.yaz.dialer.core.call.InternationalCallOnWifi
import com.yaz.dialer.data.settings.SettingsStore
import com.yaz.dialer.ui.component.BoldButton
import com.yaz.dialer.ui.component.GlassCheck
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.ZoneAlertDialog
import org.koin.compose.koinInject

/**
 * The dialog CallStore holds open over the call screen, drawn by its kind. Each is the suite's ZoneAlertDialog,
 * Material 3's AlertDialog in glass, its slots (onDismissRequest, title, text, confirmButton, dismissButton, properties)
 * the model's AlertDialog.Builder calls: setTitle, setMessage, setPositiveButton, setNegativeButton, setView (the
 * checkbox row). Closing it tells the store (InCallActivity's onDialogDismissed), which lets the ended call go.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#showDialogOrToastForDisconnectedCall
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#showDialogForInternationalCallOnWifi
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AlertDialog.kt#AlertDialog
 * not ported: showDialogOrToastForDisconnectedCall's choice of dialog or toast (CallStore's, where the call ends), its
 * LogUtil line, InCallUiLock and FLAG_DIM_BEHIND (ZoneAlertDialog blurs the screen behind it)
 * not ported: showDialogForInternationalCallOnWifi's FragmentManager show (Compose draws onCreateDialog while the store
 * holds it)
 * not ported: AlertDialog (Material's own, drawn in glass by ZoneAlertDialog)
 */
@Composable
fun CallDialogs(dialog: CallDialog, actions: CallStore) {
    when (dialog) {
        is CallDialog.Disconnect -> DisconnectDialog(dialog.content, onDismissRequest = { actions.onDialogDismissed() })
        is CallDialog.HandoverToWifiFailed -> HandoverToWifiFailedDialog(dialog.callId, actions)
        is CallDialog.InternationalCallOnWifi -> InternationalCallOnWifiDialog(dialog.callId, actions)
    }
}

/**
 * The three disconnect dialogs of DisconnectMessage, as their createDialog builds them: a title only for the video
 * prompt, the message, the positive button and its listener (Enable opens Android's Wi-Fi calling settings, Voice call
 * calls the number again as a voice call, the default error's only closes), Cancel when there is one.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/disconnectdialog/EnableWifiCallingPrompt.java#openWifiCallingSettings
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/disconnectdialog/VideoCallNotAvailablePrompt.java#makeVoiceCall
 * not ported: the LogUtil lines (the app logs nothing of a call)
 */
@Composable
private fun DisconnectDialog(dialog: DisconnectDialogContent, onDismissRequest: () -> Unit) {
    val context = LocalContext.current
    ZoneAlertDialog(
        onDismissRequest = onDismissRequest,
        title = dialog.title?.let { title -> { Text(title.toString()) } },
        text = dialog.message?.let { message -> { Text(message.toString()) } },
        confirmButton = {
            BoldButton(filled = true, onClick = {
                when (dialog.kind) {
                    DisconnectDialogContent.Kind.ENABLE_WIFI_CALLING -> openWifiCallingSettings(context)
                    DisconnectDialogContent.Kind.VIDEO_CALL_NOT_AVAILABLE -> makeVoiceCall(context, dialog.number, dialog.accountHandle)
                    DisconnectDialogContent.Kind.DEFAULT_ERROR -> {}
                }
                onDismissRequest()
            }) { Text(dialog.positiveButton.toString()) }
        },
        dismissButton = dialog.negativeButton?.let { negative -> { QuietButton(onClick = onDismissRequest) { Text(negative.toString()) } } }
    )
}

private fun openWifiCallingSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(EnableWifiCallingPrompt.ACTION_WIFI_CALLING_SETTINGS)
                .setPackage(EnableWifiCallingPrompt.ANDROID_SETTINGS_PACKAGE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

// PreCall.start with a CallIntentBuilder of the number and the account, as a voice call: Dialing places it through
// Telecom with the account and an audio only video state.
private fun makeVoiceCall(context: Context, number: String?, accountHandle: PhoneAccountHandle?) {
    if (number.isNullOrEmpty()) return
    val extras = Bundle().apply {
        if (accountHandle != null) putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, accountHandle)
        putInt(TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE, VideoProfile.STATE_AUDIO_ONLY)
    }
    Dialing.call(context, number, extras)
}

/**
 * A video call could not move to Wi-Fi: InCallActivity's showDialogOrToastForWifiHandoverFailure, its dialog part
 * (CallStore shows the toast instead when the user said "Do not show this again" for this call): the title, the
 * message, the checkbox unchecked, OK keeping the checkbox's choice on the call (setDoNotShowDialogForHandoffToWifiFailure)
 * then closing; Back or a tap outside cancels it (setOnCancelListener's onDialogDismissed).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#showDialogOrToastForWifiHandoverFailure
 * not ported: the toast branch and dismissPendingDialogs (CallStore's), the InCallUiLock (the dialog lives in the
 * store), View.inflate of the layout and its checkbox text size (Compose draws it in the theme's body type)
 */
@Composable
private fun HandoverToWifiFailedDialog(callId: Int, call: CallStore) {
    var wifiHandoverFailureCheckbox by remember(callId) { mutableStateOf(false) }
    ZoneAlertDialog(
        onDismissRequest = { call.onDialogDismissed() },
        title = { Text(stringResource(R.string.video_call_lte_to_wifi_failed_title)) },
        text = {
            Column {
                Text(stringResource(R.string.video_call_lte_to_wifi_failed_message))
                CheckRow(
                    block = wifiHandoverFailureCheckbox,
                    name = stringResource(R.string.video_call_lte_to_wifi_failed_do_not_show),
                    onConfirm = { wifiHandoverFailureCheckbox = it }
                )
            }
        },
        confirmButton = {
            BoldButton(filled = true, onClick = {
                call.setDoNotShowDialogForHandoffToWifiFailure(callId, wifiHandoverFailureCheckbox)
                call.onDialogDismissed()
            }) { Text(stringResource(android.R.string.ok)) }
        }
    )
}

/**
 * The warning before an international call over Wi-Fi calling: InternationalCallOnWifiDialogFragment's onCreateDialog,
 * the details and the "Show warning every time" checkbox (unchecked the first time), not cancelable (no Back, no tap
 * outside), OK and Cancel each keeping the checkbox's choice, OK letting the call go on and Cancel hanging it up.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/telecomeventui/InternationalCallOnWifiDialogFragment.java#onCreateDialog
 * not ported: super.onCreateDialog, LogUtil.enterBlock, the IllegalStateException when shouldShow is false (CallStore
 * opens it only after shouldShow), View.inflate (Compose draws the layout's text and checkbox)
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/telecomeventui/InternationalCallOnWifiDialogFragment.java#onCreateDialog
 */
@Composable
private fun InternationalCallOnWifiDialog(callId: Int, call: CallStore) {
    val preferences: SettingsStore = koinInject()
    var alwaysWarn by remember(callId) { mutableStateOf(InternationalCallOnWifi.alwaysWarn(preferences)) }
    ZoneAlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        text = {
            Column {
                Text(stringResource(R.string.details))
                CheckRow(block = alwaysWarn, name = stringResource(R.string.always_warn), onConfirm = { alwaysWarn = it })
            }
        },
        confirmButton = {
            BoldButton(filled = true, onClick = {
                InternationalCallOnWifi.onPositiveButtonClick(preferences, alwaysWarn, call, callId)
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = {
            QuietButton(onClick = {
                InternationalCallOnWifi.onNegativeButtonClick(preferences, alwaysWarn, call, callId)
            }) { Text(stringResource(android.R.string.cancel)) }
        }
    )
}

/**
 * The layouts' CheckBox with its text, as SMS's ReportSpamDialog draws its "Block this number" row: the kit's
 * GlassCheck and its label, the whole row one checkbox to tap, centred.
 * https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/main/java/com/yaz/sms/feature/conversations/ReportSpam.kt#ReportSpamDialog
 * not ported: ReportSpamDialog's dialog, title and buttons (each dialog here has its own; only its checkbox row)
 */
@Composable
private fun CheckRow(block: Boolean, name: String, onConfirm: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
            .toggleable(value = block, role = Role.Checkbox, onValueChange = onConfirm)
    ) {
        GlassCheck(checked = block, onCheckedChange = null)
        Text(name)
    }
}
