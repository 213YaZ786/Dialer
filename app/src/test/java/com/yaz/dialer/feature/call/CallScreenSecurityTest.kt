package com.yaz.dialer.feature.call

import android.Manifest
import android.app.Application
import android.view.Window
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.system.setSecureScreen
import com.yaz.dialer.di.appModule
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Requests.md point 5: the call screen's window is kept out of screenshots, recordings and casting (FLAG_SECURE,
 * read back from the window's attributes, https://developer.android.com/reference/android/view/WindowManager.LayoutParams#FLAG_SECURE)
 * from its creation, before anything is drawn, and still once shown; and other apps' overlays stay hidden over it
 * (Window.setHideOverlayWindows sets the private flag SYSTEM_FLAG_HIDE_NON_SYSTEM_OVERLAY_WINDOWS, read back by
 * reflection since it is hidden: https://developer.android.com/reference/android/view/Window#setHideOverlayWindows(boolean)).
 * On API 34 and 36, both past Android 12 (API 31, the app's minimum, where setHideOverlayWindows came). The activity
 * driven by Robolectric's ActivityController, its window read as Contacts' ScreenSecurityTest reads its own (point 8
 * there), the stores from the app's Koin module as ScreenshotBase starts it. HIDE_OVERLAY_WINDOWS is a normal
 * permission Android grants at install; Robolectric grants only what a test grants.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [34, 36])
class CallScreenSecurityTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(app)
            modules(appModule)
        }
        shadowOf(app).grantPermissions(Manifest.permission.HIDE_OVERLAY_WINDOWS)
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private fun secure(window: Window): Boolean =
        (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0

    private fun hidesOverlays(window: Window): Boolean {
        val params = WindowManager.LayoutParams::class.java
        val privateFlags = params.getField("privateFlags").getInt(window.attributes)
        val hide = params.getField("SYSTEM_FLAG_HIDE_NON_SYSTEM_OVERLAY_WINDOWS").getInt(null)
        return (privateFlags and hide) != 0
    }

    @Test
    fun `the call screen is secure and hides other apps' overlays from its creation`() {
        val controller = Robolectric.buildActivity(CallActivity::class.java).create()
        val window = controller.get().window
        assertTrue(secure(window))
        assertTrue(hidesOverlays(window))
        controller.start().resume().visible()
        assertTrue(secure(window))
        assertTrue(hidesOverlays(window))
    }

    // Both ways of the ported setSecureScreen: on sets FLAG_SECURE, off clears it and nothing else.
    @Test
    fun `setSecureScreen sets and clears FLAG_SECURE alone`() {
        val window = Robolectric.buildActivity(CallActivity::class.java).create().get().window
        window.setSecureScreen(false)
        assertFalse(secure(window))
        assertTrue(hidesOverlays(window))
        window.setSecureScreen(true)
        assertTrue(secure(window))
    }
}
