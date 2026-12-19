package com.yaz.dialer.core.call

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.telecom.CallAudioState
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log
import androidx.annotation.WorkerThread
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Decline, Hang up and the speaker, pressed in a call notification, and the missed call notices' Call back and
 * swipes. Not exported: only our own notifications reach it.
 */
class CallActionReceiver : BroadcastReceiver(), KoinComponent {

    private val calls: CallStore by inject()

    // The call notification's actions, as LineageOS InCallUI's NotificationBroadcastReceiver#onReceive takes them
    // (Apache-2.0, The Android Open Source Project): Decline and Hang up on the call they name, the speaker on through
    // setAudioRoute(ROUTE_SPEAKER), off through setAudioRoute(ROUTE_WIRED_OR_EARPIECE).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/NotificationBroadcastReceiver.java#onReceive
    // not ported: answerIncomingCall (Answer opens the call screen, which answers and closes the shade)
    // not ported: acceptUpgradeRequest, declineUpgradeRequest (no video upgrade yet: Dialer's CLAUDE.md)
    // not ported: pullExternalCall, closeSystemDialogs (no external calls are shown)
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_LEGACY_VOICEMAIL_DISMISSED -> {
                // CallLogNotificationsService#onHandleIntent's ACTION_LEGACY_VOICEMAIL_DISMISSED: a preference write
                // only, no call log permission asked.
                IntentCompat.getParcelableExtra(intent, EXTRA_PHONE_ACCOUNT_HANDLE, PhoneAccountHandle::class.java)?.let {
                    LegacyVoicemailNotificationReceiver.setDismissed(context, it, true)
                }
                return
            }
            ACTION_CANCEL_ALL_MISSED_CALLS,
            ACTION_CANCEL_SINGLE_MISSED_CALL,
            ACTION_CALL_BACK_FROM_MISSED_CALL_NOTIFICATION -> {
                val pendingResult = goAsync()
                val app = context.applicationContext
                DialerExecutor.executeSerial(pendingResult) { onHandleIntent(app, intent) }
                return
            }
        }
        val id = intent.getIntExtra(CallNotifier.EXTRA_CALL, -1)
        if (id < 0) return
        when (intent.action) {
            CallNotifier.ACTION_DECLINE -> calls.decline(id)
            CallNotifier.ACTION_HANG_UP -> calls.hangUp(id)
            CallNotifier.ACTION_TURN_ON_SPEAKER -> setAudioRoute(CallAudioState.ROUTE_SPEAKER)
            CallNotifier.ACTION_TURN_OFF_SPEAKER -> setAudioRoute(CallAudioState.ROUTE_WIRED_OR_EARPIECE)
        }
    }

    /**
     * TelecomAdapter's setAudioRoute hands the route to the InCallService, and Telecom's CallAudioManager#setAudioRoute
     * switches to it; here CallStore does, which routes for the call screen while the service is bound. Android 14's
     * call endpoints take a route of their own, never a mask: each kind is the route of that kind the service
     * published, as the call island picks one, and ROUTE_WIRED_OR_EARPIECE the baseline below. With no service or no
     * such route nothing happens, as the model only logs.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/TelecomAdapter.java#setAudioRoute
     * https://raw.githubusercontent.com/LineageOS/android_packages_services_Telecomm/lineage-23.0/src/com/android/server/telecom/CallAudioManager.java#setAudioRoute
     * Its bluetoothAddress is left out: the first Bluetooth route is taken, the notification never asks for one.
     */
    private fun setAudioRoute(route: Int) {
        val kind = when (route) {
            CallAudioState.ROUTE_BLUETOOTH -> AudioRoute.Kind.BLUETOOTH
            CallAudioState.ROUTE_SPEAKER -> AudioRoute.Kind.SPEAKER
            CallAudioState.ROUTE_WIRED_HEADSET -> AudioRoute.Kind.WIRED
            CallAudioState.ROUTE_EARPIECE -> AudioRoute.Kind.EARPIECE
            CallAudioState.ROUTE_WIRED_OR_EARPIECE ->
                calculateBaselineRouteMessage(isExplicitUserRequest = true, includeBluetooth = false)
            // InCallService requested an invalid audio route
            else -> return
        }
        calls.state.value.routes.firstOrNull { it.kind == kind }?.let(calls::route)
    }

    /**
     * Where ROUTE_WIRED_OR_EARPIECE goes: CallAudioManager sends it as USER_SWITCH_BASELINE_ROUTE without Bluetooth,
     * and CallAudioRouteStateMachine's calculateBaselineRouteMessage picks the route among the available ones (the
     * routes the service published), returned here as the route's kind rather than its switch message.
     * https://raw.githubusercontent.com/LineageOS/android_packages_services_Telecomm/lineage-23.0/src/com/android/server/telecom/CallAudioRouteStateMachine.java#L2063-L2084
     * not ported: mHasUserExplicitlyLeftBluetooth, isWatchActiveOrOnlyWatchesAvailable (Telecom's own state)
     */
    private fun calculateBaselineRouteMessage(isExplicitUserRequest: Boolean, includeBluetooth: Boolean): AudioRoute.Kind {
        var isSkipEarpiece = false
        if (!isExplicitUserRequest) {
            // Check video calls to skip earpiece since the baseline for video
            // calls should be the speakerphone route
            isSkipEarpiece = calls.state.value.calls.any { it.video && it.phase != CallPhase.ENDED }
        }
        val availableRoutes = calls.state.value.routes.map { it.kind }
        return if (AudioRoute.Kind.BLUETOOTH in availableRoutes && includeBluetooth) {
            AudioRoute.Kind.BLUETOOTH
        } else if (AudioRoute.Kind.EARPIECE in availableRoutes && !isSkipEarpiece) {
            AudioRoute.Kind.EARPIECE
        } else if (AudioRoute.Kind.WIRED in availableRoutes) {
            AudioRoute.Kind.WIRED
        } else {
            AudioRoute.Kind.SPEAKER
        }
    }

    /**
     * The missed call notices' actions, LineageOS Dialer's CallLogNotificationsService (Apache-2.0, The Android Open
     * Source Project): cancel all (a swipe of the summary), cancel single (a swipe of one call's notice) and call back,
     * each marking the call log read and cancelling as the model does. Its IntentService becomes this receiver's
     * goAsync, the work on DialerExecutor off the main thread: nothing stays running once it is done.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogNotificationsService.java#onHandleIntent
     * not ported: markAllNewVoicemailsAsOld, createMarkAllNewVoicemailsAsOldIntent, createMarkSingleNewVoicemailAsOldIntent
     * (no visual voicemail here); ACTION_LEGACY_VOICEMAIL_DISMISSED is handled in onReceive, before the permission check
     * not ported: CancelAllMissedCallsWorker, cancelAllMissedCalls (onHandleIntent already runs on DialerExecutor;
     * CallHistory keeps its own cancelAllMissedCalls)
     */
    @WorkerThread
    private fun onHandleIntent(context: Context, intent: Intent) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALL_LOG) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.e("CallLogNotifications", "no READ_CALL_LOG permission")
            return
        }

        when (intent.action) {
            ACTION_CANCEL_ALL_MISSED_CALLS -> cancelAllMissedCallsBackground(context)
            ACTION_CANCEL_SINGLE_MISSED_CALL -> {
                val callUri = intent.data
                CallLogNotificationsQueryHelper.markSingleMissedCallInCallLogAsRead(context, callUri)
                MissedCallNotificationCanceller.cancelSingle(context, callUri)
                cancelMissedCallsNotification(context)
            }
            ACTION_CALL_BACK_FROM_MISSED_CALL_NOTIFICATION ->
                MissedCallNotifier.getInstance(context).callBackFromMissedCall(
                    intent.getStringExtra(MissedCallReceiver.EXTRA_NOTIFICATION_PHONE_NUMBER),
                    intent.data
                )
        }
    }

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogNotificationsService.java#cancelAllMissedCallsBackground
    @WorkerThread
    private fun cancelAllMissedCallsBackground(context: Context) {
        CallLogNotificationsQueryHelper.markAllMissedCallsInCallLogAsRead(context)
        MissedCallNotificationCanceller.cancelAll(context)
        cancelMissedCallsNotification(context)
    }

    /** TelecomUtil's cancelMissedCallsNotification: Telecom keeps its own count of missed calls, this resets it. */
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomUtil.java#cancelMissedCallsNotification
    // MODIFY_PHONE_STATE is not declared: Telecom lets the default dialer make this call (TelecomManager's documentation).
    @android.annotation.SuppressLint("MissingPermission")
    private fun cancelMissedCallsNotification(context: Context) {
        runCatching {
            try {
                context.getSystemService(TelecomManager::class.java).cancelMissedCallsNotification()
            } catch (e: SecurityException) {
                Log.w("CallActionReceiver", "TelecomManager.cancelMissedCalls called without permission.")
            }
        }
    }

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogNotificationsService.java#createCancelAllMissedCallsPendingIntent
    companion object {
        internal const val ACTION_CANCEL_ALL_MISSED_CALLS = "com.yaz.dialer.calllog.ACTION_CANCEL_ALL_MISSED_CALLS"

        internal const val ACTION_CANCEL_SINGLE_MISSED_CALL = "com.yaz.dialer.calllog.ACTION_CANCEL_SINGLE_MISSED_CALL"

        /** Action to call back a missed call. */
        const val ACTION_CALL_BACK_FROM_MISSED_CALL_NOTIFICATION = "com.yaz.dialer.calllog.CALL_BACK_FROM_MISSED_CALL_NOTIFICATION"

        const val UNKNOWN_MISSED_CALL_COUNT = -1

        fun createCancelAllMissedCallsPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, CallActionReceiver::class.java)
            intent.setAction(ACTION_CANCEL_ALL_MISSED_CALLS)
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        }

        fun createCancelSingleMissedCallPendingIntent(context: Context, callUri: Uri?): PendingIntent {
            val intent = Intent(context, CallActionReceiver::class.java)
            intent.setAction(ACTION_CANCEL_SINGLE_MISSED_CALL)
            intent.setData(callUri)
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        }

        internal const val ACTION_LEGACY_VOICEMAIL_DISMISSED = "com.yaz.dialer.calllog.ACTION_LEGACY_VOICEMAIL_DISMISSED"

        private const val EXTRA_PHONE_ACCOUNT_HANDLE = "PHONE_ACCOUNT_HANDLE"

        // The model's service intent becomes this receiver's. Its identifier is the handle's id: extras never tell two
        // PendingIntents apart, so with two SIMs each keeps its own handle.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogNotificationsService.java#createLegacyVoicemailDismissedPendingIntent
        // not ported: onHandleIntent, cancelAllMissedCallsBackground (ported above in this file)
        // not ported: createCancelAllMissedCallsPendingIntent (ported above in this file)
        // not ported: createCancelSingleMissedCallPendingIntent (ported above in this file)
        // not ported: cancelAllMissedCalls, doInBackground (onHandleIntent runs off the main thread already)
        // not ported: markAllNewVoicemailsAsOld (no visual voicemail here)
        // not ported: createMarkAllNewVoicemailsAsOldIntent (no visual voicemail here)
        // not ported: createMarkSingleNewVoicemailAsOldIntent (no visual voicemail here)
        fun createLegacyVoicemailDismissedPendingIntent(context: Context, phoneAccountHandle: PhoneAccountHandle): PendingIntent {
            val intent = Intent(context, CallActionReceiver::class.java)
            intent.setAction(ACTION_LEGACY_VOICEMAIL_DISMISSED)
            intent.setIdentifier(phoneAccountHandle.id)
            intent.putExtra(EXTRA_PHONE_ACCOUNT_HANDLE, phoneAccountHandle)
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
