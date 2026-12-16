package com.yaz.dialer.core.call

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.yaz.dialer.core.dial.Sisters

/**
 * The keys of the encrypted chat with a number, shown by our SMS app: it only shows them, and only our SMS is asked
 * (Sisters: one of ours, signed with our key). The intent carries the number as smsto: data and nothing else. No
 * other app is ever asked instead: during a call a tap must never open a composer.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/core/dial/NumberActions.kt#showCalls
 * not ported: NumberActions' dial, message, addContact, openContact, star, copy, canBlock, isBlocked, block, unblock
 * (not concerned: the number page and the call screen keep using NumberActions for them)
 */
object KeysActions {

    /** SMS's page of the keys and verification for [number]; false when our SMS is not there to show it. */
    fun showKeys(context: Context, number: String): Boolean =
        Sisters.explicit(context, keysIntent(number))?.let { open(context, it) } ?: false

    /** Whether our SMS is there to show the keys of a number. */
    fun canShowKeys(context: Context): Boolean = Sisters.explicit(context, keysIntent("0")) != null

    private fun keysIntent(number: String) = Intent(ACTION_SHOW_KEYS, Uri.fromParts("smsto", number, null))

    /** The action SMS answers with a person's keys, whichever of our apps asks. */
    const val ACTION_SHOW_KEYS = "com.yaz.sms.action.SHOW_KEYS"

    private fun open(context: Context, intent: Intent): Boolean =
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
}
