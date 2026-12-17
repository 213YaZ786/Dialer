package com.yaz.dialer.data.settings

import android.content.Context
import com.yaz.dialer.core.call.ScreeningPrefs
import com.yaz.dialer.core.common.writeTextAtomically
import com.yaz.dialer.core.update.UpdateMode
import com.yaz.dialer.data.contacts.ContactDisplayPreferences
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** When the caller's name is read out while the phone rings. */
@Serializable
enum class AnnounceMode { OFF, HEADPHONES, ALWAYS }

/**
 * The side the thumb's main actions sit on: END for a right hand (the default), START for a left hand. FlorisBoard's
 * one-handed side, as it is; Settings keeps it as [Settings.leftHanded] and [Settings.oneHandedMode] reads it back.
 * https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/ime/onehanded/OneHandedMode.kt#OneHandedMode
 */
enum class OneHandedMode {
    START,
    END;
}

@Serializable
data class Settings(
    /** To call back cards already shown once (CallBacks.key), so each shows once. */
    val callBackSeen: Set<String> = emptySet(),
    /**
     * What happens when a newer version is out, checked once when the app
     * opens. Installing by default: the first launch page says so, and that
     * this one request is the app's only use of the internet.
     */
    val updates: UpdateMode = UpdateMode.INSTALL,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** True black instead of dark grey in dark mode. */
    val pureBlack: Boolean = false,
    /** Zones and floating controls in liquid glass, over a soft light in the wallpaper's colours. */
    val glass: Boolean = true,
    /** Answer and Hang up in the theme's primary and error colours instead of green and red. */
    val materialCallButtons: Boolean = false,
    /** Answer, the video call's controls, the dialpad button and Recents' call buttons on the left thumb's side. */
    val leftHanded: Boolean = false,
    /** Multiplier on every text style, one of the steps in ui.theme.TEXT_SCALES. */
    val textScale: Float = 1f,
    /** Index of the tab shown last, so the app reopens where it was left. */
    val lastTab: Int = 0,
    /** The first launch page was closed. */
    val welcomeSeen: Boolean = false,
    /** Numbers not in the contacts ring without a sound; the call still shows and can be answered. */
    val silenceUnknown: Boolean = false,
    /** Calls whose number the network found faked are turned away; they still show in Recents. */
    val blockSpoofed: Boolean = true,
    /** The app's picture in the recent apps screen stays blank: no calls nor contacts to be seen there. */
    val hideInRecents: Boolean = true,
    /** Calls with a hidden number are turned away; they still show in Recents. */
    val blockHidden: Boolean = false,
    /** Turning the phone face down stops the ringing. */
    val flipToSilence: Boolean = true,
    /** The caller's name read out while the phone rings. */
    val announce: AnnounceMode = AnnounceMode.OFF,
    /** Vibrates when the person called picks up: InCallVibrationHandler's KEY_VIBRATE_OUTGOING. */
    val vibrateOnAnswer: Boolean = true,
    /**
     * The other in-call switches of LineageOS's sound_settings.xml, off by default as there: Do Not Disturb while a
     * call goes on (InCallDndHandler's KEY_ENABLE_DND), vibrate on call waiting, on hang up, at the 45 second mark of
     * every minute (InCallVibrationHandler's KEY_VIBRATE_CALL_WAITING, KEY_VIBRATE_HANGUP, KEY_VIBRATE_45SECS).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/res/xml/sound_settings.xml#incall_category_key
     */
    val enableDndInCall: Boolean = false,
    val vibrateCallWaiting: Boolean = false,
    val vibrateHangup: Boolean = false,
    val vibrate45Secs: Boolean = false,
    /**
     * Where the user left the dialpad button, as fractions of the room it
     * moves in (0 to 1 across, 0 to 1 down); below 0, its usual place.
     */
    val dialpadX: Float = -1f,
    val dialpadY: Float = -1f,
    /** The little show of the dialpad button moving was seen. */
    val dialpadHintSeen: Boolean = false,
    /**
     * Calls from the ranges kept for sales calls are turned away, on unless the user turned it off
     * (Google's Phone filters spam calls by default too).
     */
    val blockSalesCalls: Boolean = true,
    /** Numbers the user said are not sales calls: they ring, whatever the range. Never in Android's blocked list. */
    val salesAllowed: Set<String> = emptySet(),
    /** Held keys 2 to 9 of the dialpad call these numbers. */
    val speedDial: Map<Int, String> = emptyMap(),
    /** Name format of the contacts: first name first (PRIMARY) or last name first, ContactDisplayPreferences. */
    val displayOrder: ContactDisplayPreferences.DisplayOrder = ContactDisplayPreferences.DisplayOrder.PRIMARY,
    /** Sort order of the contacts: by first name (BY_PRIMARY) or by last name, ContactDisplayPreferences. */
    val sortOrder: ContactDisplayPreferences.SortOrder = ContactDisplayPreferences.SortOrder.BY_PRIMARY,
    /**
     * LineageOS InCallUI's ALWAYS_SHOW_INTERNATIONAL_CALL_ON_WIFI_WARNING ("Show warning every time"), null until the
     * international call warning is first answered (InternationalCallOnWifi reads its two defaults).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/telecomeventui/InternationalCallOnWifiDialogFragment.java#L77-L78
     */
    val alwaysShowInternationalCallOnWifiWarning: Boolean? = null,
    /**
     * When the frequently called were last cleared (ClearFrequentsDialog's confirmation), 0 never: Frequents.of
     * counts only the calls after it, the call history itself untouched.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/dialog/ClearFrequentsDialog.java#onCreateDialog
     */
    val frequentsClearedAt: Long = 0
) {
    /** [leftHanded] as FlorisBoard's side: START for a left hand, END otherwise. */
    // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/ime/onehanded/OneHandedMode.kt#OneHandedMode
    val oneHandedMode: OneHandedMode get() = if (leftHanded) OneHandedMode.START else OneHandedMode.END
}

/**
 * Small preference file, plain JSON written atomically, like the other apps.
 * Nothing here is a secret, and none of it leaves the device.
 */
class SettingsStore(private val context: Context) {

    private val file = File(context.filesDir, "settings.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    // The screening choices are copied where a call before the first unlock can read them.
    init {
        ScreeningPrefs.keep(context, ScreeningPrefs.of(_settings.value))
    }

    val current: Settings get() = _settings.value

    private fun load(): Settings {
        if (!file.exists()) return Settings()
        return runCatching { json.decodeFromString<Settings>(file.readText()) }
            .getOrDefault(Settings())
    }

    fun update(transform: (Settings) -> Settings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        runCatching { file.writeTextAtomically(json.encodeToString(updated)) }
        ScreeningPrefs.keep(context, ScreeningPrefs.of(updated))
    }
}
