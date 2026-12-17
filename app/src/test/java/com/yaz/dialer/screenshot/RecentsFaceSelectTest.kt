package com.yaz.dialer.screenshot

import android.Manifest
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.navigation.MainTabs
import com.yaz.dialer.navigation.TopDestination
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Requests.md point 92: a tap on a card's face takes the card into the selection ("1 selected" in the pill), a second
 * tap on it gives it back, as Thunderbird's message list toggles a message from its avatar; a hidden number's card has
 * its face to tap too. Recents drawn as TabsFirstFrameTest draws a tab (its allowAndSeen and firstFrame), the clock
 * running.
 * https://raw.githubusercontent.com/thunderbird/thunderbird-android/main/legacy/ui/legacy/src/main/java/com/fsck/k9/ui/messagelist/MessageListAdapter.kt#onAvatarClick
 * https://github.com/213YaZ786/Dialer/blob/main/app/src/test/java/com/yaz/dialer/screenshot/TabsFirstFrameTest.kt#firstFrame
 * not ported: firstFrame's held clock and its header checks (the selection is what is asserted here), the adapter's
 * other listeners (onMessageClicked, onToggleMessageFlag)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class RecentsFaceSelectTest : ScreenshotBase() {

    @Before
    fun allowAndSeen() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG
        )
    }

    private fun recents() {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = TopDestination.RECENTS.ordinal) }
        val log = Calls.log(compose.activity.packageName)
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                DialerTheme(darkTheme = false, dynamicColor = false) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true, liquidZones = true)
                    CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) {
                            MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = log, contacts = Calls.people)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun onAvatarClick(label: String, substring: Boolean = false) {
        compose.onAllNodes(hasContentDescription(label, substring = substring)).onFirst().performClick()
        compose.waitForIdle()
    }

    @Test
    fun toggleMessageSelection() {
        recents()
        compose.onAllNodesWithText("1 selected").assertCountEquals(0)
        onAvatarClick("Select ", substring = true)
        compose.onAllNodesWithText("1 selected").assertCountEquals(1)
        onAvatarClick("Selected")
        compose.onAllNodesWithText("1 selected").assertCountEquals(0)
    }

    @Test
    fun hiddenNumberSelectable() {
        recents()
        onAvatarClick("Select Private number")
        compose.onAllNodesWithText("1 selected").assertCountEquals(1)
    }
}
