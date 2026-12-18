package com.yaz.dialer

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.telecom.PhoneAccount
import androidx.lifecycle.lifecycleScope
import com.yaz.dialer.data.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.provider.CallLog
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.yaz.dialer.core.dial.DialRequests
import com.yaz.dialer.feature.dialpad.configureScreenFromIntent
import com.yaz.dialer.feature.dialpad.isAddCallMode
import com.yaz.dialer.navigation.DialerApp
import com.yaz.dialer.ui.theme.DialerSurface
import org.koin.android.ext.android.inject

/**
 * The main screen. It also answers the dial intents (a tel: link, a
 * contact's number, the phone button of another app, Add call during a
 * call): the dialpad opens with the number in it.
 */
class MainActivity : ComponentActivity() {

    private val dial: DialRequests by inject()
    private val settings: SettingsStore by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Only on a real launch: a recreated activity already took it.
        if (savedInstanceState == null) onHandleIntent(intent)
        setContent {
            DialerSurface { DialerApp(clearTaskOnLaunch = clearTaskOnLaunch) }
        }
        hideWhenAsked(this, settings)
    }

    // The model's MainActivity is declared clearTaskOnLaunch: a start from the launcher's icon brings back its root
    // alone. Here the inner pages live in this one activity, singleTask, so the launcher's MAIN and LAUNCHER intent
    // arrives in onNewIntent and counts one more launch; DialerApp pops its pages back to the tabs at each count. A
    // plain resume, a return from a call or any other intent keeps the page.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/AndroidManifest.xml#MainActivity
    // not ported: directBootAware, LaunchTheme and the model's intent filters (point 89)
    private var clearTaskOnLaunch by mutableIntStateOf(0)

    /** singleTask: a dial intent while the app runs arrives here. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isLauncherIntent(intent)) clearTaskOnLaunch++
        onHandleIntent(intent)
    }

    // LineageOS Dialer's onHandleIntent (Apache-2.0, The Android Open Source Project): the call log's content type opens
    // the history (Recents: no voicemail tab here), a dial or add call intent shows the dialpad, which grabs the intent
    // and fills its digits (configureScreenFromIntent, off the main thread since a contact's number is a query of
    // outside data); anything else (the headset's CALL_BUTTON, TOUCH_DIALER, RECENT_CALLS) shows the app as it was.
    // A link only fills the dialpad, never calls nor runs a code by itself: the user reads it and presses Call. Kept to
    // what can be dialled, and to a sane length (DialRequests.fromLink).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/OldMainActivityPeer.java#onHandleIntent
    // not ported: isShowTabIntent, getTabFromIntent (the model's own ACTION_SHOW_TAB, which nothing of ours sends)
    // not ported: lastTabController, selectTab (the pager keeps the tab it is on), markAllNewVoicemailsAsOld (its
    // EXTRA_CLEAR_NEW_VOICEMAILS comes from the model's visual voicemail notice; Dialer posts only the legacy one,
    // LegacyVoicemailNotifier, whose tap is telephony's own call or settings intent)
    // The number's page (SHOW_NUMBER) is the app's own action, kept beside the model's.
    private fun onHandleIntent(intent: Intent) {
        // Some important implementation notes:
        //  1) Don't return early here in case the intent does contain extra data.
        //  2) External intents should take priority over other intents (like Calls.CONTENT_TYPE).
        val outside = referrer?.host != packageName
        if (CallLog.Calls.CONTENT_TYPE == intent.type) {
            // Voicemail content type intent and call log content type intent alike.
            dial.showRecents()
        } else if (DialRequests.ACTION_SHOW_NUMBER == intent.action) {
            dial.showNumber(
                DialRequests.fromLink(intent.data?.takeIf { it.scheme == "tel" }?.schemeSpecificPart),
                outside = outside
            )
        }

        if (isDialOrAddCallIntent(intent)) {
            // Dialpad will grab the intent and populate the number
            lifecycleScope.launch {
                val digits = withContext(Dispatchers.IO) { configureScreenFromIntent(this@MainActivity, intent) }
                dial.open(DialRequests.fromLink(digits), outside = outside)
            }
        }
    }
}

/**
 * The launcher's start: the MAIN action in the LAUNCHER category, as the model's MainActivity filter declares it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/AndroidManifest.xml#MainActivity
 */
internal fun isLauncherIntent(intent: Intent?): Boolean =
    intent != null && Intent.ACTION_MAIN == intent.action && intent.hasCategory(Intent.CATEGORY_LAUNCHER)

/**
 * Returns true if the given intent is a Dial intent with data or an Add Call intent. LineageOS Dialer's
 * isDialOrAddCallIntent (Apache-2.0).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/OldMainActivityPeer.java#isDialOrAddCallIntent
 */
internal fun isDialOrAddCallIntent(intent: Intent?): Boolean {
    if (intent == null) {
        return false
    }

    if (Intent.ACTION_DIAL == intent.action) {
        return true
    }

    if (Intent.ACTION_VIEW == intent.action) {
        val data = intent.data
        if (data != null && PhoneAccount.SCHEME_TEL == data.scheme) {
            return true
        }
    }
    return isAddCallMode(intent)
}

/**
 * The recent apps screen keeps a picture of the app: blank if the user
 * prefers (the default), so calls and contacts are not seen there. The
 * block MainActivity ran in onCreate, as SMS's MainActivity runs it, moved
 * into a function of its own so a test reads what it asks of the activity.
 * https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/MainActivity.kt#L71-L79
 */
internal fun hideWhenAsked(activity: ComponentActivity, settings: SettingsStore) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        activity.lifecycleScope.launch {
            settings.settings.map { it.hideInRecents }.distinctUntilChanged().collect { hide ->
                activity.setRecentsScreenshotEnabled(!hide)
            }
        }
    }
}
