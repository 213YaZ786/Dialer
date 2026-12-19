package com.yaz.dialer.core.call

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.PersistableBundle
import android.provider.Settings
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.CarrierConfigManager
import android.telephony.TelephonyManager
import android.text.TextUtils
import androidx.core.content.ContextCompat
import com.yaz.dialer.R
import com.yaz.dialer.core.dial.Numbers

/**
 * Shows a notification in the status bar for legacy voicemail. LineageOS Dialer (Apache-2.0, The Android Open Source
 * Project, The LineageOS Project):
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/LegacyVoicemailNotifier.java#showNotification
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/LegacyVoicemailNotifier.java#createNotification
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/LegacyVoicemailNotifier.java#getNotificationText
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/LegacyVoicemailNotifier.java#cancelNotification
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/LegacyVoicemailNotifier.java#getNotificationTag
 * The model's ThemeComponent colorPrimary is system_accent1_600, as MissedCallNotifier; PhoneNumberHelper.formatNumber
 * with GeoUtil.getCurrentCountryIso is the app's Numbers.format; TelecomUtil.getCallCapablePhoneAccounts nothing
 * without READ_PHONE_STATE, as the model's.
 * not ported: LogUtil lines (no number logged)
 */
object LegacyVoicemailNotifier {
    private const val NOTIFICATION_TAG_PREFIX = "LegacyVoicemail_"
    private const val NOTIFICATION_TAG = "LegacyVoicemail"
    private const val NOTIFICATION_ID = 1

    /**
     * Replicates how packages/services/Telephony/NotificationMgr.java handles legacy voicemail notification. The
     * notification will not be stackable because no information is available for individual voicemails.
     */
    fun showNotification(
        context: Context,
        handle: PhoneAccountHandle,
        count: Int,
        voicemailNumber: String?,
        callVoicemailIntent: PendingIntent?,
        voicemailSettingsIntent: PendingIntent?,
        isRefresh: Boolean
    ) {
        val pinnedTelephonyManager =
            context.getSystemService(TelephonyManager::class.java).createForPhoneAccountHandle(handle)
                ?: return // invalid PhoneAccountHandle

        val notification = createNotification(
            context,
            pinnedTelephonyManager,
            handle,
            count,
            voicemailNumber,
            callVoicemailIntent,
            voicemailSettingsIntent,
            isRefresh
        )
        DialerNotificationManager.notify(context, getNotificationTag(context, handle), NOTIFICATION_ID, notification)
    }

    @Suppress("DEPRECATION")
    private fun createNotification(
        context: Context,
        pinnedTelephonyManager: TelephonyManager,
        handle: PhoneAccountHandle,
        count: Int,
        voicemailNumber: String?,
        callVoicemailIntent: PendingIntent?,
        voicemailSettingsIntent: PendingIntent?,
        isRefresh: Boolean
    ): Notification {
        val notificationTitle =
            context.resources.getQuantityString(R.plurals.notification_voicemail_title, count, count)
        // getCarrierConfig asks READ_PHONE_STATE: without it, read as the model's null config.
        val config: PersistableBundle? = runCatching {
            try {
                pinnedTelephonyManager.carrierConfig
            } catch (e: SecurityException) {
                null
            }
        }.getOrNull()
        val isOngoing = if (config == null) {
            false
        } else {
            config.getBoolean(CarrierConfigManager.KEY_VOICEMAIL_NOTIFICATION_PERSISTENT_BOOL)
        }
        val contentText: String
        val contentIntent: PendingIntent?
        if (!TextUtils.isEmpty(voicemailNumber) && callVoicemailIntent != null) {
            contentText = getNotificationText(context, handle, voicemailNumber!!)
            contentIntent = callVoicemailIntent
        } else {
            contentText = context.getString(R.string.notification_voicemail_no_vm_number)
            contentIntent = voicemailSettingsIntent
        }

        val builder = Notification.Builder(context, VoicemailChannelUtils.getVoicemailChannelId(context, handle))
            .setSmallIcon(android.R.drawable.stat_notify_voicemail)
            .setColor(context.getColor(android.R.color.system_accent1_600))
            .setWhen(System.currentTimeMillis())
            .setContentTitle(notificationTitle)
            .setContentText(contentText)
            .setContentIntent(contentIntent)
            .setSound(pinnedTelephonyManager.getVoicemailRingtoneUri(handle))
            .setOngoing(isOngoing)
            .setOnlyAlertOnce(isRefresh)
            .setDeleteIntent(CallActionReceiver.createLegacyVoicemailDismissedPendingIntent(context, handle))

        if (pinnedTelephonyManager.isVoicemailVibrationEnabled(handle)) {
            builder.setDefaults(Notification.DEFAULT_VIBRATE)
        }

        return builder.build()
    }

    private fun getNotificationText(context: Context, handle: PhoneAccountHandle, voicemailNumber: String): String {
        if (getCallCapablePhoneAccounts(context).size > 1) {
            val telecomManager = context.getSystemService(TelecomManager::class.java)
            val phoneAccount = telecomManager.getPhoneAccount(handle)
            if (phoneAccount != null) {
                return phoneAccount.shortDescription.toString()
            }
        }
        return String.format(
            context.getString(R.string.notification_voicemail_text_format),
            Numbers.format(context, voicemailNumber)
        )
    }

    fun cancelNotification(context: Context, phoneAccountHandle: PhoneAccountHandle) {
        if ("null" == phoneAccountHandle.id) {
            // while PhoneAccountHandle itself will never be null, telephony may still construct a "null" handle if the
            // SIM is no longer available. Usually both SIM will be removed at the sames time, so just clear all
            // notifications.
            cancelAll(context, NOTIFICATION_TAG)
        } else {
            DialerNotificationManager.cancel(context, getNotificationTag(context, phoneAccountHandle), NOTIFICATION_ID)
        }
    }

    private fun getNotificationTag(context: Context, phoneAccountHandle: PhoneAccountHandle): String {
        if (context.getSystemService(TelephonyManager::class.java).activeModemCount <= 1) {
            return NOTIFICATION_TAG
        }

        return NOTIFICATION_TAG_PREFIX + phoneAccountHandle.id
    }

    // DialerNotificationManager#cancelAll, which MissedCalls' port left out.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/notification/DialerNotificationManager.java#cancelAll
    private fun cancelAll(context: Context, prefix: String) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val notifications = notificationManager.activeNotifications
        for (notification in notifications) {
            if (notification.tag != null && notification.tag.startsWith(prefix)) {
                notificationManager.cancel(notification.tag, notification.id)
            }
        }
    }

    // TelecomUtil#getCallCapablePhoneAccounts
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomUtil.java#getCallCapablePhoneAccounts
    internal fun getCallCapablePhoneAccounts(context: Context): List<PhoneAccountHandle> {
        if (hasReadPhoneStatePermissions(context)) {
            try {
                return context.getSystemService(TelecomManager::class.java).callCapablePhoneAccounts ?: ArrayList()
            } catch (e: SecurityException) {
                return ArrayList()
            }
        }
        return ArrayList()
    }

    internal fun hasReadPhoneStatePermissions(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
}

/**
 * Utilities for working with voicemail channels: NotificationChannelManager#getVoicemailChannelId hands the handle to
 * VoicemailChannelUtils#getChannelId. One "Voicemails" channel on a single SIM device, one per SIM account otherwise,
 * each with the SIM's voicemail ringtone and vibration; the default channel when the account is not a SIM.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/notification/NotificationChannelManager.java#getVoicemailChannelId
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/notification/NotificationChannelManager.java#createDefaultChannel
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/notification/VoicemailChannelUtils.java#getChannelId
 * The model creates every channel at the app's start (initChannels); here a channel is created the first time it is
 * asked, as the model's multi-SIM branch already does (doesChannelExist): nothing runs at the app's start for it.
 * not ported: initChannels, getAllDesiredChannelIds, getAllExistingChannelIds (the start-up creation, replaced by the
 * creation when first asked)
 * not ported: createIncomingCallChannel, createOngoingCallChannel (CallNotifier's own channels), createMissedCallChannel
 * (MissedCalls' NotificationChannelManager)
 * not ported: getAllChannelIds, createAllChannels, getAllEligableAccounts (the start-up creation of initChannels)
 */
internal object VoicemailChannelUtils {
    private const val GLOBAL_VOICEMAIL_CHANNEL_ID = "phone_voicemail"
    private const val PER_ACCOUNT_VOICEMAIL_CHANNEL_ID_PREFIX = "phone_voicemail_account_"

    /** NotificationChannelId.DEFAULT. */
    private const val DEFAULT = "phone_default"

    // NotificationChannelManager#getVoicemailChannelId
    fun getVoicemailChannelId(context: Context, handle: PhoneAccountHandle?): String = getChannelId(context, handle)

    fun getChannelId(context: Context, handle: PhoneAccountHandle?): String {
        // Most devices we deal with have a single SIM slot. No need to distinguish between phone accounts.
        if (isSingleSimDevice(context)) {
            if (!doesChannelExist(context, GLOBAL_VOICEMAIL_CHANNEL_ID)) {
                createGlobalVoicemailChannel(context)
            }
            return GLOBAL_VOICEMAIL_CHANNEL_ID
        }

        // We can get a null phone account at random points (modem reboot, etc...). Gracefully degrade by using the
        // default channel.
        if (handle == null) {
            return defaultChannelId(context)
        }

        // Voicemail notifications should always be associated with a SIM based phone account.
        if (!isChannelAllowedForAccount(context, handle)) {
            return defaultChannelId(context)
        }

        // Now we're in the multi-SIM case.
        val channelId = getChannelIdForAccount(handle)
        if (!doesChannelExist(context, channelId)) {
            // voicemail channel not found for phone account (possible SIM swap?), creating a new one
            createVoicemailChannelForAccount(context, handle)
        }
        return channelId
    }

    private fun defaultChannelId(context: Context): String {
        if (!doesChannelExist(context, DEFAULT)) {
            createDefaultChannel(context)
        }
        return DEFAULT
    }

    private fun doesChannelExist(context: Context, channelId: String): Boolean =
        context.getSystemService(NotificationManager::class.java).getNotificationChannel(channelId) != null

    private fun getChannelIdForAccount(handle: PhoneAccountHandle): String =
        PER_ACCOUNT_VOICEMAIL_CHANNEL_ID_PREFIX + ":" + handle.id

    /**
     * Creates a voicemail channel but doesn't associate it with a SIM. For devices with only one SIM slot this is
     * ideal because there won't be duplication in the settings UI.
     */
    private fun createGlobalVoicemailChannel(context: Context) {
        val channel = newChannel(context, GLOBAL_VOICEMAIL_CHANNEL_ID, null)
        migrateGlobalVoicemailSoundSettings(context, channel)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    @Suppress("MissingPermission") // checked with hasReadPhoneStatePermissions
    private fun migrateGlobalVoicemailSoundSettings(context: Context, channel: NotificationChannel) {
        if (!LegacyVoicemailNotifier.hasReadPhoneStatePermissions(context)) {
            // missing phone permission, not migrating sound settings
            return
        }
        val telecomManager = context.getSystemService(TelecomManager::class.java)
        val handle = telecomManager.getDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL)
            ?: return // phone account is null, not migrating sound settings
        if (!isChannelAllowedForAccount(context, handle)) {
            // phone account is not eligable, not migrating sound settings
            return
        }
        migrateVoicemailSoundSettings(context, channel, handle)
    }

    private fun createVoicemailChannelForAccount(context: Context, handle: PhoneAccountHandle) {
        val phoneAccount = context.getSystemService(TelecomManager::class.java).getPhoneAccount(handle) ?: return
        val channel = newChannel(context, getChannelIdForAccount(handle), phoneAccount.label)
        migrateVoicemailSoundSettings(context, channel, handle)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun migrateVoicemailSoundSettings(context: Context, channel: NotificationChannel, handle: PhoneAccountHandle) {
        val telephonyManager = context.getSystemService(TelephonyManager::class.java)
        channel.enableVibration(telephonyManager.isVoicemailVibrationEnabled(handle))
        channel.setSound(
            telephonyManager.getVoicemailRingtoneUri(handle),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build()
        )
    }

    private fun isChannelAllowedForAccount(context: Context, handle: PhoneAccountHandle): Boolean {
        val phoneAccount = context.getSystemService(TelecomManager::class.java).getPhoneAccount(handle) ?: return false
        if (!phoneAccount.hasCapabilities(PhoneAccount.CAPABILITY_SIM_SUBSCRIPTION)) {
            return false
        }
        return true
    }

    private fun newChannel(context: Context, channelId: String, nameSuffix: CharSequence?): NotificationChannel {
        var name: CharSequence = context.getText(R.string.notification_channel_voicemail)
        if (!TextUtils.isEmpty(nameSuffix)) {
            name = TextUtils.concat(name, ": ", nameSuffix)
        }

        val channel = NotificationChannel(channelId, name, NotificationManager.IMPORTANCE_DEFAULT)
        channel.setShowBadge(true)
        channel.enableLights(true)
        channel.enableVibration(true)
        channel.setSound(
            Settings.System.DEFAULT_NOTIFICATION_URI,
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build()
        )
        return channel
    }

    private fun isSingleSimDevice(context: Context): Boolean {
        if (!LegacyVoicemailNotifier.hasReadPhoneStatePermissions(context)) {
            return true
        }
        return context.getSystemService(TelephonyManager::class.java).activeModemCount <= 1
    }

    // NotificationChannelManager#createDefaultChannel
    private fun createDefaultChannel(context: Context) {
        val channel = NotificationChannel(
            DEFAULT,
            context.getText(R.string.notification_channel_misc),
            NotificationManager.IMPORTANCE_DEFAULT
        )
        channel.setShowBadge(false)
        channel.enableLights(true)
        channel.enableVibration(true)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}
