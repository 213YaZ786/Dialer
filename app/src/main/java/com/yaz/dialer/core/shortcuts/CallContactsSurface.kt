package com.yaz.dialer.core.shortcuts

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.yaz.dialer.data.settings.SettingsStore
import com.yaz.dialer.data.settings.ThemeMode
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import com.yaz.dialer.ui.component.LocalLeftHanded
import org.koin.compose.koinInject

/**
 * The frame of CallContactActivity's chooser: the app's DialerSurface, the user's theme and quiet glass, for a window
 * that stays invisible under its dialog (CallContactsTheme: translucent, floating, no ground), as the model's
 * CallContactActivity shows only its disambiguation dialog.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/theme/DialerSurface.kt#DialerSurface
 * not ported: DialerSurface (its glassGround and edge to edge bars: this window draws no page behind the dialog)
 */
@Composable
internal fun CallContactsSurface(content: @Composable () -> Unit) {
    val store: SettingsStore = koinInject()
    val settings by store.settings.collectAsState()
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    DialerTheme(darkTheme = dark, pureBlack = settings.pureBlack, textScale = settings.textScale) {
        // Quiet glass, as SMS's AppSurface: the long press menu's pane (dialogGlass) for every pane (the user, 2026-11-01).
        val look = rememberGlassLook(MaterialTheme.colorScheme, settings.glass, quiet = true, liquidZones = true)
        // Text and icons take the theme's colour in every window: without it
        // Compose draws them black, unreadable on a dark ground.
        // Settings' Left-handed, as DialerSurface provides it.
        CompositionLocalProvider(
            LocalGlass provides look,
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            LocalLeftHanded provides settings.leftHanded
        ) {
            content()
        }
    }
}
