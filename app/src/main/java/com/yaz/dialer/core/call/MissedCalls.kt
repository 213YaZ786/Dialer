/*
 * Copyright (C) 2016 The Android Open Source Project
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
 */

package com.yaz.dialer.core.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.net.Uri
import android.provider.CallLog.Calls
import android.provider.ContactsContract
import android.service.notification.StatusBarNotification
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.text.BidiFormatter
import android.text.TextDirectionHeuristics
import android.text.TextUtils
import android.util.Log
import android.util.Pair
import androidx.annotation.WorkerThread
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import androidx.core.os.UserManagerCompat
import com.yaz.dialer.MainActivity
import com.yaz.dialer.R
import com.yaz.dialer.core.call.CallLogNotificationsQueryHelper.NewCall
import com.yaz.dialer.core.helplines.SensitiveCallLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives broadcasts that should trigger a refresh of the missed call notification. Telecom hands the missed calls to
 * the phone app and shows its own notice only when no phone app takes them. Only the system may send it (the
 * manifest's MODIFY_PHONE_STATE): another app cannot fake a missed call whose Call back dials its number.
 * LineageOS Dialer's MissedCallNotificationReceiver, ported as it is: goAsync, the work done off the main thread, an
 * unknown count left to the call log. Its DialerExecutor's non UI task is a coroutine on [DialerExecutor].
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/MissedCallNotificationReceiver.java#onReceive
 */
class MissedCallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (ACTION_SHOW_MISSED_CALLS_NOTIFICATION != action) {
            return
        }

        val count = intent.getIntExtra(EXTRA_NOTIFICATION_COUNT, CallActionReceiver.UNKNOWN_MISSED_CALL_COUNT)
        val phoneNumber = intent.getStringExtra(EXTRA_NOTIFICATION_PHONE_NUMBER)

        val pendingResult = goAsync()

        DialerExecutor.executeParallel(pendingResult) {
            MissedCallNotifier.getInstance(context.applicationContext).updateMissedCallNotification(count, phoneNumber)
        }
    }

    companion object {
        const val ACTION_SHOW_MISSED_CALLS_NOTIFICATION = TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION
        const val EXTRA_NOTIFICATION_COUNT = TelecomManager.EXTRA_NOTIFICATION_COUNT
        const val EXTRA_NOTIFICATION_PHONE_NUMBER = TelecomManager.EXTRA_NOTIFICATION_PHONE_NUMBER
    }
}

/**
 * The model's DialerExecutor for this work: its non UI task builder run off the main thread, executeSerial one task
 * after the other, its onSuccess and onFailure finishing the broadcast's pendingResult. Nothing stays running: each task
 * ends with its work, the receiver's goAsync keeping the process only until then.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/MissedCallNotificationReceiver.java#onReceive
 */
internal object DialerExecutor {

    private val nonUiSerial = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    /** The model's executeParallel and executeSerial alike: missed call work is serial here, one notice at a time. */
    fun executeParallel(pendingResult: BroadcastReceiver.PendingResult?, worker: () -> Unit) = executeSerial(pendingResult, worker)

    fun executeSerial(pendingResult: BroadcastReceiver.PendingResult?, worker: () -> Unit) {
        nonUiSerial.launch {
            try {
                worker()
                Log.i("MissedCallNotifier", "update missed call notifications successful")
            } catch (throwable: RuntimeException) {
                Log.i("MissedCallNotifier", "update missed call notifications failed")
            } finally {
                pendingResult?.finish()
            }
        }
    }
}

/**
 * Creates a notification for calls that the user missed (neither answered nor rejected). LineageOS Dialer's
 * MissedCallNotifier, ported whole: one notice per missed call under a group summary, each tagged with its call, its
 * caller's name and photo, the call's own time; "Missed call" or "N missed calls"; public versions for a locked screen
 * hiding sensitive content; Call back and Message only once the user is unlocked and the number is known.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/MissedCallNotifier.java#updateMissedCallNotification
 * Kept of the app's: CATEGORY_MISSED_CALL, VISIBILITY_PRIVATE, immutable explicit PendingIntents, no personal data in
 * logs, Call back through CallActionReceiver (Telecom's placeCall, as the app's Dialing).
 * not ported: doInBackground (the receiver's DialerExecutor calls updateMissedCallNotification)
 * not ported: closeSystemDialogs (BROADCAST_CLOSE_SYSTEM_DIALOGS is the system's)
 * not ported: postCallMessage of getNotificationForCall (no post call notes in Dialer)
 * not ported: NOTIFICATION_MISSED_WORK_CALL_TITLE (ContactLookup reads no work profile contact)
 */
class MissedCallNotifier private constructor(
    private val context: Context,
    private val callLogNotificationsQueryHelper: CallLogNotificationsQueryHelper,
) {

    /**
     * Update missed call notifications from the call log. Accepts default information in case call log cannot be
     * accessed.
     *
     * @param count the number of missed calls to display if call log cannot be accessed. May be
     *     [CallActionReceiver.UNKNOWN_MISSED_CALL_COUNT] if unknown.
     * @param number the phone number of the most recent call to display if the call log cannot be accessed. May be
     *     null if unknown.
     */
    @WorkerThread
    fun updateMissedCallNotification(count: Int, number: String?) {
        var count = count
        val titleText: String
        var expandedText: CharSequence? // The text in the notification's line 1 and 2.

        NotificationChannelManager.initChannels(context)

        val newCalls = callLogNotificationsQueryHelper.getNewMissedCalls()

        removeSelfManagedCalls(newCalls)

        if ((newCalls != null && newCalls.isEmpty()) || count == 0) {
            // No calls to notify about: clear the notification.
            CallLogNotificationsQueryHelper.markAllMissedCallsInCallLogAsRead(context)
            MissedCallNotificationCanceller.cancelAll(context)
            return
        }

        if (newCalls != null) {
            if (count != CallActionReceiver.UNKNOWN_MISSED_CALL_COUNT && count != newCalls.size) {
                Log.w(TAG, "Call count does not match call log count. count: $count newCalls.size(): ${newCalls.size}")
            }
            count = newCalls.size
        }

        if (count == CallActionReceiver.UNKNOWN_MISSED_CALL_COUNT) {
            // If the intent did not contain a count, and we are unable to get a count from the
            // call log, then no notification can be shown.
            Log.i(TAG, "unknown missed call count")
            return
        }

        val groupSummary = createNotificationBuilder()
        val useCallList = newCalls != null

        // Without the log's rows, Telecom's own number: a helpline's call is never notified (SensitiveCallLog, as
        // CallLogNotificationsQueryHelper's query leaves its row out).
        if (count == 1 && !useCallList && !SensitiveCallLog(context).okayToLogCall(null, number)) {
            return
        }

        if (count == 1) {
            // The model's null callsUri: the log's own URI stands for it, only the number is read of this call.
            val call = if (useCallList) newCalls!![0] else NewCall(
                Calls.CONTENT_URI,
                null,
                number,
                Calls.PRESENTATION_ALLOWED,
                null,
                null,
                null,
                System.currentTimeMillis()
            )

            val contactInfo = callLogNotificationsQueryHelper.getContactInfo(call.number, call.numberPresentation, call.countryIso)
            titleText = context.getString(R.string.notification_missedCallTitle)

            expandedText = if (TextUtils.equals(contactInfo.name, contactInfo.formattedNumber) ||
                TextUtils.equals(contactInfo.name, contactInfo.number)
            ) {
                PhoneNumberUtils.createTtsSpannable(
                    BidiFormatter.getInstance().unicodeWrap(contactInfo.name, TextDirectionHeuristics.LTR)
                )
            } else {
                contactInfo.name
            }

            val loader = ContactPhotoLoader(context, contactInfo)
            val photoIcon = loader.loadPhotoIcon()
            if (photoIcon != null) {
                groupSummary.setLargeIcon(photoIcon)
            }
        } else {
            titleText = context.getString(R.string.notification_missedCallsTitle)
            expandedText = context.getString(R.string.notification_missedCallsMsg, count)
        }

        // Create a public viewable version of the notification, suitable for display when sensitive
        // notification content is hidden.
        val publicSummaryBuilder = createNotificationBuilder()
        publicSummaryBuilder
            .setContentTitle(titleText)
            .setContentIntent(createCallLogPendingIntent())
            .setDeleteIntent(CallActionReceiver.createCancelAllMissedCallsPendingIntent(context))

        // Create the notification summary suitable for display when sensitive information is showing.
        groupSummary
            .setContentTitle(titleText)
            .setContentText(expandedText)
            .setContentIntent(createCallLogPendingIntent())
            .setDeleteIntent(CallActionReceiver.createCancelAllMissedCallsPendingIntent(context))
            .setGroupSummary(useCallList)
            .setOnlyAlertOnce(useCallList)
            .setPublicVersion(publicSummaryBuilder.build())
            .setChannelId(NotificationChannelManager.MISSED_CALL)

        val notification = groupSummary.build()
        configureLedOnNotification(notification)

        DialerNotificationManager.notify(
            context,
            MissedCallConstants.GROUP_SUMMARY_NOTIFICATION_TAG,
            MissedCallConstants.NOTIFICATION_ID,
            notification
        )

        if (useCallList) {
            // Do not repost active notifications to prevent erasing post call notes.
            val activeAndThrottledTags = HashSet<String?>()
            for (activeNotification in DialerNotificationManager.getActiveNotifications(context)) {
                activeAndThrottledTags.add(activeNotification.tag)
            }
            // Do not repost throttled notifications
            for (throttledNotification in DialerNotificationManager.getThrottledNotificationSet()) {
                activeAndThrottledTags.add(throttledNotification.tag)
            }

            for (call in newCalls!!) {
                val callTag = getNotificationTagForCall(call)
                if (!activeAndThrottledTags.contains(callTag)) {
                    DialerNotificationManager.notify(context, callTag, MissedCallConstants.NOTIFICATION_ID, getNotificationForCall(call))
                }
            }
        }
    }

    /**
     * Remove self-managed calls from [newCalls]. If a [PhoneAccount] declared it is
     * [PhoneAccount.CAPABILITY_SELF_MANAGED], it should handle the in call UI and notifications itself, but might still
     * write to call log with [PhoneAccount.EXTRA_LOG_SELF_MANAGED_CALLS].
     * The app's own exception: a call of SMS's encrypted line is shown on this app's call screen and logged by it
     * (EncryptedCalls), so its missed call is one more notice of the group.
     */
    private fun removeSelfManagedCalls(newCalls: MutableList<NewCall>?) {
        if (newCalls == null) {
            return
        }

        val telecomManager = context.getSystemService(TelecomManager::class.java)
        val iterator = newCalls.iterator()
        while (iterator.hasNext()) {
            val call = iterator.next()
            if (call.accountComponentName == null || call.accountId == null) {
                continue
            }
            if (EncryptedCalls.isEncrypted(context, call.accountComponentName)) {
                continue
            }
            val componentName = ComponentName.unflattenFromString(call.accountComponentName) ?: continue
            val phoneAccountHandle = PhoneAccountHandle(componentName, call.accountId)
            val phoneAccount = runCatching { telecomManager.getPhoneAccount(phoneAccountHandle) }.getOrNull() ?: continue
            if (phoneAccount.hasCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)) {
                Log.i(TAG, "ignoring self-managed call")
                iterator.remove()
            }
        }
    }

    private fun getNotificationForCall(call: NewCall): Notification {
        val contactInfo = callLogNotificationsQueryHelper.getContactInfo(call.number, call.numberPresentation, call.countryIso)

        // Create a public viewable version of the notification, suitable for display when sensitive
        // notification content is hidden.
        val titleResId = R.string.notification_missedCallTitle
        val publicBuilder = createNotificationBuilder(call).setContentTitle(context.getText(titleResId))

        val builder = createNotificationBuilder(call)
        val expandedText: CharSequence? = if (TextUtils.equals(contactInfo.name, contactInfo.formattedNumber) ||
            TextUtils.equals(contactInfo.name, contactInfo.number)
        ) {
            PhoneNumberUtils.createTtsSpannable(
                BidiFormatter.getInstance().unicodeWrap(contactInfo.name, TextDirectionHeuristics.LTR)
            )
        } else {
            contactInfo.name
        }

        val loader = ContactPhotoLoader(context, contactInfo)
        val photoIcon = loader.loadPhotoIcon()
        if (photoIcon != null) {
            builder.setLargeIcon(photoIcon)
        }
        // Create the notification suitable for display when sensitive information is showing.
        builder
            .setContentTitle(context.getText(titleResId))
            .setContentText(expandedText)
            // Include a public version of the notification to be shown when the missed call
            // notification is shown on the user's lock screen and they have chosen to hide
            // sensitive notification information.
            .setPublicVersion(publicBuilder.build())

        // Add additional actions when the user isn't locked
        if (UserManagerCompat.isUserUnlocked(context)) {
            if (!TextUtils.isEmpty(call.number) &&
                !TextUtils.equals(call.number, context.getString(R.string.handle_restricted))
            ) {
                builder.addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(context, android.R.drawable.sym_action_call),
                        context.getString(R.string.notification_missedCall_call_back),
                        createCallBackPendingIntent(call.number!!, call.callsUri)
                    ).build()
                )

                if (!CallLogNotificationsQueryHelper.isUriNumber(call.number)) {
                    builder.addAction(
                        Notification.Action.Builder(
                            Icon.createWithResource(context, android.R.drawable.sym_action_chat),
                            context.getString(R.string.notification_missedCall_message),
                            createSendSmsFromNotificationPendingIntent(call.number, call.callsUri)
                        ).build()
                    )
                }
            }
        }

        val notification = builder.build()
        configureLedOnNotification(notification)
        return notification
    }

    // The model's ThemeComponent colorPrimary is Material You's accent of the phone, system_accent1_600 (Material 3's
    // light primary).
    @Suppress("DEPRECATION")
    private fun createNotificationBuilder(): Notification.Builder =
        Notification.Builder(context, NotificationChannelManager.MISSED_CALL)
            .setGroup(MissedCallConstants.GROUP_KEY)
            .setSmallIcon(android.R.drawable.stat_notify_missed_call)
            .setColor(context.getColor(android.R.color.system_accent1_600))
            .setCategory(Notification.CATEGORY_MISSED_CALL)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setDefaults(Notification.DEFAULT_VIBRATE)

    private fun createNotificationBuilder(call: NewCall): Notification.Builder =
        createNotificationBuilder()
            .setWhen(call.dateMs)
            .setDeleteIntent(CallActionReceiver.createCancelSingleMissedCallPendingIntent(context, call.callsUri))
            .setContentIntent(createCallLogPendingIntent(call.callsUri))
            .setChannelId(NotificationChannelManager.MISSED_CALL)

    /** Trigger an intent to make a call from a missed call number. PreCall's intent is the app's Dialing.call. */
    @WorkerThread
    fun callBackFromMissedCall(number: String?, callUri: Uri?) {
        CallLogNotificationsQueryHelper.markSingleMissedCallInCallLogAsRead(context, callUri)
        MissedCallNotificationCanceller.cancelSingle(context, callUri)
        if (number != null) Dialing.call(context, number)
    }

    /**
     * Trigger an intent to send an sms from a missed call number. Called by CallLogNotificationsActivity on the main
     * thread: the messaging app opens from the activity at once, the call log's write and the cancel follow on the
     * executor (an activity start from a background thread after the activity finished would be refused by Android).
     */
    fun sendSmsFromMissedCall(activity: Context, number: String?, callUri: Uri?) {
        startActivityWithErrorToast(activity, getSendSmsIntent(number).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        DialerExecutor.executeSerial(null) {
            CallLogNotificationsQueryHelper.markSingleMissedCallInCallLogAsRead(context, callUri)
            MissedCallNotificationCanceller.cancelSingle(context, callUri)
        }
    }

    /**
     * Creates a new pending intent that sends the user to the call log.
     *
     * @param callUri Uri of the call to jump to. May be null
     */
    private fun createCallLogPendingIntent(callUri: Uri? = null): PendingIntent {
        val contentIntent = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        // TODO (a bug): scroll to call
        contentIntent.setDataAndType(callUri, Calls.CONTENT_TYPE)
        return PendingIntent.getActivity(context, 0, contentIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun createCallBackPendingIntent(number: String, callUri: Uri): PendingIntent {
        val intent = Intent(context, CallActionReceiver::class.java)
        intent.setAction(CallActionReceiver.ACTION_CALL_BACK_FROM_MISSED_CALL_NOTIFICATION)
        intent.putExtra(MissedCallReceiver.EXTRA_NOTIFICATION_PHONE_NUMBER, number)
        intent.setData(callUri)
        // Use FLAG_UPDATE_CURRENT to make sure any previous pending intent is updated with the new
        // extra.
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun createSendSmsFromNotificationPendingIntent(number: String, callUri: Uri): PendingIntent {
        val intent = Intent(context, CallLogNotificationsActivity::class.java)
        intent.setAction(CallLogNotificationsActivity.ACTION_SEND_SMS_FROM_MISSED_CALL_NOTIFICATION)
        intent.putExtra(CallLogNotificationsActivity.EXTRA_MISSED_CALL_NUMBER, number)
        intent.setData(callUri)
        // Use FLAG_UPDATE_CURRENT to make sure any previous pending intent is updated with the new
        // extra.
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Configures a notification to emit the blinky notification light. */
    @Suppress("DEPRECATION")
    private fun configureLedOnNotification(notification: Notification) {
        notification.flags = notification.flags or Notification.FLAG_SHOW_LIGHTS
        notification.defaults = notification.defaults or Notification.DEFAULT_LIGHTS
    }

    companion object {
        private const val TAG = "MissedCallNotifier"

        fun getInstance(context: Context): MissedCallNotifier =
            MissedCallNotifier(context, CallLogNotificationsQueryHelper.getInstance(context))

        private fun getNotificationTagForCall(call: NewCall): String =
            MissedCallNotificationTags.getNotificationTagForCallUri(call.callsUri)

        // IntentUtil's getSendSmsIntent: smsto: and the number.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/MissedCallNotifier.java#sendSmsFromMissedCall
        private fun getSendSmsIntent(number: String?): Intent =
            Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number.orEmpty(), null))

        // DialerUtils' startActivityWithErrorToast. not ported: its toast (no app answers smsto: only on a phone without
        // a messaging app; the notice's text is the user's way back to the number).
        private fun startActivityWithErrorToast(context: Context, intent: Intent) {
            try {
                context.startActivity(intent)
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "no activity for the action")
            }
        }
    }
}

/**
 * Class to create the appropriate contact icon from a ContactInfo: LineageOS Dialer's ContactPhotoLoader, the photo
 * as a circle. Only a photo Android's contacts provider gives back is opened (re-encoded by it, as every contact photo
 * the app shows), decoded at the size of the notice's large icon (ContactAvatar's sampling).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/contactinfo/ContactPhotoLoader.java#loadPhotoIcon
 * not ported: getIcon's createLetterTileDrawable (without a photo no large icon: the shade shows the missed call icon;
 * the app's LetterTileDrawable is the launcher shortcuts' rectangle)
 */
internal class ContactPhotoLoader(private val context: Context, private val contactInfo: ContactInfo) {

    /** Create a contact photo icon bitmap appropriate for the ContactInfo. Null without a photo. */
    @WorkerThread
    fun loadPhotoIcon(): Bitmap? {
        // contact_photo_size: Android's large icon of a notification.
        val photoSize = context.resources.getDimensionPixelSize(android.R.dimen.notification_large_icon_width)
        val drawable = createPhotoIconDrawable(photoSize) ?: return null
        return drawableToBitmap(drawable, photoSize, photoSize)
    }

    /** A [Drawable] of circular photo icon if the photo can be loaded, null otherwise. */
    private fun createPhotoIconDrawable(photoSize: Int): Drawable? {
        val photoUri = contactInfo.photoUri ?: return null
        if (photoUri.scheme != "content" || photoUri.authority != ContactsContract.AUTHORITY) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(photoUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= photoSize && bounds.outHeight / (sample * 2) >= photoSize) sample *= 2
            val input = context.contentResolver.openInputStream(photoUri)
            if (input == null) {
                Log.w("ContactPhotoLoader", "createPhotoIconDrawable: InputStream is null")
                return null
            }
            val bitmap = input.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            if (bitmap == null) {
                Log.w("ContactPhotoLoader", "createPhotoIconDrawable: Bitmap is null")
                return null
            }
            val drawable = RoundedBitmapDrawableFactory.create(context.resources, bitmap)
            drawable.setAntiAlias(true)
            drawable.isCircular = true
            drawable
        } catch (e: Exception) {
            Log.e("ContactPhotoLoader", "createPhotoIconDrawable failed")
            null
        }
    }

    private companion object {
        fun drawableToBitmap(drawable: Drawable, width: Int, height: Int): Bitmap {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            return bitmap
        }
    }
}

/**
 * Constants related to missed call notifications.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/notification/missedcalls/MissedCallConstants.java#MissedCallConstants
 */
object MissedCallConstants {
    /** Prefix used to generate a unique tag for each missed call notification. */
    const val NOTIFICATION_TAG_PREFIX = "MissedCall_"

    /** Common ID for all missed call notifications. */
    const val NOTIFICATION_ID = 1

    /** Tag for the group summary notification. */
    const val GROUP_SUMMARY_NOTIFICATION_TAG = "GroupSummary_MissedCall"

    /** Key used to associate all missed call notifications and the summary as belonging to a single group. */
    const val GROUP_KEY = "MissedCallGroup"
}

/**
 * Static methods related to missed call notification tags.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/notification/missedcalls/MissedCallNotificationTags.java#getNotificationTagForCallUri
 */
object MissedCallNotificationTags {
    /** Gets the notification tag for a single call. */
    fun getNotificationTagForCallUri(callUri: Uri): String = MissedCallConstants.NOTIFICATION_TAG_PREFIX + callUri
}

/**
 * Cancels missed calls notifications.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/notification/missedcalls/MissedCallNotificationCanceller.java#cancelSingle
 */
object MissedCallNotificationCanceller {

    /**
     * Cancels all missed call notifications: NotificationManagerUtils.cancelAllInGroup.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/notification/NotificationManagerUtils.java#cancelAllInGroup
     */
    fun cancelAll(context: Context) {
        cancelAllInGroup(context, MissedCallConstants.GROUP_KEY)
    }

    /** Cancels a missed call notification for a single call. */
    fun cancelSingle(context: Context, callUri: Uri?) {
        if (callUri == null) {
            Log.e("MissedCallNotification", "unable to cancel notification, uri is null")
            return
        }
        // This will also dismiss the group summary if there are no more missed call notifications.
        DialerNotificationManager.cancel(
            context,
            MissedCallNotificationTags.getNotificationTagForCallUri(callUri),
            MissedCallConstants.NOTIFICATION_ID
        )
    }

    private fun cancelAllInGroup(context: Context, groupKey: String) {
        require(!TextUtils.isEmpty(groupKey))

        val notificationManager = context.getSystemService(NotificationManager::class.java)
        for (notification in notificationManager.activeNotifications) {
            if (TextUtils.equals(groupKey, notification.notification.group)) {
                notificationManager.cancel(notification.tag, notification.id)
            }
        }
    }
}

/**
 * Wrapper around the notification manager APIs. The wrapper ensures that channels are set and that notifications are
 * limited to 8 per group (NotificationThrottler).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/notification/DialerNotificationManager.java#notify
 * not ported: notify and cancel without a tag (the model's only throw), cancelAll by prefix (nothing here asks it)
 */
internal object DialerNotificationManager {

    private val throttledNotificationSet: MutableSet<StatusBarNotification> = HashSet()

    fun notify(context: Context, tag: String, id: Int, notification: Notification) {
        require(!TextUtils.isEmpty(tag))
        require(!TextUtils.isEmpty(notification.channelId))

        getNotificationManager(context).notify(tag, id, notification)
        throttledNotificationSet.addAll(NotificationThrottler.throttle(context, notification))
    }

    fun cancel(context: Context, tag: String, id: Int) {
        require(!TextUtils.isEmpty(tag))

        val notificationManager = getNotificationManager(context)
        val notifications = notificationManager.activeNotifications

        val groupKey = findGroupKey(notifications, tag, id)
        if (!TextUtils.isEmpty(groupKey)) {
            val groupSummaryAndCount = getGroupSummaryAndCount(notifications, groupKey!!)
            val groupSummary = groupSummaryAndCount.first
            if (groupSummary != null && groupSummaryAndCount.second <= 1) {
                Log.i("DialerNotificationManager", "last notification in group removed, also removing group summary")
                notificationManager.cancel(groupSummary.tag, groupSummary.id)
            }
        }

        notificationManager.cancel(tag, id)
    }

    fun getActiveNotifications(context: Context): Array<StatusBarNotification> = getNotificationManager(context).activeNotifications

    private fun findGroupKey(notifications: Array<StatusBarNotification>, tag: String, id: Int): String? {
        for (notification in notifications) {
            if (TextUtils.equals(tag, notification.tag) && id == notification.id) {
                return notification.notification.group
            }
        }
        return null
    }

    private fun getGroupSummaryAndCount(notifications: Array<StatusBarNotification>, groupKey: String): Pair<StatusBarNotification?, Int> {
        var groupSummaryNotification: StatusBarNotification? = null
        var groupCount = 0
        for (notification in notifications) {
            if (TextUtils.equals(groupKey, notification.notification.group)) {
                if ((notification.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) {
                    groupSummaryNotification = notification
                } else {
                    groupCount++
                }
            }
        }
        return Pair(groupSummaryNotification, groupCount)
    }

    private fun getNotificationManager(context: Context): NotificationManager =
        context.getSystemService(NotificationManager::class.java)

    fun getThrottledNotificationSet(): Set<StatusBarNotification> = throttledNotificationSet
}

/**
 * Utility to ensure that only a certain number of notifications are shown for a particular notification type. Once
 * the limit is reached, older notifications are cancelled.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/notification/NotificationThrottler.java#throttle
 */
internal object NotificationThrottler {
    /**
     * For gropued bundled notifications, the system UI will only display the last 8. For grouped unbundled
     * notifications, the system displays all notifications until a global maximum of 50 is reached.
     */
    private const val MAX_NOTIFICATIONS_PER_TAG = 8

    private const val HIGH_GLOBAL_NOTIFICATION_COUNT = 45

    private var didLogHighGlobalNotificationCountReached = false

    /**
     * For all the active notifications in the same group as the provided notification, cancel the earliest ones until
     * the left ones is under limit.
     *
     * @return a set of cancelled notification
     */
    fun throttle(context: Context, notification: Notification): Set<StatusBarNotification> {
        val throttledNotificationSet = HashSet<StatusBarNotification>()

        // No limiting for non-grouped notifications.
        val groupKey = notification.group
        if (TextUtils.isEmpty(groupKey)) {
            return throttledNotificationSet
        }

        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val activeNotifications = notificationManager.activeNotifications
        if (activeNotifications.size > HIGH_GLOBAL_NOTIFICATION_COUNT && !didLogHighGlobalNotificationCountReached) {
            Log.i("NotificationThrottler", "app has ${activeNotifications.size} notifications, system may suppress future notifications")
            didLogHighGlobalNotificationCountReached = true
        }

        // Count the number of notificatons for this group (excluding the summary).
        var count = 0
        for (currentNotification in activeNotifications) {
            if (isNotificationInGroup(currentNotification, groupKey)) {
                count++
            }
        }

        if (count > MAX_NOTIFICATIONS_PER_TAG) {
            Log.i("NotificationThrottler", "group is over limit, count: $count, limit: $MAX_NOTIFICATIONS_PER_TAG")
            val notifications = getSortedMatchingNotifications(context, groupKey)
            for (i in 0 until (count - MAX_NOTIFICATIONS_PER_TAG)) {
                notificationManager.cancel(notifications[i].tag, notifications[i].id)
                throttledNotificationSet.add(notifications[i])
            }
        }
        return throttledNotificationSet
    }

    private fun getSortedMatchingNotifications(context: Context, groupKey: String): List<StatusBarNotification> {
        val notifications = ArrayList<StatusBarNotification>()
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        for (notification in notificationManager.activeNotifications) {
            if (isNotificationInGroup(notification, groupKey)) {
                notifications.add(notification)
            }
        }
        notifications.sortBy { it.postTime }
        return notifications
    }

    private fun isNotificationInGroup(notification: StatusBarNotification, groupKey: String): Boolean {
        // Don't include group summaries.
        if ((notification.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) {
            return false
        }

        return TextUtils.equals(groupKey, notification.notification.group)
    }
}

/**
 * Creates the missed call channel: LineageOS Dialer's NotificationChannelManager, its createMissedCallChannel and the
 * part of initChannels that deletes a channel no longer used. A channel's settings cannot change once created, so the
 * app's former channel "missed_calls" (silent, no vibration) is deleted and the model's id takes its place.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/notification/NotificationChannelManager.java#createMissedCallChannel
 * not ported: createIncomingCallChannel, createOngoingCallChannel (CallNotifier's own channels)
 * not ported: createDefaultChannel, getVoicemailChannelId (no other notice of the model's here)
 */
internal object NotificationChannelManager {

    /** NotificationChannelId.MISSED_CALL. */
    const val MISSED_CALL = "phone_missed_call"

    /** The app's channel before the model's. */
    private const val FORMER_MISSED_CALL = "missed_calls"

    fun initChannels(context: Context) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        // Delete any old channels that we don't use any more.
        if (notificationManager.getNotificationChannel(FORMER_MISSED_CALL) != null) {
            notificationManager.deleteNotificationChannel(FORMER_MISSED_CALL)
        }
        if (notificationManager.getNotificationChannel(MISSED_CALL) == null) {
            createMissedCallChannel(context)
        }
    }

    private fun createMissedCallChannel(context: Context) {
        val channel = NotificationChannel(
            MISSED_CALL,
            context.getText(R.string.notification_channel_missed_call),
            NotificationManager.IMPORTANCE_DEFAULT
        )
        channel.setShowBadge(true)
        channel.enableLights(true)
        channel.enableVibration(true)
        channel.setSound(null, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}
