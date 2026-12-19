package com.yaz.dialer.feature.settings

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Vibrator
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yaz.dialer.BuildConfig
import com.yaz.dialer.R
import com.yaz.dialer.core.call.SystemCallScreen
import com.yaz.dialer.core.dial.SalesCalls
import com.yaz.dialer.core.network.CellWatch
import com.yaz.dialer.core.network.Protocol
import com.yaz.dialer.core.system.AdvancedProtection
import com.yaz.dialer.core.update.StoreLink
import com.yaz.dialer.core.update.UpdateMode
import com.yaz.dialer.core.update.Updates
import com.yaz.dialer.data.contacts.ContactDisplayPreferences.DisplayOrder
import com.yaz.dialer.data.contacts.ContactDisplayPreferences.SortOrder
import com.yaz.dialer.data.settings.AnnounceMode
import com.yaz.dialer.ui.component.OneHandedMode
import com.yaz.dialer.data.settings.PreferredSimStore
import com.yaz.dialer.data.settings.PrefixAction
import kotlinx.coroutines.launch
import com.yaz.dialer.data.settings.ThemeMode
import com.yaz.dialer.feature.main.Setup
import com.yaz.dialer.feature.main.SetupStep
import com.yaz.dialer.feature.main.rememberSetup
import com.yaz.dialer.navigation.LocalReadableInset
import com.yaz.dialer.navigation.WidthClass
import com.yaz.dialer.ui.component.BoldButton
import com.yaz.dialer.ui.component.FloatingFrame
import com.yaz.dialer.ui.component.FloatingTop
import com.yaz.dialer.ui.component.ChoiceDialog
import com.yaz.dialer.ui.component.GlassSwitch
import com.yaz.dialer.ui.component.PageGutter
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.SettingsActionTile
import com.yaz.dialer.ui.component.SettingsFoldedSections
import com.yaz.dialer.ui.component.SettingsHeaderSpacer
import com.yaz.dialer.ui.component.SettingsListDetail
import com.yaz.dialer.ui.component.SettingsSection
import com.yaz.dialer.ui.component.SettingsSectionTitle
import com.yaz.dialer.ui.component.SettingsSwitchTile
import com.yaz.dialer.ui.component.SettingsTile
import com.yaz.dialer.ui.component.SettingsTileGrid
import com.yaz.dialer.ui.component.ZoneAlertDialog
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.protectionColor
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.theme.TEXT_SCALES
import com.yaz.dialer.ui.theme.textScaleLabel
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

private enum class OpenDialog { NONE, THEME, TEXT_SIZE, UPDATES, ANNOUNCE, NOT_SALES, PREFIXES, ADD_PREFIX, SORT_ORDER, DISPLAY_ORDER, REMEMBERED_SIMS }

/** The groups of settings: folded one under another on a phone, a list and the open one's page on a wide window. */
private val CALLS = SettingsSection("calls", "Calls", AppIcons.Call)
private val NETWORK = SettingsSection("network", "Network security", AppIcons.Lock)
private val PHONE = SettingsSection("phone", "Phone", AppIcons.Smartphone)
private val APPEARANCE = SettingsSection("appearance", "Appearance", AppIcons.Palette)
private val ABOUT = SettingsSection("about", "About", AppIcons.Info)
private val SECTIONS = listOf(CALLS, NETWORK, PHONE, APPEARANCE, ABOUT)

/**
 * A section's tiles: the switches first, then what opens something. About alone starts with what opens something, so
 * that Guide stays its first tile ahead of the update source switch. Ported from Frontr's sectionTiles
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#sectionTiles
 */
private fun sectionTiles(
    which: SettingsSection,
    tiles: Map<SettingsSection, List<SettingsSwitchTile>>,
    actions: Map<SettingsSection, List<SettingsActionTile>>
): List<SettingsTile> =
    if (which == ABOUT) actions[which].orEmpty() + tiles[which].orEmpty()
    else tiles[which].orEmpty() + actions[which].orEmpty()

/**
 * Settings as tiles. One name per setting, the same on its tile, in its title (TalkBack) and in its dialog (requests.md
 * point 6). Updates as Frontr's SettingsScreen places them: the "Update by itself" tile is the logic of the update kit's
 * UpdateSourceRow (Store present, both read again when the app comes back), the Updates choice only while the app
 * updates itself, as Contacts' Settings (requests.md point 10 there).
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#SettingsScreen
 * not ported: UpdateSourceRow (the kit's ListItem row does not fit a grid of tiles: its logic lives in the "self" tile,
 * as Frontr's), haptics.toggle in the self tile's onChange (the kit's SwitchTileView already gives the toggle's haptic),
 * storageBytes, imageCacheBytes, offlineBytes, offlineCount, measureStorage, exporter, importer, notifier,
 * notificationPermission, downloadNotificationPermission, askForDownloadNotifications, onNotifyChange, redditLinksOn,
 * mutedStore, message (Frontr's media, storage, subreddits, notifications and links: Dialer has none of them),
 * setup.leftText (no count on the guide's tile, the user 2026-11-08), tileId and SettingsTileDialogs (a tile's long
 * press does its tap, no pane of text), dockRoom and dockPadding (Settings is no tab of a dock here).
 */
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenHelplines: () -> Unit = {}, onOpenCallStats: () -> Unit = {}, viewModel: SettingsViewModel = koinViewModel()) {
    val settings by viewModel.settings.collectAsState()
    val prefixes by viewModel.prefixes.collectAsState()
    val setup = rememberSetup()
    val region = rememberPrefixRegion()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var dialog by rememberSaveable { mutableStateOf(OpenDialog.NONE) }
    var sectionId by rememberSaveable { mutableStateOf(CALLS.id) }
    val section = SECTIONS.first { it.id == sectionId }
    // On a phone every section starts folded; the one open stays open across a turn of the screen.
    var openId by rememberSaveable { mutableStateOf("") }
    val openSection = SECTIONS.firstOrNull { it.id == openId }
    // The page's scroll, held here so a drag on the header drives it (FloatingFrame's `scroll`): the folded
    // list on a phone, the chosen section's page on a wide window (it starts at the top again for each section).
    val compactScroll = rememberScrollState()
    val detailScroll = rememberSaveable(sectionId, saver = androidx.compose.foundation.ScrollState.Saver) {
        androidx.compose.foundation.ScrollState(0)
    }

    val cell: CellWatch = koinInject()
    val sims by cell.sims.collectAsState()
    val rememberedSimsTile = rememberedSimsTile { dialog = OpenDialog.REMEMBERED_SIMS }
    // Android's Advanced Protection decides two of the switches when it is on.
    val strict = remember { AdvancedProtection.isOn(context) }
    val byAndroid = "On while Android's Advanced Protection is on."
    // Only where the country keeps ranges for sales calls.
    val country = remember { SalesCalls.country(context) }
    val salesHere = country in SalesCalls.countries
    // Quick responses: shown when an activity answers the model's intent (Telecom's editor).
    val quickResponseSettings = remember { canShowQuickResponseSettings(context) }
    // Store can be installed while the app is away, so both are read again when the app comes back.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#SettingsScreen
    var present by remember { mutableStateOf(StoreLink.present(context)) }
    var own by remember { mutableStateOf(StoreLink.selfUpdates(context)) }
    DisposableEffect(Unit) {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                present = StoreLink.present(context)
                own = StoreLink.selfUpdates(context)
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val tiles: Map<SettingsSection, List<SettingsSwitchTile>> = mapOf(
        CALLS to listOfNotNull(
            SettingsSwitchTile(
                id = "silence", name = "Silence unknown", title = "Silence unknown", icon = AppIcons.VolumeOff,
                summary = "Numbers not in your contacts ring without sound.",
                checked = settings.silenceUnknown, onChange = viewModel::setSilenceUnknown
            ),
            SettingsSwitchTile(
                id = "spoofed", name = "Faked numbers", title = "Faked numbers", icon = AppIcons.Report,
                summary = if (strict) byAndroid else "Calls your carrier finds faked are rejected.",
                checked = settings.blockSpoofed || strict, enabled = !strict, onChange = viewModel::setBlockSpoofed
            ),
            SettingsSwitchTile(
                id = "hidden", name = "Hidden numbers", title = "Hidden numbers", icon = AppIcons.VisibilityOff,
                summary = if (strict) byAndroid else "Calls without a number are rejected.",
                checked = settings.blockHidden || strict, enabled = !strict, onChange = viewModel::setBlockHidden
            ),
            if (salesHere) SettingsSwitchTile(
                id = "sales", name = "Sales calls", title = "Sales calls", icon = AppIcons.NotificationsOff,
                summary = "Numbers reserved for cold calls are rejected, unless saved in your contacts.",
                checked = settings.blockSalesCalls, onChange = viewModel::setBlockSalesCalls
            ) else null,
            SettingsSwitchTile(
                id = "flip", name = "Flip to silence", title = "Flip to silence", icon = AppIcons.ScreenRotation,
                summary = "Turn the phone face down to stop the ringing.",
                checked = settings.flipToSilence, onChange = viewModel::setFlipToSilence
            ),
        ) + incallTiles(settings, viewModel, context),
        APPEARANCE to listOf(
            // Hidden under a light theme, where it does nothing (Frontr's appearanceTiles, the kit's isVisible).
            // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#SettingsScreen
            SettingsSwitchTile(
                id = "black", name = "Pure black", title = "Pure black", icon = AppIcons.Night,
                summary = "Black background in dark mode.",
                checked = settings.pureBlack, enabled = settings.themeMode != ThemeMode.LIGHT,
                onChange = viewModel::setPureBlack
            ),
            SettingsSwitchTile(
                id = "recents", name = "Hide in recents", title = "Hide in recents", icon = AppIcons.History,
                summary = "Dialer's preview stays blank in recent apps.",
                checked = settings.hideInRecents, onChange = viewModel::setHideInRecents
            ),
            SettingsSwitchTile(
                id = "glass", name = "Glass effects", title = "Glass effects", icon = AppIcons.Sparkles,
                summary = "Buttons and panes in liquid glass.",
                checked = settings.glass, onChange = viewModel::setGlass
            ),
            SettingsSwitchTile(
                id = "callbuttons", name = "Material You call buttons", title = "Material You call buttons", icon = AppIcons.Palette,
                summary = "Answer and Hang up in your theme's colours.",
                checked = settings.materialCallButtons, onChange = viewModel::setMaterialCallButtons
            ),
            SettingsSwitchTile(
                id = "lefthanded", name = "Left-handed", title = "Left-handed", icon = AppIcons.SwipeLeft,
                summary = "",
                checked = settings.leftHanded, onChange = viewModel::setLeftHanded
            )
        ),
        ABOUT to listOf(
            // Without Store the app always updates itself: the tile is not drawn (enabled false hides it, the kit's
            // isVisible), the Updates choice says how. Frontr's "self" tile:
            // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#SettingsScreen
            SettingsSwitchTile(
                id = "self", name = "Update by itself", title = "Update by itself", icon = AppIcons.Update,
                summary = when {
                    !present -> "Store is not installed"
                    !own -> "Store updates this app"
                    else -> "Turn off to let Store update Dialer"
                },
                checked = !present || own, enabled = present,
                onChange = { on ->
                    StoreLink.setSelfUpdates(context, on)
                    own = on
                }
            )
        )
    )

    // What opens a choice, a page or a link: tiles of the same grid, the value as the second line, only for a live value
    // (a count, a choice, a state), as Frontr's tiles; a tile that opens Android's or the carrier's page has its title alone.
    // https://raw.githubusercontent.com/213YaZ786/Frontr/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#SettingsScreen
    val actions: Map<SettingsSection, List<SettingsActionTile>> = mapOf(
        CALLS to listOfNotNull(
            // Numbers said to be no sales call (from Recents): kept here, never in Android's blocked list. Hidden while
            // the sales call filter is off or absent, as a setting whose parent is off (the kit's isVisible).
            if (salesHere && settings.blockSalesCalls && settings.salesAllowed.isNotEmpty()) {
                val count = settings.salesAllowed.size
                SettingsActionTile(
                    id = "notSales", name = "Not sales calls", title = "Not sales calls", icon = AppIcons.CheckCircle,
                    value = "$count number" + (if (count > 1) "s" else ""),
                    summary = "$count number" + (if (count > 1) "s" else "") + " always ring.",
                    onClick = { dialog = OpenDialog.NOT_SALES }
                )
            } else null,
            // Starts of numbers the user blocks or silences (added from a number's page or here).
            SettingsActionTile(
                id = "prefixes", name = "Blocked prefixes", title = "Blocked prefixes", icon = AppIcons.Dialpad,
                value = if (prefixes.isEmpty()) "None" else "${prefixes.size} prefix" + (if (prefixes.size > 1) "es" else ""),
                summary = "The start of numbers you block or silence",
                onClick = { dialog = OpenDialog.PREFIXES }
            ),
            rememberedSimsTile,
            // LineageOS's helplines of the SIM's country, a page of their own (the model's HelplineActivity, opened from
            // its Dialer's settings).
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/HelplineActivity.java#HelplineActivity
            // not ported: HelplineActivity (feature/helplines/HelplinesScreen.kt ports it; here only its way in)
            SettingsActionTile(
                id = "helplines", name = "Helplines", title = "Helplines", icon = AppIcons.Support,
                value = "", summary = "",
                onClick = onOpenHelplines
            ),
            // LineageOS's call statistics, a page of their own (the model's CallStatsFragment, opened from its Dialer's
            // main menu), after the helplines.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsFragment.java#CallStatsFragment
            // not ported: CallStatsFragment (feature/callstats/CallStatsScreen.kt ports it; here only its way in)
            SettingsActionTile(
                id = "callStats", name = "Call statistics", title = "Call statistics", icon = AppIcons.BarChart,
                value = "", summary = "",
                onClick = onOpenCallStats
            ),
            SettingsActionTile(
                id = "announce", name = "Announce caller", title = "Announce caller", icon = AppIcons.Speaker,
                value = announceLabel(settings.announce), summary = announceLabel(settings.announce),
                onClick = { dialog = OpenDialog.ANNOUNCE }
            ),
            // LineageOS's quick responses preference, before its blocked numbers: Telecom's own editor of the texts a
            // ringing call is declined with. Hidden when nothing answers its intent.
            if (quickResponseSettings) {
                SettingsActionTile(
                    id = "quickResponses", name = "Quick responses", title = "Quick responses", icon = AppIcons.Message,
                    value = "", summary = "",
                    onClick = { open(context, quickResponseSettingsIntent()) }
                )
            } else null,
            SettingsActionTile(
                id = "blocked", name = "Blocked numbers", title = "Blocked numbers", icon = AppIcons.Block,
                value = "", summary = "",
                onClick = { open(context, context.getSystemService(TelecomManager::class.java).createManageBlockedNumbersIntent()) }
            )
        ),
        NETWORK to run {
            // Each SIM's protection only informs, so it is no tile: without onClick the kit's SettingsTileGrid draws it
            // after the section's tiles as a plain centred line, its name and level, then its networks (SettingsTileText,
            // as Frontr's version and Thanks).
            val simTiles = if (sims.isEmpty()) {
                listOf(
                    SettingsActionTile(
                        id = "nosim", name = "SIM", title = "No SIM", icon = AppIcons.NoSim,
                        value = "No SIM", summary = ""
                    )
                )
            } else sims.mapIndexed { index, sim ->
                val protection = sim.protection
                SettingsActionTile(
                    id = "sim$index", name = sim.name, title = "${sim.name}, ${protection.label}", icon = AppIcons.SimCard,
                    value = protection.label,
                    summary = buildString {
                        append("Calls on ${sim.voice.label}")
                        if (sim.data != Protocol.NONE && sim.data != sim.voice) append(", data on ${sim.data.label}")
                    },
                    iconTint = protectionColor(protection)
                )
            }
            // Android's own 2G switch, named as Settings names it ("Allow 2G" and its summary): an installed app cannot
            // read it (getAllowedNetworkTypesForReason needs READ_PRIVILEGED_PHONE_STATE), so the tile states no level,
            // the SIMs' network icon beside the SIM tiles, and opens Android's screens.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Settings/lineage-23.0/src/com/android/settings/network/telephony/Enable2gPreferenceController.java#updateState
            simTiles + SettingsActionTile(
                id = "2g", name = "2G", title = "2G", icon = AppIcons.SignalCellularAlt,
                value = "", summary = "",
                onClick = { openFirst(context, "android.settings.CELLULAR_NETWORK_SECURITY", android.provider.Settings.ACTION_NETWORK_OPERATOR_SETTINGS, android.provider.Settings.ACTION_WIRELESS_SETTINGS) }
            )
        },
        PHONE to listOf(
            SettingsActionTile(
                id = "forwarding", name = "Call settings", title = "Call settings", icon = AppIcons.PhoneForwarded,
                value = "", summary = "",
                onClick = { open(context, Intent(TelecomManager.ACTION_SHOW_CALL_SETTINGS)) }
            ),
            SettingsActionTile(
                id = "accounts", name = "SIMs and accounts", title = "SIMs and accounts", icon = AppIcons.Smartphone,
                value = "", summary = "",
                onClick = { open(context, Intent(TelecomManager.ACTION_CHANGE_PHONE_ACCOUNTS)) }
            ),
            SettingsActionTile(
                id = "voicemail", name = "Voicemail", title = "Voicemail", icon = AppIcons.Voicemail,
                value = "", summary = "",
                onClick = { open(context, Intent(TelephonyManager.ACTION_CONFIGURE_VOICEMAIL)) }
            ),
            SettingsActionTile(
                id = "ringtone", name = "Ringtone", title = "Ringtone", icon = AppIcons.MusicNote,
                value = "", summary = "",
                onClick = { open(context, Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)) }
            ),
            SettingsActionTile(
                id = "accessibility", name = "Accessibility", title = "Accessibility", icon = AppIcons.Headset,
                value = "", summary = "",
                onClick = { open(context, Intent(TelecomManager.ACTION_SHOW_CALL_ACCESSIBILITY_SETTINGS)) }
            )
        ),
        APPEARANCE to listOf(
            SettingsActionTile(
                id = "theme", name = "Theme", title = "Theme", icon = AppIcons.Brightness,
                value = themeLabel(settings.themeMode), summary = themeLabel(settings.themeMode),
                onClick = { dialog = OpenDialog.THEME }
            ),
            SettingsActionTile(
                id = "textSize", name = "Text size", title = "Text size", icon = AppIcons.FormatSize,
                value = textScaleLabel(settings.textScale),
                summary = textScaleLabel(settings.textScale) + ", on top of Android's font size",
                onClick = { dialog = OpenDialog.TEXT_SIZE }
            ),
            // The model's display options, their titles and the choice as summary (ListPreference's "%s"): how the
            // contacts are sorted and how their names read (ContactDisplayPreferences, read by the contacts tab).
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/res/xml/display_options_settings.xml
            SettingsActionTile(
                id = "sortBy", name = "Sort by", title = "Sort by", icon = AppIcons.Group,
                value = sortOrderLabel(settings.sortOrder), summary = sortOrderLabel(settings.sortOrder),
                onClick = { dialog = OpenDialog.SORT_ORDER }
            ),
            SettingsActionTile(
                id = "nameFormat", name = "Name format", title = "Name format", icon = AppIcons.Person,
                value = displayOrderLabel(settings.displayOrder), summary = displayOrderLabel(settings.displayOrder),
                onClick = { dialog = OpenDialog.DISPLAY_ORDER }
            )
        ),
        ABOUT to listOfNotNull(
            // No count of steps left: each tile of the guide says its own state (Frontr, the user 2026-11-08).
            SettingsActionTile(
                id = "guide", name = "Guide", title = "Guide", icon = AppIcons.Play,
                value = "", summary = "The welcome guide",
                onClick = {
                    viewModel.replayGuide()
                    onBack()
                }
            ),
            // Only while the app updates itself (no Store, or "Update by itself" on): with Store it does nothing.
            if (!present || own) SettingsActionTile(
                id = "updates", name = "Updates", title = "Updates", icon = AppIcons.ActionUpdate,
                value = updatesLabel(settings.updates), summary = updatesLabel(settings.updates),
                onClick = { dialog = OpenDialog.UPDATES }
            ) else null,
            // The source code is a tile that opens it; its value names the place, never a host.
            SettingsActionTile(
                id = "source", name = "Source code", title = "Source code", icon = AppIcons.Code,
                value = "GitHub", summary = "GitHub",
                onClick = { uriHandler.openUri("https://github.com/213YaZ786/Dialer") }
            ),
            // The version and Thanks open nothing, so they are no tiles: the kit's SettingsTileGrid draws them after the
            // tiles as plain centred text (SettingsTileText), as Frontr's About ends.
            // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#SettingsScreen
            SettingsActionTile(
                id = "version", name = "Dialer", title = "Dialer ${BuildConfig.VERSION_NAME}", icon = AppIcons.Info,
                value = BuildConfig.VERSION_NAME, summary = ""
            ),
            SettingsActionTile(
                id = "thanks", name = "Thanks", title = "Thanks", icon = AppIcons.Favorite,
                value = "", summary = "libphonenumber, SpamBlocker, Noto Animated Emoji, Lottie"
            )
        )
    )

    // A section's body: its tiles in sectionTiles' order (About's Guide first). The screening role's warning is above the
    // sections (ScreeningWarning), never inside one.
    val body: @Composable (SettingsSection) -> Unit = { which ->
        val list: List<SettingsTile> = sectionTiles(which, tiles, actions)
        // A tile's long press does its tap (the kit's TileFace, Modules 255bb15): no pane that only shows text.
        if (list.isNotEmpty()) SettingsTileGrid(list)
    }
    // One section's page: its name, then its body.
    val page: @Composable ColumnScope.(SettingsSection) -> Unit = { which ->
        SettingsSectionTitle(which.title)
        body(which)
    }

    // The window decides: a list and a page side by side from Medium up, as a phone held upright
    // keeps folded sections. The panes take the whole width, so the readable inset is dropped.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = WidthClass.of(maxWidth) != WidthClass.COMPACT
        CompositionLocalProvider(LocalReadableInset provides if (wide) 0.dp else LocalReadableInset.current) {
            // The title never moves (no scroll behaviour), the sections fade under it (softEdge); no back arrow, the
            // system back leaves; no large title and no status line (Frontr's point 50).
            // Ported from https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#SettingsScreen
            // not ported: Frontr's dockRoom and LocalDockPadding (Dialer's Settings is a page of its own, without the dock)
            FloatingFrame(
                bottom = 0.dp,
                scroll = if (wide) detailScroll else compactScroll,
                softEdge = true,
                // "Settings" small and centred on the top line: the sections start 16 dp under it.
                top = { FloatingTop("Settings") }
            ) { padding ->
                if (wide) {
                    // The warning above both panes, as the main screen's setup card sat above its list.
                    Column(Modifier.fillMaxSize()) {
                        val warned = setup.callScreenMissing || setup.screeningMissing
                        if (warned) SettingsHeaderSpacer(padding)
                        if (setup.callScreenMissing) CallScreenWarning(Modifier.align(Alignment.CenterHorizontally))
                        if (setup.screeningMissing) ScreeningWarning(setup, Modifier.align(Alignment.CenterHorizontally))
                        SettingsListDetail(
                            // SettingsListDetail adds its own 24 dp: 8 dp less in the header gives the 16.
                            padding = if (warned) PaddingValues() else PaddingValues(top = (padding.calculateTopPadding() - 8.dp).coerceAtLeast(0.dp)),
                            sections = SECTIONS,
                            section = section,
                            onSection = { sectionId = it.id },
                            detailScroll = detailScroll,
                            detail = { page(section) }
                        )
                    }
                } else {
                    // Scrolls at full width, rows pushed in by the readable inset, so the
                    // margins of a tablet scroll like the rest. See ReadableScroll.
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(compactScroll)
                            .padding(horizontal = LocalReadableInset.current)
                    ) {
                        SettingsHeaderSpacer(padding)
                        Spacer(Modifier.height(16.dp))
                        if (setup.callScreenMissing) CallScreenWarning(Modifier.align(Alignment.CenterHorizontally))
                        if (setup.screeningMissing) ScreeningWarning(setup, Modifier.align(Alignment.CenterHorizontally))
                        SettingsFoldedSections(SECTIONS, open = openSection, onOpen = { openId = it?.id.orEmpty() }, padding = padding) { which -> body(which) }
                        Spacer(Modifier.height(24.dp))
                        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                    }
                }
            }
        }
    }

    when (dialog) {
        OpenDialog.THEME -> ChoiceDialog(
            title = "Theme",
            options = ThemeMode.entries.map { it to themeLabel(it) },
            selected = settings.themeMode,
            onPick = viewModel::setTheme,
            onDismiss = { dialog = OpenDialog.NONE }
        )
        OpenDialog.TEXT_SIZE -> ChoiceDialog(
            title = "Text size",
            options = TEXT_SCALES.map { it to textScaleLabel(it) },
            selected = settings.textScale,
            onPick = viewModel::setTextScale,
            onDismiss = { dialog = OpenDialog.NONE }
        )
        OpenDialog.UPDATES -> ChoiceDialog(
            title = "Updates",
            options = UpdateMode.entries.map { it to updatesLabel(it) },
            selected = settings.updates,
            onPick = { mode ->
                viewModel.setUpdates(mode)
                // Installing needs Android's leave, asked when chosen.
                if (mode == UpdateMode.INSTALL && !Updates.canInstall(context)) Updates.allowInstalls(context)
            },
            onDismiss = { dialog = OpenDialog.NONE }
        )
        OpenDialog.ANNOUNCE -> ChoiceDialog(
            title = "Announce caller",
            options = AnnounceMode.entries.map { it to announceLabel(it) },
            selected = settings.announce,
            onPick = viewModel::setAnnounce,
            onDismiss = { dialog = OpenDialog.NONE }
        )
        OpenDialog.SORT_ORDER -> ChoiceDialog(
            title = "Sort by",
            options = SortOrder.entries.map { it to sortOrderLabel(it) },
            selected = settings.sortOrder,
            onPick = viewModel::setSortOrder,
            onDismiss = { dialog = OpenDialog.NONE }
        )
        OpenDialog.DISPLAY_ORDER -> ChoiceDialog(
            title = "Name format",
            options = DisplayOrder.entries.map { it to displayOrderLabel(it) },
            selected = settings.displayOrder,
            onPick = viewModel::setDisplayOrder,
            onDismiss = { dialog = OpenDialog.NONE }
        )
        OpenDialog.NOT_SALES -> ZoneAlertDialog(
            onDismissRequest = { dialog = OpenDialog.NONE },
            title = { Text("Not sales calls") },
            text = {
                // Each row as FlorisBoard's ImeUi row: Remove laid after the number for END (a right hand) and before it
                // for START (Settings' Left-handed), each keeping its own layout.
                // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
                // not ported: OneHandedPanel, oneHandedModeScaleFactor and keyboardWeight (nothing is narrowed), the
                // portrait-only test, the Ltr provided around the row, SnyggBox, bottomOffset
                val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
                // A long list scrolls inside the dialog, its buttons kept in reach (FadedEdgeBox).
                FadedEdgeBox {
                    settings.salesAllowed.sorted().forEach { number ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            val numberText: @Composable () -> Unit = {
                                Text(
                                    com.yaz.dialer.core.dial.Numbers.format(context, number),
                                    modifier = Modifier.weight(1f).padding(start = if (oneHandedMode == OneHandedMode.START) 8.dp else 0.dp)
                                )
                            }
                            if (oneHandedMode == OneHandedMode.END) numberText()
                            QuietButton(onClick = {
                                viewModel.removeSalesAllowed(number)
                                if (settings.salesAllowed.size <= 1) dialog = OpenDialog.NONE
                            }) { Text("Remove") }
                            if (oneHandedMode == OneHandedMode.START) numberText()
                        }
                    }
                }
            },
            confirmButton = { QuietButton(onClick = { dialog = OpenDialog.NONE }) { Text("Done") } }
        )
        OpenDialog.PREFIXES -> ZoneAlertDialog(
            onDismissRequest = { dialog = OpenDialog.NONE },
            title = { Text("Blocked prefixes") },
            text = {
                // The list keeps at least the tallest height it has had since the dialog opened, so a Remove never
                // shrinks the dialog, which Material's AlertDialogContent centres on its content's size, under the finger.
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AlertDialog.kt#AlertDialogContent
                // not ported: AlertDialogContent (the kit's ZoneAlertDialog is its port; only its sizing is read here)
                val density = androidx.compose.ui.platform.LocalDensity.current
                var tallest by remember { mutableStateOf(0.dp) }
                // A long list scrolls inside the dialog, its buttons kept in reach (FadedEdgeBox).
                FadedEdgeBox(
                    Modifier
                        .onSizeChanged { size -> with(density) { size.height.toDp() }.let { if (it > tallest) tallest = it } }
                        .heightIn(min = tallest)
                ) {
                    if (prefixes.isEmpty()) {
                        Text("None yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // Each row as FlorisBoard's ImeUi row: Remove laid after the prefix for END (a right hand) and before
                    // it for START (Settings' Left-handed), each keeping its own layout.
                    // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
                    // not ported: OneHandedPanel, oneHandedModeScaleFactor and keyboardWeight (nothing is narrowed), the
                    // portrait-only test, the Ltr provided around the row, SnyggBox, bottomOffset
                    val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
                    prefixes.forEach { rule ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            val ruleText: @Composable () -> Unit = {
                                Column(Modifier.weight(1f).padding(start = if (oneHandedMode == OneHandedMode.START) 8.dp else 0.dp)) {
                                    Text(rule.label)
                                    Text(
                                        if (rule.action == PrefixAction.BLOCK) "Block" else "Silence",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (oneHandedMode == OneHandedMode.END) ruleText()
                            QuietButton(onClick = { viewModel.removePrefix(rule.prefix) }) { Text("Remove") }
                            if (oneHandedMode == OneHandedMode.START) ruleText()
                        }
                    }
                }
            },
            confirmButton = { QuietButton(onClick = { dialog = OpenDialog.NONE }) { Text("Done") } },
            dismissButton = { QuietButton(onClick = { dialog = OpenDialog.ADD_PREFIX }) { Text("Add") } }
        )
        OpenDialog.ADD_PREFIX -> PrefixDialog(
            initial = "",
            region = region,
            onDismiss = { dialog = OpenDialog.PREFIXES },
            onSave = {
                viewModel.addPrefix(it)
                dialog = OpenDialog.PREFIXES
            }
        )
        // The remembered SIMs forgotten: the model's provider delete on its CONTENT_URI with no selection, off the main
        // thread, asked as RecentsScreen asks "Clear call history?" (its title, one line, the confirmation filled,
        // Cancel, touches refused under another app's window).
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/preferredsim/impl/PreferredSimFallbackProvider.java#delete
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#L350-L374
        // not ported: checkWriteContactsPermission, getCallingPackage, selection, selectionArgs (the app's own file, wiped whole)
        // not ported: undo, clearCallLog (the call history's own)
        OpenDialog.REMEMBERED_SIMS -> RememberedSimsDialog(onDismiss = { dialog = OpenDialog.NONE })
        OpenDialog.NONE -> Unit
    }
}

/**
 * The SIMs remembered per contact (point 81): the table read off the main thread, its count shown; the tile only with
 * more than one SIM able to call (TelecomManager's getCallCapablePhoneAccounts, the accounts the model's chooser lists)
 * or a table not empty. The model has no screen for them: its provider's delete without a selection wipes them all,
 * which the tile asks for. Its own function, as SettingsScreen's body is at the size Robolectric's instrumentation
 * still takes.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/preferredsim/impl/PreferredSimFallbackProvider.java#L107-L127
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/settings/SettingsScreen.kt#L286-L292
 * not ported: checkWriteContactsPermission, getCallingPackage, selection, selectionArgs (the app's own file, wiped whole)
 */
@Composable
private fun rememberedSimsTile(onClick: () -> Unit): SettingsActionTile? {
    val context = LocalContext.current
    val preferredSims: PreferredSimStore = koinInject()
    val rememberedSims by preferredSims.count.collectAsState()
    androidx.compose.runtime.LaunchedEffect(preferredSims) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { preferredSims.load() }
    }
    val callCapablePhoneAccounts = remember {
        runCatching {
            try {
                context.getSystemService(TelecomManager::class.java).callCapablePhoneAccounts.size
            } catch (e: SecurityException) {
                0
            }
        }.getOrDefault(0)
    }
    if (callCapablePhoneAccounts <= 1 && rememberedSims == 0) return null
    return SettingsActionTile(
        id = "rememberedSims", name = "Remembered SIMs", title = "Remembered SIMs", icon = AppIcons.SimCard,
        value = if (rememberedSims == 0) "None" else "$rememberedSims contact" + (if (rememberedSims > 1) "s" else ""),
        summary = "The SIM each contact is called with",
        onClick = onClick
    )
}

/**
 * The remembered SIMs forgotten: the model's provider delete on its CONTENT_URI with no selection, off the main thread,
 * asked as RecentsScreen asks "Clear call history?" (its title, one line, the confirmation filled, Cancel, touches
 * refused under another app's window).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/preferredsim/impl/PreferredSimFallbackProvider.java#L107-L127
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#L350-L374
 * not ported: checkWriteContactsPermission, getCallingPackage, selection, selectionArgs (the app's own file, wiped whole)
 * not ported: undo, clearCallLog, confirmClear (the call history's own)
 */
@Composable
private fun RememberedSimsDialog(onDismiss: () -> Unit) {
    val preferredSims: PreferredSimStore = koinInject()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    ZoneAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Forget the remembered SIMs?") },
        text = { Text("Each contact's SIM is asked again.") },
        confirmButton = {
            BoldButton(filled = true, onClick = {
                onDismiss()
                scope.launch(kotlinx.coroutines.Dispatchers.IO) { preferredSims.delete() }
            }) { Text("Forget") }
        },
        dismissButton = { QuietButton(onClick = onDismiss) { Text("Cancel") } },
        refuseObscuredTaps = true
    )
}

/**
 * The warning above the sections while another app is the caller ID and spam app, on every width, folded or not, laid
 * as the main screen's setup card sat above its list: a centred column of at most 520 dp straight on the page, its line,
 * then the button that runs the step. Only the button is a tap target. This is where a spam filter refused in the guide
 * is told (the guide never waits for it).
 * https://raw.githubusercontent.com/213YaZ786/Dialer/164e69f0ebde50bdcaf27add18370694cbdc39b0b2546fee2e187b2e207bd828/app/src/main/java/com/yaz/dialer/feature/main/SetupZone.kt#SetupZone
 * not ported: cardStep (the one step here is SetupStep.SCREENING, shown while setup.screeningMissing)
 * not ported: step.message, setup.warning (point 132)
 * not ported: skip, step.refuse (point 132)
 */
@Composable
private fun ScreeningWarning(setup: Setup, modifier: Modifier = Modifier) {
    val step = SetupStep.SCREENING
    SettingsWarning("Spam calls can ring", setup.action(step), onClick = { setup.run(step) }, modifier = modifier)
}

/**
 * The warning above the sections while Android's own Phone app is turned off: Telecom shows an emergency call there,
 * never in the default phone app, so such a call would have no screen. Its button opens that app's page in Android's
 * settings (SystemCallScreen.settingsIntent). Above the screening warning when both show.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/164e69f0ebde50bdcaf27add18370694cbdc39b0b2546fee2e187b2e207bd828/app/src/main/java/com/yaz/dialer/feature/main/SetupZone.kt#SetupZone
 */
@Composable
private fun CallScreenWarning(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    SettingsWarning(
        "An emergency call would show no screen", "Turn on Android's Phone app",
        onClick = { SystemCallScreen.openSettings(context) }, modifier = modifier
    )
}

/**
 * The form both warnings share, the setup card's: a centred column straight on the page, its title in the error
 * colour, its button.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/164e69f0ebde50bdcaf27add18370694cbdc39b0b2546fee2e187b2e207bd828/app/src/main/java/com/yaz/dialer/feature/main/SetupZone.kt#SetupZone
 */
@Composable
private fun SettingsWarning(title: String, action: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        // Laid on the page, so its words start at the page's one gutter.
        modifier = modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = PageGutter).padding(bottom = 22.dp)
    ) {
        // In the error colour: something that is not working, as the guide's tile shows it.
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoldButton(filled = true, onClick = onClick) { Text(action) }
        }
    }
}

/**
 * LineageOS's in-call switches, sound_settings.xml's incall_category_key in its order with cm_strings.xml's titles and
 * summary, in Settings' Calls section: Do Not Disturb during calls (onPreferenceChange below), vibrate on answer (the
 * switch Dialer had, its value kept), on call waiting, on hang up, every minute. The four vibrations only on a phone
 * with a vibrator, as SoundSettingsFragment's onCreatePreferences removes them (hasVibrator below). A function of its
 * own, as Frontr's appearanceTiles: SettingsScreen is near the size Robolectric's instrumentation can rewrite.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/res/xml/sound_settings.xml#incall_category_key
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/settings/SoundSettingsFragment.java#L122-L140
 * https://raw.githubusercontent.com/213YaZ786/Frontr/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#appearanceTiles
 * not ported: incall_category_key's PreferenceCategory (its switches join the Calls section), vibrateWhenRinging and
 * its listener (Android's own ringing vibration: Phone's Ringtone tile opens Android's sound settings)
 * not ported: appearanceTiles (Frontr's Appearance switches: only its way, the tiles built by a function of their own)
 */
@Composable
private fun incallTiles(
    settings: com.yaz.dialer.data.settings.Settings,
    viewModel: SettingsViewModel,
    context: Context
): List<SettingsSwitchTile> {
    val vibrator = remember { hasVibrator(context) }
    // The switch asked for while Android's access page is open, turned on when the screen comes back with the access
    // given; refused, it stays off. Changed in Android's settings, so read again each time the screen returns, as
    // Frontr's Settings reads its Reddit links state.
    // https://raw.githubusercontent.com/213YaZ786/Frontr/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#SettingsScreen
    // not ported: redditLinksOn, redditLinksEnabled, notificationsAllowed, notifier (point 131)
    var dndAsked by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        if (dndAsked) {
            dndAsked = false
            if (context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted) {
                viewModel.setEnableDndInCall(true)
            }
        }
        onPauseOrDispose { }
    }
    return listOfNotNull(
        SettingsSwitchTile(
            id = "dnd", name = stringResource(R.string.incall_enable_dnd_title),
            title = stringResource(R.string.incall_enable_dnd_title), icon = AppIcons.DoNotDisturbOn,
            summary = "", checked = settings.enableDndInCall,
            onChange = { newValue ->
                if (onPreferenceChange(context, newValue)) viewModel.setEnableDndInCall(newValue) else dndAsked = true
            }
        ),
        if (vibrator) SettingsSwitchTile(
            id = "vibrate", name = stringResource(R.string.incall_vibrate_outgoing_title),
            title = stringResource(R.string.incall_vibrate_outgoing_title), icon = AppIcons.Vibration,
            summary = "", checked = settings.vibrateOnAnswer, onChange = viewModel::setVibrateOnAnswer
        ) else null,
        if (vibrator) SettingsSwitchTile(
            id = "callWaiting", name = stringResource(R.string.incall_vibrate_call_waiting_title),
            title = stringResource(R.string.incall_vibrate_call_waiting_title), icon = AppIcons.PhoneInTalk,
            summary = "", checked = settings.vibrateCallWaiting, onChange = viewModel::setVibrateCallWaiting
        ) else null,
        if (vibrator) SettingsSwitchTile(
            id = "hangup", name = stringResource(R.string.incall_vibrate_hangup_title),
            title = stringResource(R.string.incall_vibrate_hangup_title), icon = AppIcons.CallEnd,
            summary = "", checked = settings.vibrateHangup, onChange = viewModel::setVibrateHangup
        ) else null,
        if (vibrator) SettingsSwitchTile(
            id = "vibrate45", name = stringResource(R.string.incall_vibrate_45_title),
            title = stringResource(R.string.incall_vibrate_45_title), icon = AppIcons.Timer,
            summary = stringResource(R.string.incall_vibrate_45_summary),
            checked = settings.vibrate45Secs, onChange = viewModel::setVibrate45Secs
        ) else null
    )
}

/**
 * LineageOS's SoundSettingsFragment#onPreferenceChange, its Do Not Disturb switch's branch: turned on without
 * Android's notification policy access, Android's access page opens and the switch stays off ("At this time, it is
 * unknown whether the user granted the permission"); otherwise the change is kept.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/settings/SoundSettingsFragment.java#onPreferenceChange
 * not ported: Settings.System.canWrite and its Toast, the vibrateWhenRinging and dtmfToneLength branches (Dialer
 * writes no Android system setting: the ringing vibration and the tone length are Android's sound settings), the
 * AlertDialog of incall_dnd_dialog_message, its Allow and Deny (no sentence explaining, Modules/ui-rules.md 1: the
 * switch opens the page its Allow opens)
 */
private fun onPreferenceChange(context: Context, newValue: Boolean): Boolean {
    val notificationManager = context.getSystemService(NotificationManager::class.java)
    if (newValue && !notificationManager.isNotificationPolicyAccessGranted) {
        val intent = Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        open(context, intent)

        // At this time, it is unknown whether the user granted the permission
        return false
    }
    return true
}

/**
 * Whether the device hardware has a vibrator: SoundSettingsFragment#hasVibrator.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/settings/SoundSettingsFragment.java#hasVibrator
 */
private fun hasVibrator(context: Context): Boolean {
    val vibrator = context.getSystemService(Vibrator::class.java)
    return vibrator != null && vibrator.hasVibrator()
}

/**
 * A dialog's long body: it scrolls as ChoiceDialog's list does, its height bound at 420 dp and verticalScroll inside the
 * dialog's text slot (which takes what is left above the buttons, so the buttons stay in reach), its top and its bottom
 * faded while more waits there with Android's FadedEdgeBox recipe: an offscreen layer, then a vertical gradient drawn
 * over the content with BlendMode.DstIn, here one per edge, only while the scroll can go that way.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/ChoiceDialog.kt#ChoiceDialog
 * https://raw.githubusercontent.com/android/snippets/main/compose/snippets/src/main/java/com/example/compose/snippets/graphics/GraphicsModifiersSnippets.kt#FadedEdgeBox
 * not ported: ChoiceDialog's ZoneAlertDialog, its icon, text, options, ZoneSurface rows and Tick (in app/src/main/java/com/yaz/dialer/ui/component/ChoiceDialog.kt#ChoiceDialog)
 * not ported: FadingLazyComments, ListCommentItem (platform: the snippet's preview content only)
 */
@Composable
internal fun FadedEdgeBox(
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit
) {
    val scrollState = rememberScrollState()
    Column(
        modifier
            .heightIn(max = 420.dp)
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                val fade = 24.dp.toPx()
                if (scrollState.canScrollBackward) {
                    drawRect(
                        brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = fade),
                        blendMode = BlendMode.DstIn
                    )
                }
                if (scrollState.canScrollForward) {
                    drawRect(
                        brush = Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - fade, endY = size.height),
                        blendMode = BlendMode.DstIn
                    )
                }
            }
            .verticalScroll(scrollState),
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = verticalArrangement,
        content = content
    )
}

private fun announceLabel(mode: AnnounceMode): String = when (mode) {
    AnnounceMode.OFF -> "Off"
    AnnounceMode.HEADPHONES -> "With headphones only"
    AnnounceMode.ALWAYS -> "Always"
}

/**
 * LineageOS Dialer's quick responses preference (Apache-2.0, The Android Open Source Project): its intent, Telecom's
 * ACTION_SHOW_RESPOND_VIA_SMS_SETTINGS, the editor of the texts a ringing call is declined with. The model adds the
 * preference whatever the phone; here the tile shows only when an activity resolves the intent (Intent's
 * resolveActivity), as the app hides a button whose target is missing.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/settings/DialerSettingsActivity.java#onCreatePreferences
 * not ported: displayOptions, soundSettings, callSettings, phoneAccountSettings, blockedCalls, addVoicemailSettings,
 * accessibilitySettings (the tiles already in Settings' sections: Contacts tab's display options, Phone's ringtone, call
 * settings, SIMs and accounts, voicemail and accessibility, Calls' blocked numbers), lookupSettings (no online caller
 * lookup, by choice), setIconSpaceReserved (Preference's layout: the kit's tiles)
 */
internal fun quickResponseSettingsIntent(): Intent {
    val quickResponseSettingsIntent = Intent(TelecomManager.ACTION_SHOW_RESPOND_VIA_SMS_SETTINGS)
    return quickResponseSettingsIntent
}

internal fun canShowQuickResponseSettings(context: Context): Boolean =
    quickResponseSettingsIntent().resolveActivity(context.packageManager) != null

/** The first of these Android screens the phone has: newer ones first, the general one last. */
private fun openFirst(context: Context, vararg actions: String) {
    for (action in actions) {
        if (runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
}

/** An Android settings screen; some phones leave one out, then nothing happens. */
private fun open(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

// The display options' entries, the model's words for its SortOrder and DisplayOrder values: display_options_sort_by_
// given_name and _family_name, display_options_view_given_name_first and _family_name_first (Apache-2.0, The Android
// Open Source Project); a label per value as themeLabel's.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contacts/displaypreference/res/values/strings.xml
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contacts/displaypreference/ContactDisplayPreferences.java#L104-L112
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contacts/displaypreference/ContactDisplayPreferences.java#L67-L74
// https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/settings/SettingsScreen.kt#themeLabel
private fun sortOrderLabel(sortOrder: SortOrder): String = when (sortOrder) {
    SortOrder.BY_PRIMARY -> "First name"
    SortOrder.BY_ALTERNATIVE -> "Last name"
}

private fun displayOrderLabel(displayOrder: DisplayOrder): String = when (displayOrder) {
    DisplayOrder.PRIMARY -> "First name first"
    DisplayOrder.ALTERNATIVE -> "Last name first"
}

private fun themeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> "Same as the system"
    ThemeMode.LIGHT -> "Light"
    ThemeMode.DARK -> "Dark"
}

// The tile's value and the dialog's choices, Frontr's words: "Install" fits a tile.
// https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/settings/SettingsScreen.kt#updatesLabel
private fun updatesLabel(mode: UpdateMode): String = when (mode) {
    UpdateMode.OFF -> "Off"
    UpdateMode.NOTIFY -> "Notify me"
    UpdateMode.INSTALL -> "Install"
}
