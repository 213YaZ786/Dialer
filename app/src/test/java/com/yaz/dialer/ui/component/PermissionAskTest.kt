package com.yaz.dialer.ui.component

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.feature.contacts.ContactsScreen
import com.yaz.dialer.feature.dialpad.allContactsGroupPermissionsUsedInDialer
import com.yaz.dialer.feature.recents.RecentsScreen
import com.yaz.dialer.screenshot.Calls
import com.yaz.dialer.screenshot.ContactsStandIn
import com.yaz.dialer.screenshot.ScreenshotBase
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/**
 * Recents' and Contacts' "Allow" never a dead end (requests.md point 4), on the real tabs: Allow asks Android while
 * Android still asks (again after a refusal it will ask again for); after a refusal for good (no rationale due) the
 * dialog's Open settings opens Android's page for the app, ACTION_APPLICATION_DETAILS_SETTINGS on "package:" + the
 * package; coming back allowed, the list shows. The mechanism tested is SMS's PermissionHelp, ported here
 * https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/ui/component/PermissionHelp.kt#rememberPermissionAsk
 * Android's side is Robolectric's: the request recorded by ShadowActivity (lastRequestedPermission, the permission
 * controller's intent started for a result), the rationale set by ShadowPackageManager's
 * setShouldShowRequestPermissionRationale, and the
 * answer delivered as Android delivers it, the controller's result back to the activity (ShadowActivity.receiveResult,
 * Activity.dispatchActivityResult), which ComponentActivity hands to its result registry
 * https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowActivity.java#receiveResult
 * https://github.com/androidx/androidx/blob/androidx-main/activity/activity/src/main/java/androidx/activity/ComponentActivity.kt#onRequestPermissionsResult
 * The page is drawn in the app's frame as TabsFirstFrameTest draws it.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class PermissionAskTest : ScreenshotBase() {

    private val callLog = arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG)
    // The contacts group a fresh install asks, both denied (requests.md point 165).
    private val contacts = allContactsGroupPermissionsUsedInDialer.toTypedArray()

    // The Recents tab over the fixed calls, without a missed call not yet seen: its badge rings for ever, and this test
    // lets the clock run. As TabsScreenshotTest hands its calls to the real tab.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/PostCardScreenshotTest.kt#PostCardScreenshotTest
    private val recents: @Composable () -> Unit = {
        RecentsScreen(
            visible = false, query = "", padding = PaddingValues(), onOpenNumber = {},
            calls = Calls.log(compose.activity.packageName).filterNot { it.isNew }, contacts = Calls.people
        )
    }

    private val people: @Composable () -> Unit = {
        ContactsScreen(query = "", padding = PaddingValues(), onOpenNumber = {}, entries = Calls.people)
    }

    // The tab in DialerSurface's frame, as TabsFirstFrameTest sets it.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/ScreenshotBase.kt#ScreenshotBase
    private fun show(tab: @Composable () -> Unit) {
        compose.setContent {
            DialerTheme(darkTheme = false, dynamicColor = false) {
                val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true)
                CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                    Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) { tab() }
                }
            }
        }
        compose.waitForIdle()
    }

    // Whether Android would explain before asking again: false once the person refused for good. The activity asks its
    // package manager (Activity.shouldShowRequestPermissionRationale), whose shadow answers from this map.
    // https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowPackageManager.java#setShouldShowRequestPermissionRationale
    private fun rationale(permissions: Array<String>, due: Boolean) {
        val shadow = shadowOf(compose.activity.packageManager)
        permissions.forEach { shadow.setShouldShowRequestPermissionRationale(it, due) }
    }

    // Android's answer to the request in front: the permission controller's result (its names and grant results, the
    // extras Activity.dispatchRequestPermissionsResult reads) returned to the activity for the intent it started.
    // https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowInstrumentation.java#getTargetAndRequestCodeForIntent
    private fun answer(permissions: Array<String>, granted: Boolean) {
        val shadow = shadowOf(compose.activity)
        val request = shadow.peekNextStartedActivity()
        assertNotNull("Allow asked Android", request)
        assertEquals(REQUEST_PERMISSIONS, request.action)
        if (granted) shadowOf(compose.activity.application).grantPermissions(*permissions)
        val results = IntArray(permissions.size) { if (granted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED }
        shadow.receiveResult(
            request, Activity.RESULT_OK,
            Intent().putExtra(REQUEST_PERMISSIONS_NAMES, permissions).putExtra(REQUEST_PERMISSIONS_RESULTS, results)
        )
        shadow.clearNextStartedActivities()
        compose.waitForIdle()
    }

    // Allow asks Android first; refused with a rationale due (Android will ask again), no dialog and no page open, and
    // Allow asks once more. The steps of SMS's rememberPermissionAsk, as above.
    private fun asksWhileAndroidAsks(tab: @Composable () -> Unit, permissions: Array<String>) {
        rationale(permissions, due = true)
        show(tab)
        compose.onNodeWithText("Allow").performClick()
        val first = shadowOf(compose.activity).lastRequestedPermission
        assertNotNull("Allow asked Android", first)
        assertArrayEquals(permissions, first.requestedPermissions)
        // The person answers in Android's dialog a second later: not Android refusing by itself.
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        answer(permissions, granted = false)
        compose.onNodeWithText("Open settings").assertDoesNotExist()
        assertNull("no page opened", shadowOf(compose.activity).nextStartedActivity)
        compose.onNodeWithText("Allow").performClick()
        val second = shadowOf(compose.activity).lastRequestedPermission
        assertNotSame("asked again", first, second)
        assertArrayEquals(permissions, second.requestedPermissions)
    }

    // Allow asks Android first; refused for good (no rationale due), the dialog's Open settings opens Android's page for
    // the app: ACTION_APPLICATION_DETAILS_SETTINGS on "package:" + the package, as SMS's openAppSettings.
    // https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/ui/component/PermissionHelp.kt#openAppSettings
    private fun opensAndroidsPage(tab: @Composable () -> Unit, permissions: Array<String>) {
        rationale(permissions, due = false)
        show(tab)
        compose.onNodeWithText("Allow").performClick()
        assertArrayEquals(permissions, shadowOf(compose.activity).lastRequestedPermission.requestedPermissions)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        answer(permissions, granted = false)
        compose.onNodeWithText("Open settings").performClick()
        compose.waitForIdle()
        val page = shadowOf(compose.activity).nextStartedActivity
        assertNotNull("Android's page for the app opened", page)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, page.action)
        assertEquals("package:" + compose.activity.packageName, page.dataString)
        compose.onNodeWithText("Open settings").assertDoesNotExist()
    }

    // Allowed in Android's page, the person comes back: the activity paused and resumed, the tab reads the permission
    // again (LifecycleResumeEffect, as SMS's conversations read the role again on each return) and shows its list.
    // https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/feature/conversations/ConversationsScreen.kt#ConversationsScreen
    private fun showsTheListComingBack(tab: @Composable () -> Unit, permissions: Array<String>, refused: String, name: String) {
        show(tab)
        compose.onNodeWithText(refused).assertExists()
        shadowOf(compose.activity.application).grantPermissions(*permissions)
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        compose.onNodeWithText(refused).assertDoesNotExist()
        // The contacts tab's rows come once its loader is back from Android's provider (the stand-in), off the main
        // thread, as the model's fragment fills its list in onLoadFinished: the name is awaited, then asserted.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsFragment.java#onLoadFinished
        compose.waitUntil(10_000) { compose.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(name).assertExists()
    }

    @Test
    fun recentsAsksWhileAndroidAsks() = asksWhileAndroidAsks(recents, callLog)

    @Test
    fun recentsOpensAndroidsPageAfterAFinalRefusal() = opensAndroidsPage(recents, callLog)

    @Test
    fun recentsShowsTheListComingBackAllowed() =
        showsTheListComingBack(recents, callLog, "Call history not allowed", "Marie-Christine Delacroix-Beaumont de la Tour-d'Auvergne")

    @Test
    fun contactsAsksWhileAndroidAsks() = asksWhileAndroidAsks(people, contacts)

    @Test
    fun contactsOpensAndroidsPageAfterAFinalRefusal() = opensAndroidsPage(people, contacts)

    @Test
    fun contactsShowsTheListComingBackAllowed() {
        ContactsStandIn.serve(Calls.people)
        showsTheListComingBack(people, contacts, "Contacts not allowed", "Marie-Christine Delacroix-Beaumont de la Tour-d'Auvergne")
    }

    private companion object {
        // PackageManager's ACTION_REQUEST_PERMISSIONS and its two extras, hidden system API names (Activity.requestPermissions
        // starts the controller with the first, dispatchRequestPermissionsResult reads the other two).
        const val REQUEST_PERMISSIONS = "android.content.pm.action.REQUEST_PERMISSIONS"
        const val REQUEST_PERMISSIONS_NAMES = "android.content.pm.extra.REQUEST_PERMISSIONS_NAMES"
        const val REQUEST_PERMISSIONS_RESULTS = "android.content.pm.extra.REQUEST_PERMISSIONS_RESULTS"
    }
}
