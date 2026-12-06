package com.yaz.dialer.core.shortcuts

import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.BundleCompat
import com.yaz.dialer.R

/**
 * Invisible activity launched when a shortcut is selected by user. Calls a contact based on URI. LineageOS Dialer's
 * CallContactActivity (Apache-2.0, The Android Open Source Project).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/shortcuts/CallContactActivity.java#CallContactActivity
 * Not exported and without an intent filter, as the model declares it (AndroidManifest.xml): only the shortcuts the app
 * publishes reach it, so a call it places is the user's tap on one of them; another app's intent cannot. Its action is
 * checked as the model checks it, and its URI must be a contact's (PhoneNumberInteraction.startInteraction).
 * not ported: onDestroy (the model's log line alone)
 * not ported: CallSpecificAppData (the model's call initiation type for its logging, and assisted dialing, point 31)
 */
class CallContactActivity :
    ComponentActivity(),
    PhoneNumberInteraction.DisambigDialogDismissedListener,
    PhoneNumberInteraction.InteractionErrorListener {

    // A cancelled request gives no result: refused, as a "no".
    private val permissionLauncher: ActivityResultLauncher<Array<String>> = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grantResults ->
        if (grantResults.values.firstOrNull() == true) {
            makeCall()
        } else {
            Toast.makeText(this, R.string.dialer_shortcut_no_permissions, Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private var contactUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (CALL_CONTACT == intent.action) {
            contactUri = intent.data
            makeCall()
        }
    }

    /**
     * Attempt to make a call, finishing the activity if the required permissions are already granted. If the required
     * permissions are not already granted, the activity is not finished so that the user can choose to grant or deny
     * them.
     */
    private fun makeCall() {
        val uri = contactUri ?: return interactionError(PhoneNumberInteraction.InteractionErrorCode.OTHER_ERROR)
        PhoneNumberInteraction.startInteractionForPhoneCall(this, uri, permissionLauncher)
    }

    override fun onDisambigDialogDismissed() {
        finish()
    }

    override fun interactionError(interactionErrorCode: Int) {
        // Note: There is some subtlety to how contact lookup keys work that make it difficult to
        // distinguish the case of the contact missing from the case of the a contact not having a
        // number. For example, if a contact's phone number is deleted, subsequent lookups based on
        // lookup key will actually return no results because the phone number was part of the
        // lookup key. In this case, it would be inaccurate to say the contact can't be found though, so
        // in all cases we just say the contact can't be found or the contact doesn't have a number.
        when (interactionErrorCode) {
            PhoneNumberInteraction.InteractionErrorCode.CONTACT_NOT_FOUND,
            PhoneNumberInteraction.InteractionErrorCode.CONTACT_HAS_NO_NUMBER ->
                Toast.makeText(this, R.string.dialer_shortcut_contact_not_found_or_has_no_number, Toast.LENGTH_SHORT)
                    .show()
            // If the user is leaving the activity or the error code was "other" there's no useful
            // information to display but we still need to finish this invisible activity.
            else -> Unit
        }
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelable(CONTACT_URI_KEY, contactUri)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        contactUri = BundleCompat.getParcelable(savedInstanceState, CONTACT_URI_KEY, Uri::class.java)
    }

    companion object {
        /** The shortcuts' action, the model's string. */
        const val CALL_CONTACT = "com.android.dialer.shortcuts.CALL_CONTACT"

        private const val CONTACT_URI_KEY = "uri_key"
    }
}
