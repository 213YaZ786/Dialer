package com.yaz.dialer.feature.settings

import androidx.lifecycle.ViewModel
import com.yaz.dialer.core.call.PrefixRules
import com.yaz.dialer.core.update.UpdateMode
import com.yaz.dialer.data.contacts.ContactDisplayPreferences.DisplayOrder
import com.yaz.dialer.data.contacts.ContactDisplayPreferences.SortOrder
import com.yaz.dialer.data.contacts.ContactDisplayPreferencesImpl
import com.yaz.dialer.data.settings.BlockedPrefix
import com.yaz.dialer.data.settings.PrefixStore
import com.yaz.dialer.data.settings.AnnounceMode
import com.yaz.dialer.data.settings.Settings
import com.yaz.dialer.data.settings.SettingsStore
import com.yaz.dialer.data.settings.ThemeMode
import kotlinx.coroutines.flow.StateFlow

class SettingsViewModel(private val store: SettingsStore, private val prefixStore: PrefixStore) : ViewModel() {

    val settings: StateFlow<Settings> = store.settings
    val prefixes: StateFlow<List<BlockedPrefix>> = prefixStore.rules

    // Setters like the others (https://developer.android.com/topic/libraries/architecture/viewmodel).
    fun addPrefix(rule: BlockedPrefix) = prefixStore.update { PrefixRules.with(it, rule) }
    fun removePrefix(prefix: String) = prefixStore.update { PrefixRules.without(it, prefix) }

    fun setTheme(mode: ThemeMode) = store.update { it.copy(themeMode = mode) }
    fun setPureBlack(on: Boolean) = store.update { it.copy(pureBlack = on) }
    fun setGlass(on: Boolean) = store.update { it.copy(glass = on) }
    // As setGlass: https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/settings/SettingsViewModel.kt#setGlass
    fun setMaterialCallButtons(on: Boolean) = store.update { it.copy(materialCallButtons = on) }
    // As setGlass: https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/settings/SettingsViewModel.kt#setGlass
    fun setLeftHanded(on: Boolean) = store.update { it.copy(leftHanded = on) }
    fun setTextScale(scale: Float) = store.update { it.copy(textScale = scale) }
    fun setUpdates(mode: UpdateMode) = store.update { it.copy(updates = mode) }
    fun setSilenceUnknown(on: Boolean) = store.update { it.copy(silenceUnknown = on) }
    fun setBlockSpoofed(on: Boolean) = store.update { it.copy(blockSpoofed = on) }
    fun setHideInRecents(on: Boolean) = store.update { it.copy(hideInRecents = on) }
    fun setBlockHidden(on: Boolean) = store.update { it.copy(blockHidden = on) }
    fun setBlockSalesCalls(on: Boolean) = store.update { it.copy(blockSalesCalls = on) }
    // A setter like the others (https://developer.android.com/topic/libraries/architecture/viewmodel).
    fun removeSalesAllowed(number: String) =
        store.update { it.copy(salesAllowed = com.yaz.dialer.core.call.ScreeningRules.withAllowed(it.salesAllowed, number, false)) }
    fun setFlipToSilence(on: Boolean) = store.update { it.copy(flipToSilence = on) }
    fun setAnnounce(mode: AnnounceMode) = store.update { it.copy(announce = mode) }
    fun setVibrateOnAnswer(on: Boolean) = store.update { it.copy(vibrateOnAnswer = on) }
    // The in-call switches' setters, like the others (https://developer.android.com/topic/libraries/architecture/viewmodel).
    fun setEnableDndInCall(on: Boolean) = store.update { it.copy(enableDndInCall = on) }
    fun setVibrateCallWaiting(on: Boolean) = store.update { it.copy(vibrateCallWaiting = on) }
    fun setVibrateHangup(on: Boolean) = store.update { it.copy(vibrateHangup = on) }
    fun setVibrate45Secs(on: Boolean) = store.update { it.copy(vibrate45Secs = on) }
    // Setters like the others (https://developer.android.com/topic/libraries/architecture/viewmodel).
    fun replayGuide() = store.update { it.copy(welcomeSeen = false, dialpadHintSeen = false) }

    // Sort by and Name format, through the model's ContactDisplayPreferencesImpl setters (Apache-2.0, The Android Open
    // Source Project), backed by this store.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contacts/displaypreference/ContactDisplayPreferencesImpl.java#L57-L72
    private val contactDisplayPreferences = ContactDisplayPreferencesImpl(store)
    fun setSortOrder(sortOrder: SortOrder) = contactDisplayPreferences.setSortOrder(sortOrder)
    fun setDisplayOrder(displayOrder: DisplayOrder) = contactDisplayPreferences.setDisplayOrder(displayOrder)
}
