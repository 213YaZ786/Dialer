package com.yaz.dialer.core.system

import android.content.Context
import android.os.Build
import android.security.advancedprotection.AdvancedProtectionManager
import android.view.Window
import android.view.WindowManager

/**
 * Android's Advanced Protection (Android 16 and later), the switch for
 * people who may be targeted. When it is on, Dialer turns away hidden and
 * faked numbers whatever its own settings say.
 */
object AdvancedProtection {

    fun isOn(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return false
        return runCatching {
            context.getSystemService(AdvancedProtectionManager::class.java)?.isAdvancedProtectionEnabled == true
        }.getOrDefault(false)
    }
}

/**
 * FLAG_SECURE on or off for the window: no screenshot, recording or casting while on.
 * Ported from Mihon (Apache-2.0):
 * https://github.com/mihonapp/mihon/blob/main/app/src/main/java/eu/kanade/tachiyomi/util/view/WindowExtensions.kt#setSecureScreen
 */
fun Window.setSecureScreen(enabled: Boolean) {
    if (enabled) {
        setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
    } else {
        clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}
