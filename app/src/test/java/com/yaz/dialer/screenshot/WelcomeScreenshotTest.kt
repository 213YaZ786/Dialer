package com.yaz.dialer.screenshot

import android.Manifest
import android.app.role.RoleManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.feature.main.WelcomeContent
import com.yaz.dialer.feature.main.rememberSetupTiles
import com.yaz.dialer.navigation.Readable
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The welcome guide as drawn on a phone and a tablet, by day and by night, its tiles read from the system as the app
 * reads them (rememberSetupTiles): the first run, nothing allowed and the phone's roles free, then everything allowed,
 * reopened from Settings. Written as Frontr's ScreenshotBase draws a page
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/ScreenshotBase.kt#ScreenshotBase
 * inside Readable, as MainTabs draws the guide. The guide's mark moves for ever, so the clock is held.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class WelcomeScreenshotTest : ScreenshotBase() {

    private val roles get() = shadowOf(compose.activity.getSystemService(RoleManager::class.java))

    // The phone offers both roles, as a phone with a SIM does; Robolectric's RoleManager has none until told.
    @Before
    fun rolesAvailable() {
        roles.addAvailableRole(RoleManager.ROLE_DIALER)
        roles.addAvailableRole(RoleManager.ROLE_CALL_SCREENING)
    }

    private fun allowEverything() {
        roles.addHeldRole(RoleManager.ROLE_DIALER)
        roles.addHeldRole(RoleManager.ROLE_CALL_SCREENING)
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.POST_NOTIFICATIONS
        )
    }

    @Test
    fun firstRun() = capture("welcome_first_run", held = true) {
        Readable { WelcomeContent(rememberSetupTiles(), reopened = false, onStart = {}) }
    }

    @Test
    fun firstRunPlain() = capture("welcome_first_run", plain = true, held = true) {
        Readable { WelcomeContent(rememberSetupTiles(), reopened = false, onStart = {}) }
    }

    @Test
    fun firstRunEdge() = captureEdge("welcome_first_run", held = true) {
        Readable { WelcomeContent(rememberSetupTiles(), reopened = false, onStart = {}) }
    }

    @Test
    fun allSet() {
        allowEverything()
        capture("welcome_all_set", held = true) {
            Readable { WelcomeContent(rememberSetupTiles(), reopened = true, onStart = {}) }
        }
    }
}
