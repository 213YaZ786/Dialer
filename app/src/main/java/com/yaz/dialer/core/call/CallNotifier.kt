package com.yaz.dialer.core.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.net.Uri
import android.telecom.PhoneAccount
import android.telecom.TelecomManager
import android.text.TextUtils
import com.yaz.dialer.R
import com.yaz.dialer.feature.call.CallActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The call notifications, Android's own call style: the incoming one with
 * Answer and Decline, which opens the call screen over the lock screen, and
 * the ongoing one with Hang up, the speaker and the timer, which brings the screen back.
 *
 * Both are silent. Telecom rings and vibrates (the service does not claim
 * the ringing), so the contact's own ringtone, Do Not Disturb and the
 * ringer switch all keep working as the system sets them.
 */
// StatusBarNotifier(context, contactInfoCache): the notification built again when a call's contact info is complete,
// as onContactInfoComplete calls buildAndSendNotification (here the service's own rebuild of the current calls).
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/StatusBarNotifier.java#onContactInfoComplete
class CallNotifier(private val context: Context, private val buildAndSendNotification: () -> Unit = {}) {

    private val manager = context.getSystemService(NotificationManager::class.java)

    // The contactInfoCache: each call's ContactCacheEntry by call id, dropped with the call.
    private val contactInfoCache = HashMap<Int, ContactCacheEntry>()
    private val contactInfoRequested = HashSet<Int>()
    private val contactInfoScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * Called when the contact info of [callId] is complete, on the main thread: kept for the call while it is
     * there, and the notification built again with it.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/StatusBarNotifier.java#onContactInfoComplete
     * not ported: onImageLoadComplete (the photo comes in the same entry), getLogState's contactLookupResult (no call log state)
     */
    internal fun onContactInfoComplete(callId: Int, entry: ContactCacheEntry) {
        // A call already gone is dropped again by the next build, which keeps only the calls there.
        contactInfoRequested.add(callId)
        contactInfoCache[callId] = entry
        buildAndSendNotification()
    }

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
        val ids = state.calls.mapTo(HashSet()) { it.id }
        contactInfoCache.keys.retainAll(ids)
        contactInfoRequested.retainAll(ids)
        val call = state.primary ?: return null
        if (call.phase == CallPhase.ENDED && !state.anyLive) return null
        val contactInfo = contactInfoCache[call.id]
        if (contactInfo == null && !call.isConference && contactInfoRequested.add(call.id)) findInfo(call)
        // The model's largeIcon, the caller's round photo, on the CallStyle's person, which Android draws in the
        // notification and the status bar's call chip; the person's uri as addPersonReference gives it.
        val largeIcon = getLargeIconToDisplay(contactInfo, call)
        val person = Person.Builder().setName(call.title).setImportant(true)
            .apply {
                if (largeIcon != null) setIcon(Icon.createWithBitmap(largeIcon))
                personReferenceUri(contactInfo, call)?.let { setUri(it) }
            }
            .build()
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
                    ).apply {
                        // LineageOS's createIncomingCallNotification: a ringing video call gets addVideoCallAction (its
                        // answer as video, the camera icon and "Video" text) where a voice call gets addAnswerAction.
                        // CallStyle draws Answer itself: setIsVideo(true) makes it the video answer, and the answer
                        // intent answers the call as offered (CallStore.answer's videoState).
                        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/StatusBarNotifier.java#addVideoCallAction
                        // not ported: createNotificationPendingIntent, ACTION_ANSWER_VIDEO_INCOMING_CALL (in app/src/main/java/com/yaz/dialer/core/call/CallNotifier.kt#screen)
                        // not ported: Notification.Action.Builder, quantum_ic_videocam_vd_white_24, getActionText, notification_action_answer_video (platform: CallStyle draws its own answer)
                        // not ported: LogUtil (platform: the app logs nothing of a call)
                        if (call.video) setIsVideo(true)
                    }
                )
                .setContentText(getContentString(call))
                .apply { if (!screenShown) setFullScreenIntent(open, true) }
                .setContentIntent(open)
                .setOngoing(true)
                .setLargeIcon(largeIcon)
                .apply { addPersonReference(this, contactInfo, call) }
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
                .setLargeIcon(largeIcon)
                .apply { addPersonReference(this, contactInfo, call) }
                .build()
        }
    }

    /**
     * The person behind the call for Android's notification ranking: the contact's lookup uri when known and not a
     * work contact, else the tel: uri of the number. The number is the call's own only while Telecom shows it
     * (CallInfo.number holds a hidden number's stand-in words otherwise, where the model's getNumber is empty).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/StatusBarNotifier.java#L547-L561
     */
    private fun addPersonReference(builder: Notification.Builder, contactInfo: ContactCacheEntry?, call: CallInfo) {
        val uri = personReferenceUri(contactInfo, call)
        if (uri != null) {
            builder.addPerson(Person.Builder().setUri(uri).build())
        }
    }

    // addPersonReference's uri, also given to the CallStyle's person.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/StatusBarNotifier.java#L547-L561
    private fun personReferenceUri(contactInfo: ContactCacheEntry?, call: CallInfo): String? {
        // Query {@link Contacts#CONTENT_LOOKUP_URI} directly with work lookup key is not allowed.
        // So, do not pass {@link Contacts#CONTENT_LOOKUP_URI} to NotificationManager to avoid
        // NotificationManager using it.
        var uri: String? = null
        val number = call.number.takeIf { call.numberPresentation == TelecomManager.PRESENTATION_ALLOWED }
        if (contactInfo?.lookupUri != null && contactInfo.userType != ContactInfo.USER_TYPE_WORK) {
            uri = contactInfo.lookupUri.toString()
        } else if (!TextUtils.isEmpty(number)) {
            uri = Uri.fromParts(PhoneAccount.SCHEME_TEL, number, null).toString()
        }
        return uri
    }

    /**
     * Gets a large icon from the contact info object to display in the notification: the contact's photo, already
     * round at the notification's large icon size. A conference has no contact info.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/StatusBarNotifier.java#L563-L600
     * not ported: LetterTileDrawable (CallStyle draws its own default face for a person without an icon)
     * not ported: blocked_contact of a spam call (no spam mark on calls here), Trace
     * not ported: getRoundedIcon (ContactPhotoLoader.loadPhotoIcon already gives the photo circular at notification_large_icon_width)
     */
    private fun getLargeIconToDisplay(contactInfo: ContactCacheEntry?, call: CallInfo): Bitmap? {
        var largeIcon: Bitmap? = null
        if (contactInfo?.photo != null && !call.isConference) {
            largeIcon = contactInfo.photo
        }
        return largeIcon
    }

    /**
     * Looks up the call's contact off the main thread for the notification, then onContactInfoComplete on the main
     * thread: Android's contacts by the number (CallLogNotificationsQueryHelper's getContactInfo, the missed call
     * notice's lookup), the photo through its ContactPhotoLoader (only a photo of Android's contacts provider).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/ContactInfoCache.java#L351-L433
     * not ported: callBacks per call, needForceQuery, CallerInfoQueryToken and queryId (one lookup per
     * call id), CallerInfoUtils.getCallerInfoForCall and FindInfoCallback (the lookup above), Trace and Log
     */
    private fun findInfo(call: CallInfo) {
        val callId = call.id
        val number = call.number
        val numberPresentation = call.numberPresentation
        val appContext = context.applicationContext
        contactInfoScope.launch {
            val cacheEntry = withContext(Dispatchers.IO) {
                runCatching {
                    val info = CallLogNotificationsQueryHelper.getInstance(appContext).getContactInfo(number, numberPresentation, null)
                    ContactCacheEntry(info.lookupUri, info.userType, ContactPhotoLoader(appContext, info).loadPhotoIcon())
                }.getOrNull()
            } ?: return@launch
            onContactInfoComplete(callId, cacheEntry)
        }
    }

    /**
     * Blows away the stored cache values, the service gone; a lookup still running is dropped.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/ContactInfoCache.java#clearCache
     */
    fun clearCache() {
        contactInfoScope.cancel()
        contactInfoCache.clear()
        contactInfoRequested.clear()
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
            // CallInfo's shownCallSubject: the same test as the call screen's, the subject wrapped.
            val callSubject = call.shownCallSubject()
            if (!TextUtils.isEmpty(callSubject)) {
                return callSubject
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

/**
 * This is cached contact info, which should be the ONLY info used by the notification: the fields it reads, its
 * photo the round bitmap ContactPhotoLoader gives (the model's Drawable).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/ContactInfoCache.java#ContactCacheEntry
 * not ported: isLocalContact, toString, namePrimary, nameAlternative, number, location, label, photoType, isSipCall, hasPendingQuery, displayPhotoUri, lookupKey, contactLookupResult, contactRingtoneUri, queryId, originalPhoneNumber, shouldShowLocation, isBusiness, isEmergencyNumber, isVoicemailNumber (the notification's text is the call's)
 */
class ContactCacheEntry(
    val lookupUri: Uri?, // Sent to NotificationMananger
    val userType: Long = ContactInfo.USER_TYPE_CURRENT,
    val photo: Bitmap?
)
