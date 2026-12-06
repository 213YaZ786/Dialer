package com.yaz.dialer.core.shortcuts

import android.Manifest.permission
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.SipAddress
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.yaz.dialer.MainActivity
import com.yaz.dialer.R
import com.yaz.dialer.core.call.Dialing
import com.yaz.dialer.core.dial.Numbers
import com.yaz.dialer.ui.component.ChoiceDialog
import com.yaz.dialer.ui.icon.AppIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Initiates phone calls or a text message. If there are multiple candidates, this class shows a dialog to pick one.
 * LineageOS Dialer's PhoneNumberInteraction (Apache-2.0, The Android Open Source Project), for calls: the contact's
 * numbers read off the main thread (its CursorLoader: the query, then getCount filling the cursor's window), the
 * default one called, a single one called, several offered in the app's chooser (the kit's ChoiceDialog, as the
 * favourites' NumberChooser offers a contact's numbers).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/interactions/PhoneNumberInteraction.java#L84-L167
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/interactions/PhoneNumberInteraction.java#L169-L208
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/interactions/PhoneNumberInteraction.java#L210-L374
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/interactions/PhoneNumberInteraction.java#L428-L437
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/PermissionsUtil.java#hasPhonePermissions
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/PermissionsUtil.java#hasPermission
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/PermissionsUtil.java#L81-L82
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/PermissionsUtil.java#L233-L242
 * Its performAction's PreCall intent is the app's Dialing.call, Telecom's placeCall as every call of the app; a call
 * Telecom refuses opens the dialpad with the number, as the favourites do. Its disambiguation dialog fragment (a list
 * of the numbers under "Choose number": a tap calls one, the dismissal finishes the activity) is the kit's ChoiceDialog.
 * not ported: PhoneItemAdapter, PhoneDisambiguationDialogFragment (the list and its fragment: the kit's ChoiceDialog)
 * not ported: ContactUpdateService's set primary checkbox (it writes a contact's default number: Contacts' job)
 * not ported: INTERACTION_SMS (the shortcuts only call)
 */
class PhoneNumberInteraction private constructor(private val context: CallContactActivity) {

    /** Error codes for interactions. */
    object InteractionErrorCode {
        const val CONTACT_NOT_FOUND = 1
        const val CONTACT_HAS_NO_NUMBER = 2
        const val OTHER_ERROR = 3
        const val USER_LEAVING_ACTIVITY = 4
    }

    /**
     * Activities which use this class must implement this. They will be notified if there was an error performing the
     * interaction. For example, this callback will be invoked on the activity if the contact URI provided points to a
     * deleted contact, or to a contact without a phone number.
     */
    interface InteractionErrorListener {
        fun interactionError(interactionErrorCode: Int)
    }

    /**
     * Activities which use this class must implement this. They will be notified if the phone number disambiguation
     * dialog is dismissed.
     */
    interface DisambigDialogDismissedListener {
        fun onDisambigDialogDismissed()
    }

    private var contactId = UNKNOWN_CONTACT_ID
    private var loader: Job? = null

    private fun performAction(phoneNumber: String) {
        performAction(context, phoneNumber)
    }

    /**
     * Initiates the interaction to result in a phone call for a contact.
     *
     * @param uri Contact Uri
     */
    private fun startInteraction(uri: Uri, permissionLauncher: ActivityResultLauncher<Array<String>>) {
        // It's possible for a shortcut to have been created, and then permissions revoked. To avoid a
        // crash when the user tries to use such a shortcut, check for this condition and ask the user
        // for the permission.
        if (!hasPhonePermissions(context)) {
            permissionLauncher.launch(arrayOf(permission.CALL_PHONE))
            return
        }

        val deniedContactsPermissions = getPermissionsCurrentlyDenied(context, allContactsGroupPermissionsUsedInDialer)
        if (deniedContactsPermissions.isNotEmpty()) {
            permissionLauncher.launch(deniedContactsPermissions)
            return
        }

        loader?.cancel()
        val queryUri: Uri
        val inputUriAsString = uri.toString()
        if (inputUriAsString.startsWith(Contacts.CONTENT_URI.toString())) {
            if (!inputUriAsString.endsWith(Contacts.Data.CONTENT_DIRECTORY)) {
                queryUri = Uri.withAppendedPath(uri, Contacts.Data.CONTENT_DIRECTORY)
            } else {
                queryUri = uri
            }
        } else if (inputUriAsString.startsWith(Data.CONTENT_URI.toString())) {
            queryUri = uri
        } else {
            throw UnsupportedOperationException("Input Uri must be contact Uri or data Uri (input: \"$uri\")")
        }

        loader = context.lifecycleScope.launch {
            val cursor = withContext(Dispatchers.IO) {
                context.contentResolver
                    .query(queryUri, PHONE_NUMBER_PROJECTION, PHONE_NUMBER_SELECTION, null, null)
                    ?.also { it.count }
            }
            onLoadComplete(cursor)
        }
    }

    private fun onLoadComplete(cursor: Cursor?) {
        if (cursor == null) {
            interactionError(InteractionErrorCode.OTHER_ERROR)
            return
        }
        cursor.use {
            val phoneList = ArrayList<PhoneItem?>()
            var primaryPhone: String? = null
            if (!isSafeToCommitTransactions()) {
                interactionError(InteractionErrorCode.USER_LEAVING_ACTIVITY)
                return
            }
            if (cursor.moveToFirst()) {
                val contactIdColumn = cursor.getColumnIndexOrThrow(Phone.CONTACT_ID)
                val isSuperPrimaryColumn = cursor.getColumnIndexOrThrow(Phone.IS_SUPER_PRIMARY)
                val phoneNumberColumn = cursor.getColumnIndexOrThrow(Phone.NUMBER)
                val phoneIdColumn = cursor.getColumnIndexOrThrow(Phone._ID)
                val accountTypeColumn = cursor.getColumnIndexOrThrow(RawContacts.ACCOUNT_TYPE)
                val dataSetColumn = cursor.getColumnIndexOrThrow(RawContacts.DATA_SET)
                val phoneTypeColumn = cursor.getColumnIndexOrThrow(Phone.TYPE)
                val phoneLabelColumn = cursor.getColumnIndexOrThrow(Phone.LABEL)
                val phoneMimeTpeColumn = cursor.getColumnIndexOrThrow(Phone.MIMETYPE)
                do {
                    if (contactId == UNKNOWN_CONTACT_ID) {
                        contactId = cursor.getLong(contactIdColumn)
                    }

                    if (cursor.getInt(isSuperPrimaryColumn) != 0) {
                        // Found super primary, call it.
                        primaryPhone = cursor.getString(phoneNumberColumn)
                    }

                    val item = PhoneItem()
                    item.id = cursor.getLong(phoneIdColumn)
                    item.phoneNumber = cursor.getString(phoneNumberColumn).orEmpty()
                    item.accountType = cursor.getString(accountTypeColumn)
                    item.dataSet = cursor.getString(dataSetColumn)
                    item.type = cursor.getInt(phoneTypeColumn).toLong()
                    item.label = cursor.getString(phoneLabelColumn)
                    item.mimeType = cursor.getString(phoneMimeTpeColumn)

                    phoneList.add(item)
                } while (cursor.moveToNext())
            } else {
                interactionError(InteractionErrorCode.CONTACT_NOT_FOUND)
                return
            }

            primaryPhone?.let {
                performAction(it)
                return
            }

            collapseList(phoneList, context)
            if (phoneList.isEmpty()) {
                interactionError(InteractionErrorCode.CONTACT_HAS_NO_NUMBER)
            } else if (phoneList.size == 1) {
                val item = checkNotNull(phoneList[0])
                performAction(item.phoneNumber)
            } else {
                // There are multiple candidates. Let the user choose one.
                showDisambiguationDialog(phoneList.filterNotNull())
            }
        }
    }

    private fun interactionError(interactionErrorCode: Int) {
        // mContext is really the activity -- see ctor docs.
        (context as InteractionErrorListener).interactionError(interactionErrorCode)
    }

    // TransactionSafeActivity's flag: true from onStart until onSaveInstanceState, Lifecycle's STARTED.
    private fun isSafeToCommitTransactions(): Boolean =
        context.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    private fun showDisambiguationDialog(phoneList: List<PhoneItem>) {
        val activity = context
        if (activity.isFinishing) {
            return
        }

        if (activity.isDestroyed) {
            // Check whether the activity is still running
            return
        }

        activity.setContent {
            CallContactsSurface {
                ChoiceDialog(
                    title = activity.getString(R.string.call_disambig_title),
                    icon = AppIcons.Call,
                    options = phoneList.map { it.phoneNumber to Numbers.format(activity, it.phoneNumber) },
                    onPick = { phoneNumber -> performAction(activity, phoneNumber) },
                    onDismiss = { (activity as DisambigDialogDismissedListener).onDisambigDialogDismissed() }
                )
            }
        }
    }

    /** A model object for capturing a phone number for a given contact. */
    private class PhoneItem : Collapsible<PhoneItem> {
        var id: Long = 0
        var phoneNumber: String = ""
        var accountType: String? = null
        var dataSet: String? = null
        var type: Long = 0
        var label: String? = null
        /** [Phone.CONTENT_ITEM_TYPE] or [SipAddress.CONTENT_ITEM_TYPE]. */
        var mimeType: String? = null

        override fun collapseWith(t: PhoneItem) {
            // Just keep the number and id we already have.
        }

        override fun shouldCollapseWith(t: PhoneItem, context: Context): Boolean {
            return shouldCollapse(Phone.CONTENT_ITEM_TYPE, phoneNumber, Phone.CONTENT_ITEM_TYPE, t.phoneNumber)
        }
    }

    companion object {
        private val PHONE_NUMBER_PROJECTION = arrayOf(
            Phone._ID,
            Phone.NUMBER,
            Phone.IS_SUPER_PRIMARY,
            RawContacts.ACCOUNT_TYPE,
            RawContacts.DATA_SET,
            Phone.TYPE,
            Phone.LABEL,
            Phone.MIMETYPE,
            Phone.CONTACT_ID
        )

        private val PHONE_NUMBER_SELECTION = Data.MIMETYPE + " IN ('" + Phone.CONTENT_ITEM_TYPE + "', " + "'" +
            SipAddress.CONTENT_ITEM_TYPE + "') AND " + Data.DATA1 + " NOT NULL"

        private const val UNKNOWN_CONTACT_ID = -1L

        private val allContactsGroupPermissionsUsedInDialer = listOf(permission.READ_CONTACTS, permission.WRITE_CONTACTS)

        /** Places the call (the model's PreCall), else opens the dialpad with the number; the activity then leaves. */
        private fun performAction(context: CallContactActivity, phoneNumber: String) {
            if (!Dialing.call(context, phoneNumber)) {
                context.startActivity(
                    Intent(context, MainActivity::class.java)
                        .setAction(Intent.ACTION_DIAL)
                        .setData(Uri.fromParts("tel", phoneNumber, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            context.finish()
        }

        /**
         * @param activity that is calling this interaction, implementing [InteractionErrorListener] and
         *     [DisambigDialogDismissedListener].
         */
        fun startInteractionForPhoneCall(
            activity: CallContactActivity,
            uri: Uri,
            permissionLauncher: ActivityResultLauncher<Array<String>>
        ) {
            PhoneNumberInteraction(activity).startInteraction(uri, permissionLauncher)
        }

        private fun hasPhonePermissions(context: Context): Boolean = hasPermission(context, permission.CALL_PHONE)

        private fun hasPermission(context: Context, permission: String): Boolean =
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

        private fun getPermissionsCurrentlyDenied(context: Context, permissionsList: List<String>): Array<String> {
            val permissionsCurrentlyDenied = ArrayList<String>()
            for (permission in permissionsList) {
                if (!hasPermission(context, permission)) {
                    permissionsCurrentlyDenied.add(permission)
                }
            }
            return permissionsCurrentlyDenied.toTypedArray()
        }
    }
}
