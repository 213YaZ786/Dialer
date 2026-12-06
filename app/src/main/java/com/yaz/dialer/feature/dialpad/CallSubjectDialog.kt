package com.yaz.dialer.feature.dialpad

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.text.InputFilter
import android.text.SpannedString
import android.text.TextUtils
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.os.BundleCompat
import com.yaz.dialer.ui.component.BoldButton
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.ZoneAlertDialog
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.rememberHaptics
import java.nio.charset.Charset

/**
 * Implements a dialog which prompts for a call subject for an outgoing call. The dialog includes a pop up list of
 * historical call subjects. LineageOS Dialer's CallSubjectDialog (Apache-2.0, The Android Open Source Project), its
 * activity a dialog of the app: the arguments its start functions put in the activity's intent are the Bundle they
 * return here, which the dialpad shows the dialog with (CallSubjectDialog below), as onMenuItemClick starts it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/dialog/CallSubjectDialog.java#CallSubjectDialog
 * LetterTileDrawable's TYPE_DEFAULT (TYPE_PERSON), the contact type start(activity, number) passes:
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/lettertile/LetterTileDrawable.java#L62-L74
 * not ported: onCreate (the composable CallSubjectDialog below), TextWatcher, beforeTextChanged, onTextChanged, afterTextChanged (mTextWatcher's: the counter is read again at each change of the text, the other two are no-ops)
 */
internal object CallSubjectDialog {

    const val PREF_KEY_SUBJECT_HISTORY_COUNT = "subject_history_count"
    const val PREF_KEY_SUBJECT_HISTORY_ITEM = "subject_history_item"

    /** Activity intent argument bundle keys: */
    const val ARG_PHOTO_ID = "PHOTO_ID"
    const val ARG_PHOTO_URI = "PHOTO_URI"
    const val ARG_CONTACT_URI = "CONTACT_URI"
    const val ARG_NAME_OR_NUMBER = "NAME_OR_NUMBER"
    const val ARG_NUMBER = "NUMBER"
    const val ARG_DISPLAY_NUMBER = "DISPLAY_NUMBER"
    const val ARG_NUMBER_LABEL = "NUMBER_LABEL"
    const val ARG_PHONE_ACCOUNT_HANDLE = "PHONE_ACCOUNT_HANDLE"
    const val ARG_CONTACT_TYPE = "CONTACT_TYPE"
    const val CALL_SUBJECT_LIMIT = 16
    const val CALL_SUBJECT_HISTORY_SIZE = 5
    const val TYPE_DEFAULT = 1

    /**
     * Show the call subject dialog given a phone number to dial (e.g. from the dialpad).
     *
     * @param number The number to dial.
     */
    fun start(number: String): Bundle =
        start(
            -1 /* photoId */,
            null /* photoUri */,
            null /* contactUri */,
            number /* nameOrNumber */,
            number /* number */,
            null /* displayNumber */,
            null /* numberLabel */,
            TYPE_DEFAULT,
            null /* phoneAccountHandle */
        )

    /**
     * Creates a call subject dialog.
     *
     * @param photoId The photo ID (used to populate contact photo).
     * @param contactUri The Contact URI (used so quick contact can be invoked from contact photo).
     * @param nameOrNumber The name or number of the callee.
     * @param number The raw number to dial.
     * @param displayNumber The number to dial, formatted for display.
     * @param numberLabel The label for the number (if from a contact).
     * @param contactType The contact type according to ContactPhotoManager.
     * @param phoneAccountHandle The phone account handle.
     */
    fun start(
        photoId: Long,
        photoUri: Uri?,
        contactUri: Uri?,
        nameOrNumber: String?,
        number: String?,
        displayNumber: String?,
        numberLabel: String?,
        contactType: Int,
        phoneAccountHandle: PhoneAccountHandle?
    ): Bundle {
        val arguments = Bundle()
        arguments.putLong(ARG_PHOTO_ID, photoId)
        arguments.putParcelable(ARG_PHOTO_URI, photoUri)
        arguments.putParcelable(ARG_CONTACT_URI, contactUri)
        arguments.putString(ARG_NAME_OR_NUMBER, nameOrNumber)
        arguments.putString(ARG_NUMBER, number)
        arguments.putString(ARG_DISPLAY_NUMBER, displayNumber)
        arguments.putString(ARG_NUMBER_LABEL, numberLabel)
        arguments.putInt(ARG_CONTACT_TYPE, contactType)
        arguments.putParcelable(ARG_PHONE_ACCOUNT_HANDLE, phoneAccountHandle)
        return start(arguments)
    }

    /**
     * Shows the call subject dialog given a Bundle containing all the arguments required to display the dialog (e.g.
     * from Quick Contacts): the intent's extras, a copy of the arguments.
     *
     * @param arguments The arguments bundle.
     */
    fun start(arguments: Bundle): Bundle {
        val intent = Bundle()
        intent.putAll(arguments)
        return intent
    }

    /**
     * Loads the subject history from shared preferences.
     *
     * @param prefs Shared preferences.
     * @return List of subject history strings.
     */
    fun loadSubjectHistory(prefs: SharedPreferences): MutableList<String> {
        val historySize = prefs.getInt(PREF_KEY_SUBJECT_HISTORY_COUNT, 0)
        val subjects = ArrayList<String>(historySize)

        for (ix in 0 until historySize) {
            val historyItem = prefs.getString(PREF_KEY_SUBJECT_HISTORY_ITEM + ix, null)
            if (!TextUtils.isEmpty(historyItem)) {
                subjects.add(historyItem!!)
            }
        }

        return subjects
    }

    /**
     * Saves the subject history list to shared prefs, removing older items so that there are only
     * [CALL_SUBJECT_HISTORY_SIZE] items at most.
     *
     * @param history The history.
     */
    fun saveSubjectHistory(prefs: SharedPreferences, history: MutableList<String>) {
        // Remove oldest subject(s).
        while (history.size > CALL_SUBJECT_HISTORY_SIZE) {
            history.removeAt(0)
        }

        val editor = prefs.edit()
        var historyCount = 0
        for (subject in history) {
            if (!TextUtils.isEmpty(subject)) {
                editor.putString(PREF_KEY_SUBJECT_HISTORY_ITEM + historyCount, subject)
                historyCount++
            }
        }
        editor.putInt(PREF_KEY_SUBJECT_HISTORY_COUNT, historyCount)
        editor.apply()
    }

    /**
     * Updates the character limit display, coloring the text RED when the limit is reached or exceeded: the counter's
     * words (call_subject_limit, "%1$s / %2$s") and whether the limit is reached. If a message encoding is specified,
     * that counts bytes in the message.
     */
    fun updateCharacterLimit(subjectText: String, limit: Int, messageEncoding: Charset?): Pair<String, Boolean> {
        val length: Int =
            // If a message encoding is specified, use that to count bytes in the message.
            if (messageEncoding != null) {
                subjectText.toByteArray(messageEncoding).size
            } else {
                // No message encoding specified, so just count characters entered.
                subjectText.length
            }

        return "$length / $limit" to (length >= limit)
    }

    /**
     * Loads the message encoding and maximum message length from the phone account extras for the current phone
     * account: the limit, CALL_SUBJECT_LIMIT unless the account gives one, and the charset, none unless it gives a
     * valid one.
     */
    fun loadConfiguration(context: Context, phoneAccountHandle: PhoneAccountHandle?): Pair<Int, Charset?> {
        var limit = CALL_SUBJECT_LIMIT
        if (phoneAccountHandle == null) {
            return limit to null
        }

        val telecomManager = context.getSystemService(TelecomManager::class.java)
        val account: PhoneAccount = runCatching { telecomManager?.getPhoneAccount(phoneAccountHandle) }.getOrNull()
            ?: return limit to null

        val phoneAccountExtras: Bundle = account.extras ?: return limit to null

        // Get limit, if provided; otherwise default to existing value.
        limit = phoneAccountExtras.getInt(PhoneAccount.EXTRA_CALL_SUBJECT_MAX_LENGTH, limit)

        // Get charset; default to none (e.g. count characters 1:1).
        val charsetName = phoneAccountExtras.getString(PhoneAccount.EXTRA_CALL_SUBJECT_CHARACTER_ENCODING)

        val messageEncoding: Charset? = if (!TextUtils.isEmpty(charsetName)) {
            try {
                Charset.forName(charsetName)
            } catch (uce: IllegalArgumentException) {
                // Character set was invalid (unsupported, or a name no charset may have); fallback to none.
                null
            }
        } else {
            // No character set specified, so count characters 1:1.
            null
        }
        return limit to messageEncoding
    }

    /** Hide software keyboard for the given [View]. */
    fun hideSoftKeyboard(context: Context, view: View) {
        val imm = context.getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(view.windowToken, InputMethodManager.HIDE_NOT_ALWAYS)
    }
}

/**
 * The model's activity, its onCreate and its listeners, as the app's dialog that types (PrefixDialog: a
 * ZoneAlertDialog, its field a BasicTextField on a zone of Material's large corner taking the keyboard at once, as the
 * model's activity opens with the keyboard, stateVisible in its manifest): readArguments, loadConfiguration and
 * loadSubjectHistory once; the name or number as the title (updateContactInfo), the number with its label under it
 * when there is one; the subject field with its hint and its InputFilter.LengthFilter(limit), its text watcher keeping
 * the counter (updateCharacterLimit) in the error colour once the limit is reached; the history button shown only with
 * a history, which hides the keyboard and shows or hides the list of past subjects (showCallHistory), a subject picked
 * there filling the field and hiding the list, a tap in the field hiding it too; SEND & CALL placing the call with the
 * subject and the account (CallIntentBuilder's setPhoneAccountHandle and setCallSubject, through [placeCall]), then
 * the subject added to the history, saved, and the dialog finished; a tap outside finishing it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/dialog/CallSubjectDialog.java#onCreate
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contacts/resources/res/layout/dialog_call_subject.xml
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contacts/resources/res/layout/call_subject_history_list_item.xml
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contacts/resources/res/values/strings.xml#call_subject_hint
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/AndroidManifest.xml#L142-L146
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/settings/PrefixDialog.kt#PrefixDialog
 * not ported: PrefixDialog, ActionRow, rememberPrefixRegion (PrefixDialog's own: only its field's look comes over)
 * not ported: ContactPhotoManager, QuickContactBadge (updateContactInfo's photo: the dialpad passes no contact, the model hides it then)
 * not ported: Runnable, run, AnimatorListenerAdapter, onAnimationStart, onAnimationEnd, doOnPreDraw, mAnimationDuration (showCallHistory's animations: the list is inside the dialog, which Compose lays out again)
 * not ported: ArrayAdapter (the ListView's: a Column of the five subjects at most)
 */
@Composable
internal fun CallSubjectDialog(
    arguments: Bundle,
    finish: () -> Unit,
    placeCall: (number: String, phoneAccountHandle: PhoneAccountHandle?, callSubject: String) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val haptics = rememberHaptics()
    // onCreate's reads, once.
    val prefs = remember { getDefaultSharedPreferences(context) }
    val readArguments = remember(arguments) { readArguments(arguments) }
    val (limit, messageEncoding) = remember(readArguments) { CallSubjectDialog.loadConfiguration(context, readArguments.phoneAccountHandle) }
    val subjectHistory = remember { CallSubjectDialog.loadSubjectHistory(prefs) }

    var callSubjectView by rememberSaveable { mutableStateOf("") }
    // mSubjectList's visibility: GONE at first.
    var subjectListVisible by rememberSaveable { mutableStateOf(false) }

    /**
     * Hides or shows the call history list.
     *
     * @param show `true` if the call history should be shown, `false` otherwise.
     */
    fun showCallHistory(show: Boolean) {
        // Bail early if the visibility has not changed.
        if ((show && subjectListVisible) || (!show && !subjectListVisible)) {
            return
        }
        subjectListVisible = show
    }

    // Handles auto-hiding the call history when user clicks in the call subject field to give it focus.
    val callSubjectClickListener = remember { MutableInteractionSource() }
    LaunchedEffect(callSubjectClickListener) {
        callSubjectClickListener.interactions.collect { interaction ->
            if (interaction is PressInteraction.Release && subjectListVisible) {
                showCallHistory(false)
            }
        }
    }

    // Handles displaying the list of past call subjects.
    val historyOnClickListener = {
        CallSubjectDialog.hideSoftKeyboard(context, view)
        showCallHistory(!subjectListVisible)
    }

    // Handles starting a call with a call subject specified.
    val sendAndCallOnClickListener = {
        val subject = callSubjectView
        placeCall(readArguments.number.orEmpty(), readArguments.phoneAccountHandle, subject)

        subjectHistory.add(subject)
        CallSubjectDialog.saveSubjectHistory(prefs, subjectHistory)
        finish()
    }

    // Item click listener which handles user clicks on the items in the list view.
    val itemClickListener = { position: Int ->
        callSubjectView = subjectHistory[position]
        showCallHistory(false)
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val (characterLimitText, limitReached) = CallSubjectDialog.updateCharacterLimit(callSubjectView, limit, messageEncoding)
    val numberView = updateContactInfo(readArguments)

    ZoneAlertDialog(
        // Click listener which handles user clicks outside of the dialog.
        onDismissRequest = finish,
        title = { Text(readArguments.nameOrNumber.orEmpty(), textAlign = TextAlign.Center) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (numberView != null) {
                    Text(numberView, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                }
                // Inside a dialog: Material 3's large corner, as PrefixDialog's field.
                ZoneSurface(shape = ShapeDefaults.Large, modifier = Modifier.fillMaxWidth()) {
                    BasicTextField(
                        value = callSubjectView,
                        onValueChange = { typed ->
                            // InputFilter.LengthFilter(limit), as TextView runs a filter on each change: the change read
                            // as the text before and after it share a start and an end; what it puts in is cut to the
                            // room left.
                            val old = callSubjectView
                            val start = old.commonPrefixWith(typed).length
                            val end = minOf(old.length, typed.length) - start
                            val suffix = old.takeLast(end).commonSuffixWith(typed.takeLast(end)).length
                            val dstart = start
                            val dend = old.length - suffix
                            val source = typed.substring(start, typed.length - suffix)
                            val filtered = InputFilter.LengthFilter(limit)
                                .filter(source, 0, source.length, SpannedString(old), dstart, dend) ?: source
                            callSubjectView = old.substring(0, dstart) + filtered + old.substring(dend)
                        },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        interactionSource = callSubjectClickListener,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp).focusRequester(focus),
                        decorationBox = { field ->
                            if (callSubjectView.isEmpty()) {
                                Text(
                                    "Type a note to send with call ...",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            field()
                        }
                    )
                }
                // The character limit: the error colour once it is reached (call_subject_limit_exceeded), else the
                // secondary text's.
                Text(
                    characterLimitText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (limitReached) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (subjectListVisible) {
                    Column(Modifier.fillMaxWidth()) {
                        subjectHistory.forEachIndexed { position, subject ->
                            Text(
                                subject,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = LocalMinimumInteractiveComponentSize.current)
                                    .clip(ShapeDefaults.Large)
                                    .clickable {
                                        haptics.tick()
                                        itemClickListener(position)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            BoldButton(filled = true, onClick = {
                haptics.firm()
                sendAndCallOnClickListener()
            }) { Text("Send & call") }
        },
        // The history button, gone while there is no history.
        dismissButton = if (subjectHistory.isEmpty()) null else {
            {
                QuietButton(onClick = historyOnClickListener) {
                    Icon(History, contentDescription = "History")
                }
            }
        }
    )
}

/** The arguments readArguments reads from the dialog's intent. */
private class Arguments(
    val photoID: Long,
    val photoUri: Uri?,
    val contactUri: Uri?,
    val nameOrNumber: String?,
    val number: String?,
    val displayNumber: String?,
    val numberLabel: String?,
    val contactType: Int,
    val phoneAccountHandle: PhoneAccountHandle?
)

/**
 * Reads arguments from the fragment arguments and populates the necessary instance variables.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/dialog/CallSubjectDialog.java#readArguments
 */
private fun readArguments(arguments: Bundle): Arguments =
    Arguments(
        photoID = arguments.getLong(CallSubjectDialog.ARG_PHOTO_ID),
        photoUri = BundleCompat.getParcelable(arguments, CallSubjectDialog.ARG_PHOTO_URI, Uri::class.java),
        contactUri = BundleCompat.getParcelable(arguments, CallSubjectDialog.ARG_CONTACT_URI, Uri::class.java),
        nameOrNumber = arguments.getString(CallSubjectDialog.ARG_NAME_OR_NUMBER),
        number = arguments.getString(CallSubjectDialog.ARG_NUMBER),
        displayNumber = arguments.getString(CallSubjectDialog.ARG_DISPLAY_NUMBER),
        numberLabel = arguments.getString(CallSubjectDialog.ARG_NUMBER_LABEL),
        contactType = arguments.getInt(CallSubjectDialog.ARG_CONTACT_TYPE, CallSubjectDialog.TYPE_DEFAULT),
        phoneAccountHandle = BundleCompat.getParcelable(
            arguments, CallSubjectDialog.ARG_PHONE_ACCOUNT_HANDLE, PhoneAccountHandle::class.java
        )
    )

/**
 * Populates the contact info fields based on the current contact information: the number line, the display number
 * with its label when there is one (old_call_subject_type_and_number, "%1$s %2$s"), gone otherwise.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/dialog/CallSubjectDialog.java#updateContactInfo
 */
private fun updateContactInfo(arguments: Arguments): String? =
    if (!TextUtils.isEmpty(arguments.displayNumber)) {
        if (TextUtils.isEmpty(arguments.numberLabel)) arguments.displayNumber else "${arguments.numberLabel} ${arguments.displayNumber}"
    } else {
        null
    }

/**
 * The model's mPrefs, androidx's PreferenceManager.getDefaultSharedPreferences: the app's default preferences file,
 * private.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/preference/preference/src/main/java/androidx/preference/PreferenceManager.java#L115-L126
 */
internal fun getDefaultSharedPreferences(context: Context): SharedPreferences =
    context.getSharedPreferences(getDefaultSharedPreferencesName(context), getDefaultSharedPreferencesMode())

private fun getDefaultSharedPreferencesName(context: Context): String = context.packageName + "_preferences"

private fun getDefaultSharedPreferencesMode(): Int = Context.MODE_PRIVATE

/**
 * Utilities related to calls that can be used by non system apps. LineageOS Dialer's CallUtil (Apache-2.0, The Android
 * Open Source Project): whether an account can call with video or with a subject, and the accounts that call a scheme.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/CallUtil.java
 * not ported: getCallUri (Dialing builds the call's tel: Uri), hasInitializedIsVideoEnabledState and
 * cachedIsVideoEnabledState (only isVideoEnabled's log of a change: the app logs nothing)
 */
internal object CallUtil {

    /** Indicates that the video calling is not available. */
    const val VIDEO_CALLING_DISABLED = 0

    /** Indicates that video calling is enabled, regardless of presence status. */
    const val VIDEO_CALLING_ENABLED = 1

    /**
     * Indicates that video calling is enabled, but the availability of video call affordances is determined by the
     * presence status associated with contacts.
     */
    const val VIDEO_CALLING_PRESENCE = 2

    /**
     * Determines if video calling is available, and if so whether presence checking is available as well.
     *
     * Returns a bitmask with [VIDEO_CALLING_ENABLED] to indicate that video calling is available, and
     * [VIDEO_CALLING_PRESENCE] if presence indication is also available.
     */
    @SuppressLint("MissingPermission")
    fun getVideoCallingAvailability(context: Context): Int {
        if (!hasPermission(context, Manifest.permission.READ_PHONE_STATE)) {
            return VIDEO_CALLING_DISABLED
        }
        val telecommMgr = context.getSystemService(TelecomManager::class.java) ?: return VIDEO_CALLING_DISABLED

        val accountHandles = telecommMgr.callCapablePhoneAccounts
        for (accountHandle in accountHandles) {
            val account = telecommMgr.getPhoneAccount(accountHandle)
            if (account != null) {
                if (account.hasCapabilities(PhoneAccount.CAPABILITY_VIDEO_CALLING)) {
                    var videoCapabilities = VIDEO_CALLING_ENABLED
                    if (account.hasCapabilities(PhoneAccount.CAPABILITY_VIDEO_CALLING_RELIES_ON_PRESENCE)) {
                        videoCapabilities = videoCapabilities or VIDEO_CALLING_PRESENCE
                    }
                    return videoCapabilities
                }
            }
        }
        return VIDEO_CALLING_DISABLED
    }

    /** Returns a list of phone accounts that are able to call to numbers with the supplied scheme. */
    @SuppressLint("MissingPermission")
    fun getCallCapablePhoneAccounts(context: Context, scheme: String): List<PhoneAccount>? {
        if (!hasPermission(context, Manifest.permission.READ_PHONE_STATE)) {
            return null
        }
        val tm = context.getSystemService(TelecomManager::class.java) ?: return null
        val accounts = ArrayList<PhoneAccount>()

        for (handle in tm.callCapablePhoneAccounts) {
            val account = tm.getPhoneAccount(handle)
            if (account != null && account.supportsUriScheme(scheme)) {
                accounts.add(account)
            }
        }
        return accounts
    }

    /**
     * Determines if one of the call capable phone accounts defined supports video calling.
     *
     * @return `true` if one of the call capable phone accounts supports video calling, `false` otherwise.
     */
    fun isVideoEnabled(context: Context): Boolean =
        (getVideoCallingAvailability(context) and VIDEO_CALLING_ENABLED) != 0

    /**
     * Determines if one of the call capable phone accounts defined supports calling with a subject specified.
     *
     * @return `true` if one of the call capable phone accounts supports calling with a subject specified, `false`
     * otherwise.
     */
    @SuppressLint("MissingPermission")
    fun isCallWithSubjectSupported(context: Context): Boolean {
        if (!hasPermission(context, Manifest.permission.READ_PHONE_STATE)) {
            return false
        }
        val telecommMgr = context.getSystemService(TelecomManager::class.java) ?: return false

        val accountHandles = telecommMgr.callCapablePhoneAccounts
        for (accountHandle in accountHandles) {
            val account = telecommMgr.getPhoneAccount(accountHandle)
            if (account != null && account.hasCapabilities(PhoneAccount.CAPABILITY_CALL_SUBJECT)) {
                return true
            }
        }
        return false
    }
}

/**
 * The history button's icon, the model's quantum_ic_history_vd_theme_24: Material Icons' "history" (Apache-2.0), built
 * as the app's AppIcons builds its icons.
 * https://raw.githubusercontent.com/google/material-design-icons/master/src/action/history/materialicons/24px.svg
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/icon/AppIcons.kt#build
 */
private val History: ImageVector by lazy {
    build(
        "History",
        "M13 3c-4.97 0-9 4.03-9 9H1l3.89 3.89.07.14L9 12H6c0-3.87 3.13-7 7-7s7 3.13 7 7-3.13 7-7 7c-1.93 " +
            "0-3.68-.79-4.94-2.06l-1.42 1.42C8.27 19.99 10.51 21 13 21c4.97 0 9-4.03 9-9s-4.03-9-9-9zm-1 5v5l4.28 " +
            "2.54.72-1.21-3.5-2.08V8H12z"
    )
}

private fun build(name: String, pathData: String): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        addPath(
            pathData = PathParser().parsePathString(pathData).toNodes(),
            fill = SolidColor(Color.Black)
        )
    }.build()
