package com.yaz.dialer.core.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.telecom.TelecomManager
import android.text.TextUtils
import com.yaz.dialer.R
import com.yaz.dialer.feature.call.CallActivity

/**
 * The call notifications, Android's own call style: the incoming one with
 * Answer and Decline, which opens the call screen over the lock screen, and
 * the ongoing one with Hang up, the speaker and the timer, which brings the screen back.
 *
 * Both are silent. Telecom rings and vibrates (the service does not claim
 * the ringing), so the contact's own ringtone, Do Not Disturb and the
 * ringer switch all keep working as the system sets them.
 */
class CallNotifier(private val context: Context) {

    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_INCOMING, "Incoming calls", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(false)
                },
                NotificationChannel(CHANNEL_ONGOING, "Ongoing calls", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        )
    }

    /**
     * The notification for [state], or null when no call is left. While the
     * call screen is in front, a ringing call goes on the quiet channel with
     * no full screen intent, so no banner covers the screen's own buttons.
     */
    fun build(state: CallsState, screenShown: Boolean): Notification? {
        val call = state.primary ?: return null
        if (call.phase == CallPhase.ENDED && !state.anyLive) return null
        val person = Person.Builder().setName(call.title).setImportant(true).build()
        val open = screen(OPEN_REQUEST, null, call.id)

        return if (call.phase == CallPhase.RINGING) {
            Notification.Builder(context, if (screenShown) CHANNEL_ONGOING else CHANNEL_INCOMING)
                .setSmallIcon(R.drawable.ic_stat_dialer)
                .setCategory(Notification.CATEGORY_CALL)
                .setStyle(
                    Notification.CallStyle.forIncomingCall(
                        person,
                        action(ACTION_DECLINE, call.id),
                        // Answering opens the call screen too, which also
                        // closes the shade the notification was in.
                        screen(ANSWER_REQUEST, CallActivity.EXTRA_ANSWER, call.id)
                    )
                )
                .setContentText(getContentString(call))
                .apply { if (!screenShown) setFullScreenIntent(open, true) }
                .setContentIntent(open)
                .setOngoing(true)
                .build()
        } else {
            Notification.Builder(context, CHANNEL_ONGOING)
                .setSmallIcon(R.drawable.ic_stat_dialer)
                .setCategory(Notification.CATEGORY_CALL)
                // Android's call style: the system shows the call as its own chip in the
                // status bar, with the timer, and a tap brings the call screen back
                // (https://developer.android.com/develop/ui/views/notifications/call-style).
                .setStyle(Notification.CallStyle.forOngoingCall(person, action(ACTION_HANG_UP, call.id)))
                .setContentText(statusOf(call))
                .apply {
                    if (call.connectedAt > 0) setWhen(call.connectedAt).setUsesChronometer(true).setShowWhen(true)
                    // After Hang up, the speaker, for a call active, on hold or dialing, as the model's ongoing
                    // notification adds them; the service builds it again at each change of the route.
                    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/StatusBarNotifier.java#L414-L420
                    if (call.phase == CallPhase.ACTIVE || call.phase == CallPhase.HOLDING || call.phase == CallPhase.DIALING) {
                        addSpeakerAction(this, state, call.id)
                    }
                }
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
        }
    }

    // The speaker from the ongoing call's notification, as LineageOS InCallUI's StatusBarNotifier adds it (Apache-2.0,
    // The Android Open Source Project): none while Bluetooth is there, Speaker off on the speaker, Speaker on from the
    // earpiece or a wired headset. Its CallAudioState masks read on the routes the service publishes: Bluetooth among
    // the supported routes, the route the current one. The labels are the call island's own, its icons the model's.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/StatusBarNotifier.java#addSpeakerAction
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/StatusBarNotifier.java#addSpeakerOnAction
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/StatusBarNotifier.java#addSpeakerOffAction
    // Its LogUtil.d lines are left out (no log of a call). Its createNotificationPendingIntent is the app's action():
    // explicit to CallActionReceiver, immutable, the call's id in it as Hang up's.
    private fun addSpeakerAction(builder: Notification.Builder, callAudioState: CallsState, id: Int) {
        if (callAudioState.routes.any { it.kind == AudioRoute.Kind.BLUETOOTH }) {
            // Don't add speaker button if bluetooth is connected
            return
        }
        val route = callAudioState.route?.kind
        if (route == AudioRoute.Kind.SPEAKER) {
            addSpeakerOffAction(builder, id)
        } else if (route == AudioRoute.Kind.WIRED || route == AudioRoute.Kind.EARPIECE) {
            addSpeakerOnAction(builder, id)
        }
    }

    private fun addSpeakerOnAction(builder: Notification.Builder, id: Int) {
        val speakerOnPendingIntent = action(ACTION_TURN_ON_SPEAKER, id)
        builder.addAction(
            Notification.Action.Builder(
                Icon.createWithResource(context, R.drawable.quantum_ic_volume_up_vd_theme_24),
                "Speaker",
                speakerOnPendingIntent
            ).build()
        )
    }

    private fun addSpeakerOffAction(builder: Notification.Builder, id: Int) {
        val speakerOffPendingIntent = action(ACTION_TURN_OFF_SPEAKER, id)
        builder.addAction(
            Notification.Action.Builder(
                Icon.createWithResource(context, R.drawable.quantum_ic_phone_in_talk_vd_theme_24),
                "Earpiece",
                speakerOffPendingIntent
            ).build()
        )
    }

    /**
     * The ringing call's text, LineageOS InCallUI's StatusBarNotifier#getContentString (Apache-2.0, The Android Open
     * Source Project): for an incoming call whose number is shown, the call subject when there is one and the call's
     * account supports call subjects; else the words the ringing notification had (an encrypted call says so, a saved
     * caller's number under the name). The subject is plain text from outside: Notification draws it as it is, no link
     * made, and it is never logged.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/StatusBarNotifier.java#getContentString
     * not ported: getChildNumber, child_number (the child address: CallInfo carries none)
     * not ported: getOngoingCallNotificationMessage, getIncomingCallNotificationMessage, getWifiBrand, getMultiSimIncomingText,
     * hasMultiplePhoneAccounts, isSpam, isWorkCall, PROPERTY_ENTERPRISE_CALL, ONHOLD, isDialing, getVideoTech (the rest of
     * the text: the ringing notification's own words above, the ongoing call's in statusOf; CallStyle shows the
     * caller and Android draws the call chip)
     */
    private fun getContentString(call: CallInfo): String? {
        val isIncomingOrWaiting = call.phase == CallPhase.RINGING

        if (isIncomingOrWaiting && call.numberPresentation == TelecomManager.PRESENTATION_ALLOWED) {
            if (!TextUtils.isEmpty(call.callSubject) && call.isCallSubjectSupported) {
                return call.callSubject
            }
        }

        return if (call.encrypted) "Encrypted call" else call.number.takeIf { call.name != null }
    }

    private fun statusOf(call: CallInfo): String = when (call.phase) {
        CallPhase.DIALING -> (if (call.connecting) "Connecting" else "Calling").let { if (call.encrypted) "$it, encrypted" else it }
        CallPhase.HOLDING -> "On hold"
        CallPhase.CHOOSE_SIM -> "Choose a SIM"
        CallPhase.ENDED -> "Call ended"
        else -> if (call.encrypted) "Encrypted call" else "Ongoing call"
    }

    private fun screen(request: Int, extra: String?, id: Int): PendingIntent {
        val intent = Intent(context, CallActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .apply { if (extra != null) putExtra(extra, id) }
        return PendingIntent.getActivity(
            context, request + id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun action(action: String, id: Int): PendingIntent {
        val intent = Intent(context, CallActionReceiver::class.java)
            .setAction(action)
            .putExtra(EXTRA_CALL, id)
        return PendingIntent.getBroadcast(
            context, action.hashCode() + id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val NOTIFICATION_ID = 1
        const val CHANNEL_INCOMING = "incoming_calls"
        const val CHANNEL_ONGOING = "ongoing_calls"
        const val ACTION_DECLINE = "com.yaz.dialer.DECLINE"
        const val ACTION_HANG_UP = "com.yaz.dialer.HANG_UP"
        // NotificationBroadcastReceiver's ACTION_TURN_ON_SPEAKER and ACTION_TURN_OFF_SPEAKER, in the app's names.
        const val ACTION_TURN_ON_SPEAKER = "com.yaz.dialer.TURN_ON_SPEAKER"
        const val ACTION_TURN_OFF_SPEAKER = "com.yaz.dialer.TURN_OFF_SPEAKER"
        const val ACTION_CALL_BACK = "com.yaz.dialer.CALL_BACK"
        const val ACTION_CLEAR_MISSED = "com.yaz.dialer.CLEAR_MISSED"
        const val EXTRA_CALL = "call"
        const val EXTRA_NUMBER = "number"
        private const val OPEN_REQUEST = 1000
        private const val ANSWER_REQUEST = 2000
    }
}
