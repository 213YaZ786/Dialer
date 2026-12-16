package com.yaz.dialer.core.call

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Requests.md point 70: the encrypted chat's keys are asked of our SMS only, as NumberActions.showCalls asks our
 * Dialer only (Sisters.explicit). The JVM has no SMS, and no test registers a sister signed with our key: the cases are
 * SMS absent, and another app answering the same action, which must never be started.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/core/dial/NumberActions.kt#showCalls
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class KeysActionsTest {

    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun withoutSmsTheKeysCannotBeShown() {
        assertFalse(KeysActions.canShowKeys(context))
        assertFalse(KeysActions.showKeys(context, "+33698765432"))
        assertNull(shadowOf(context).nextStartedActivity)
    }

    @Test
    fun anotherAppAnsweringTheActionIsNeverStarted() {
        val callsIntent = Intent(KeysActions.ACTION_SHOW_KEYS, Uri.fromParts("smsto", "0", null))
        val other = ComponentName("org.example.messages", "org.example.messages.KeysActivity")
        shadowOf(context.packageManager).apply {
            addActivityIfNotPresent(other)
            addIntentFilterForActivity(other, IntentFilter(KeysActions.ACTION_SHOW_KEYS).apply { addDataScheme("smsto") })
        }
        assertFalse(KeysActions.canShowKeys(context))
        assertFalse(KeysActions.showKeys(context, "+33698765432"))
        assertNull(shadowOf(context).nextStartedActivity)
        // The intent resolves to the other app, so the refusal is Sisters', not an empty answer.
        assertFalse(context.packageManager.queryIntentActivities(callsIntent, 0).isEmpty())
    }
}
