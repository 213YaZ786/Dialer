package com.yaz.dialer.core.call

import android.content.Context
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.text.TextUtils
import com.yaz.dialer.R
import java.util.Locale

/**
 * What a disconnected call needs of DialerCall for its dialog: its disconnect cause, its number and its account
 * (VideoCallNotAvailablePrompt calls again with them). CallStore fills it from Telecom's call.
 */
data class DisconnectedCall(
    val disconnectCause: DisconnectCause,
    val number: String?,
    val accountHandle: PhoneAccountHandle?
)

/**
 * The dialog a disconnect cause asks for, as a description the call screen draws (CallDialogs.kt): the model's
 * AlertDialog.Builder calls kept as fields, its listeners as the [kind]'s actions.
 */
data class DisconnectDialogContent(
    val kind: Kind,
    val title: CharSequence?,
    val message: CharSequence?,
    val positiveButton: CharSequence,
    val negativeButton: CharSequence?,
    val number: String? = null,
    val accountHandle: PhoneAccountHandle? = null
) {
    enum class Kind { ENABLE_WIFI_CALLING, VIDEO_CALL_NOT_AVAILABLE, DEFAULT_ERROR }
}

/**
 * Interface for disconnect dialog, LineageOS InCallUI's DisconnectDialog (Apache-2.0).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/disconnectdialog/DisconnectDialog.java#DisconnectDialog
 */
interface DisconnectDialog {

    fun shouldShow(disconnectCause: DisconnectCause): Boolean

    fun createDialog(context: Context, call: DisconnectedCall): Pair<DisconnectDialogContent, CharSequence?>
}

/**
 * Wrapper class around android.telecom.DisconnectCause to provide more information to user: LineageOS InCallUI's
 * DisconnectMessage (Apache-2.0), the first dialog of the catalog whose shouldShow takes the cause, its dialog and its
 * toast message; none of them, neither.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/disconnectdialog/DisconnectMessage.java#DisconnectMessage
 */
class DisconnectMessage(context: Context, call: DisconnectedCall) {

    val dialog: DisconnectDialogContent?
    val toastMessage: CharSequence?
    private val cause: DisconnectCause = call.disconnectCause

    init {
        var found: Pair<DisconnectDialogContent, CharSequence?>? = null
        for (disconnectDialog in DISCONNECT_DIALOGS) {
            if (disconnectDialog.shouldShow(cause)) {
                found = disconnectDialog.createDialog(context, call)
                break
            }
        }
        dialog = found?.first
        toastMessage = found?.second
    }

    override fun toString(): String = String.format(
        Locale.ENGLISH,
        "DisconnectMessage {code: %d, description: %s, reason: %s, message: %s}",
        cause.code,
        cause.description,
        cause.reason,
        toastMessage
    )

    companion object {
        // Disconnect dialog catalog. Default error dialog MUST be last one.
        private val DISCONNECT_DIALOGS = arrayOf(
            EnableWifiCallingPrompt(), VideoCallNotAvailablePrompt(), DefaultErrorDialog()
        )
    }
}

/**
 * Prompts the user to enable Wi-Fi calling: LineageOS InCallUI's EnableWifiCallingPrompt (Apache-2.0). Its
 * openWifiCallingSettings is the call screen's (CallDialogs.kt), which holds the Context that starts it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/disconnectdialog/EnableWifiCallingPrompt.java#shouldShow
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/disconnectdialog/EnableWifiCallingPrompt.java#createDialog
 * not ported: the LogUtil lines (the app logs nothing of a call), Assert.isNotNull (Kotlin's non-null Context)
 */
class EnableWifiCallingPrompt : DisconnectDialog {

    override fun shouldShow(disconnectCause: DisconnectCause): Boolean {
        val reason = disconnectCause.reason
        return reason != null && reason.startsWith(REASON_WIFI_ON_BUT_WFC_OFF)
    }

    override fun createDialog(context: Context, call: DisconnectedCall): Pair<DisconnectDialogContent, CharSequence?> {
        val cause = call.disconnectCause
        val message = cause.description
        val dialog = DisconnectDialogContent(
            kind = DisconnectDialogContent.Kind.ENABLE_WIFI_CALLING,
            title = null,
            message = message,
            positiveButton = context.getString(R.string.incall_enable_wifi_calling_button),
            negativeButton = context.getString(android.R.string.cancel)
        )
        return dialog to message
    }

    companion object {
        // This is a hidden constant in android.telecom.DisconnectCause. Telecom sets this as a disconnect
        // reason if it wants us to prompt the user to enable Wi-Fi calling.
        const val REASON_WIFI_ON_BUT_WFC_OFF = "REASON_WIFI_ON_BUT_WFC_OFF"
        const val ACTION_WIFI_CALLING_SETTINGS = "android.settings.WIFI_CALLING_SETTINGS"
        const val ANDROID_SETTINGS_PACKAGE = "com.android.settings"
    }
}

/**
 * Prompt user to make voice call if video call is not currently available: LineageOS InCallUI's
 * VideoCallNotAvailablePrompt (Apache-2.0). Its makeVoiceCall is the call screen's (CallDialogs.kt), through Dialing.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/disconnectdialog/VideoCallNotAvailablePrompt.java#shouldShow
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/disconnectdialog/VideoCallNotAvailablePrompt.java#createDialog
 * not ported: the LogUtil lines (the app logs nothing of a call)
 */
class VideoCallNotAvailablePrompt : DisconnectDialog {

    override fun shouldShow(disconnectCause: DisconnectCause): Boolean =
        disconnectCause.code == DisconnectCause.ERROR &&
            DisconnectCause.REASON_IMS_ACCESS_BLOCKED == disconnectCause.reason

    override fun createDialog(context: Context, call: DisconnectedCall): Pair<DisconnectDialogContent, CharSequence?> {
        val title: CharSequence = context.getString(R.string.video_call_not_available_title)
        val dialog = DisconnectDialogContent(
            kind = DisconnectDialogContent.Kind.VIDEO_CALL_NOT_AVAILABLE,
            title = title,
            message = context.getString(R.string.video_call_not_available_message),
            positiveButton = context.getString(R.string.voice_call),
            negativeButton = context.getString(android.R.string.cancel),
            number = call.number,
            accountHandle = call.accountHandle
        )
        return dialog to title
    }
}

/**
 * Default error dialog shown to user after disconnect: LineageOS InCallUI's DefaultErrorDialog (Apache-2.0), the
 * network's description of an ERROR or RESTRICTED cause, one button.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/disconnectdialog/DefaultErrorDialog.java#shouldShow
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/disconnectdialog/DefaultErrorDialog.java#createDialog
 */
class DefaultErrorDialog : DisconnectDialog {

    override fun shouldShow(disconnectCause: DisconnectCause): Boolean =
        !TextUtils.isEmpty(disconnectCause.description) &&
            (disconnectCause.code == DisconnectCause.ERROR || disconnectCause.code == DisconnectCause.RESTRICTED)

    override fun createDialog(context: Context, call: DisconnectedCall): Pair<DisconnectDialogContent, CharSequence?> {
        val disconnectCause = call.disconnectCause
        val message = disconnectCause.description
        val dialog = DisconnectDialogContent(
            kind = DisconnectDialogContent.Kind.DEFAULT_ERROR,
            title = null,
            message = message,
            // The model labels this button android.R.string.cancel; ours reads OK, as the button only closes an
            // information and a button says what it does.
            positiveButton = context.getString(android.R.string.ok),
            negativeButton = null
        )
        return dialog to message
    }
}
