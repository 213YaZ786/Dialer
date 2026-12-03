package com.yaz.dialer.feature.favorites

import com.yaz.dialer.core.calllog.Frequents
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import com.yaz.dialer.core.call.Dialing
import com.yaz.dialer.core.dial.DialRequests
import com.yaz.dialer.core.dial.NumberActions
import com.yaz.dialer.core.dial.Numbers
import com.yaz.dialer.core.dial.People
import com.yaz.dialer.core.dial.Person
import com.yaz.dialer.core.dial.T9
import com.yaz.dialer.data.calllog.CallHistory
import com.yaz.dialer.data.contacts.PhoneBook
import com.yaz.dialer.data.settings.SettingsStore
import com.yaz.dialer.feature.call.AnswerGreen
import com.yaz.dialer.feature.contacts.NumberChooser
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yaz.dialer.feature.main.LocalTabScroll
import com.yaz.dialer.ui.component.ContactAvatar
import com.yaz.dialer.ui.component.EmptyZone
import com.yaz.dialer.ui.component.PillItem
import com.yaz.dialer.ui.component.PillMenu
import com.yaz.dialer.ui.component.PillMotion
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.component.rememberPillMenu
import com.yaz.dialer.ui.icon.AppIcons
import org.koin.compose.koinInject

/**
 * The people called in one tap: the favourites as large drops of glass,
 * then the people called most these last weeks, saved or not.
 * The header and the search belong to MainTabs (one for the three tabs, as Fossify Phone's
 * https://github.com/FossifyOrg/Phone activity_main.xml main_menu): this tab filters with its [query] and
 * draws under the header by [padding], as Contacts' Page(...).
 */
@Composable
fun FavoritesScreen(
    query: String, padding: PaddingValues, onOpenNumber: (String) -> Unit,
    // The phone's contacts and call log as the stores read them; a screenshot test gives fixed ones here, the phone's
    // stores being empty on the JVM, as Contacts' ListScreen takes `all`.
    entries: List<com.yaz.dialer.core.dial.PhoneEntry> = koinInject<PhoneBook>().entries.collectAsState().value,
    calls: List<com.yaz.dialer.core.calllog.CallEntry> = koinInject<CallHistory>().entries.collectAsState().value
) {
    val book: PhoneBook = koinInject()
    val history: CallHistory = koinInject()
    val settings: SettingsStore = koinInject()
    LaunchedEffect(Unit) {
        book.refresh()
        history.refresh()
    }
    val prefs by settings.settings.collectAsState()
    val people = remember(entries) { People.of(entries) }
    val favorites = remember(people) { people.filter { it.starred } }
    val frequents = remember(calls, people) { Frequents.of(calls, people, System.currentTimeMillis()) }
    val context = LocalContext.current

    // The query of the one search; a frequent number is found by its digits, a saved one by its name too.
    val shownFavorites = remember(favorites, query) { People.search(favorites, query) }
    val shownFrequents = remember(frequents, query) {
        if (query.isBlank()) frequents else {
            val digits = query.filter(Char::isDigit)
            frequents.filter { f ->
                f.person?.let { People.search(listOf(it), query).isNotEmpty() } == true ||
                    (digits.length >= 2 && f.number.filter(Char::isDigit).contains(digits))
            }
        }
    }

    val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    // The scroll state goes up to MainTabs: the header's drag and the dock's drag scroll this list.
    val handUp = LocalTabScroll.current
    LaunchedEffect(grid) { handUp?.invoke(grid) }
    if (favorites.isEmpty() && frequents.isEmpty()) {
        // Each empty state one line, on the kit's EmptyZone (an empty message draws nothing), as Frontr's views say only
        // their state (requests.md point 42; Suite U2). No action: a favourite is starred in Contacts.
        EmptyZone(
            title = "No favorites yet",
            message = "",
            icon = AppIcons.Star,
            modifier = Modifier.fillMaxSize().padding(padding)
        )
        return
    }
    if (shownFavorites.isEmpty() && shownFrequents.isEmpty()) {
        EmptyZone(
            title = "No one found",
            message = "",
            icon = AppIcons.Search,
            modifier = Modifier.fillMaxSize().padding(padding)
        )
        return
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyVerticalGrid(
            state = grid,
            columns = GridCells.Adaptive(150.dp),
            modifier = Modifier.widthIn(max = 672.dp).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(shownFavorites, key = { "fav/${it.id}" }) { person ->
                val digit = prefs.speedDial.entries.firstOrNull { (_, n) -> person.numbers.any { T9.clean(n) == it.digits } }?.key
                FavoriteTile(person, digit, onOpen = { onOpenNumber(person.number) })
            }
            if (shownFrequents.isNotEmpty()) {
                item(key = "frequent-heading", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "Frequently called",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 8.dp, top = 12.dp)
                    )
                }
                // Tiles in the same grid as the favourites, smaller: never cut, never off screen.
                items(shownFrequents, key = { "frequent/${it.number}" }) { frequent ->
                    FrequentTile(
                        name = frequent.person?.name ?: Numbers.format(context, frequent.number),
                        photo = frequent.person?.photo,
                        known = frequent.person != null,
                        calls = frequent.calls,
                        number = frequent.number,
                        onOpen = { onOpenNumber(frequent.number) }
                    )
                }
            }
        }
    }
}

/** Someone called often: a smaller tile of glass; a tap calls, a long press offers the rest (no swipe: it would fight the tabs' pager). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FrequentTile(name: String, photo: String?, known: Boolean, calls: Int, number: String, onOpen: () -> Unit) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val dial: DialRequests = koinInject()
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    // The press sinks the tile, a scale: the theme's fast spatial spring (Suite U19).
    val sink by animateFloatAsState(if (pressed) 0.94f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "sink")
    val menu = rememberPillMenu()
    fun call() {
        haptics.firm()
        if (!Dialing.call(context, number)) dial.open(number)
    }
    Box(menu.tracker) {
    // A tile on the page: Material 3's extra large corner (ShapeDefaults,
    // https://developer.android.com/reference/kotlin/androidx/compose/material3/ShapeDefaults).
    val shape = ShapeDefaults.ExtraLarge
    ZoneSurface(
        shape = shape,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = sink
                scaleY = sink
            }
            .clip(shape)
            .combinedClickable(
                interactionSource = press,
                indication = null,
                onClickLabel = "Call",
                onLongClickLabel = "More",
                onClick = ::call,
                onLongClick = menu::open
            )
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp)) {
            ContactAvatar(if (known) name else null, photo, 48.dp, look = com.yaz.dialer.ui.component.rememberLook(number).value)
            Spacer(Modifier.height(8.dp))
            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Text(
                if (calls == 1) "1 call" else "$calls calls",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    PillMenu(
        menu,
        listOfNotNull(
            PillItem(AppIcons.Call, "Call", PillMotion.BOUNCE, AnswerGreen) { call() },
            PillItem(AppIcons.Message, "Send a message", PillMotion.WIGGLE) { NumberActions.message(context, number) },
            PillItem(AppIcons.Recents, "Calls", PillMotion.BOUNCE) { onOpen() },
            if (!known) PillItem(AppIcons.PersonAdd, "Add to contacts", PillMotion.BOUNCE) { NumberActions.addContact(context, number) } else null
        )
    )
    }
}

/** A favourite: their face large on a pane of glass. A tap calls them, a long press offers the rest. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteTile(person: Person, speedDigit: Int?, onOpen: () -> Unit) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val dial: DialRequests = koinInject()
    val menu = rememberPillMenu()
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    // The press sinks the tile, a scale: the theme's fast spatial spring (Suite U19).
    val sink by animateFloatAsState(if (pressed) 0.94f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "sink")
    var choosing by remember { mutableStateOf(false) }
    fun call() {
        if (person.numbers.size > 1) {
            haptics.tick()
            choosing = true
            return
        }
        haptics.firm()
        if (!Dialing.call(context, person.number)) dial.open(person.number)
    }
    if (choosing) {
        NumberChooser(person, onDismiss = { choosing = false }) { number ->
            choosing = false
            haptics.firm()
            if (!Dialing.call(context, number)) dial.open(number)
        }
    }
    Box(Modifier.then(menu.tracker)) {
        val shape = ShapeDefaults.ExtraLarge
        ZoneSurface(
            shape = shape,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = sink
                    scaleY = sink
                }
                .clip(shape)
                .combinedClickable(
                    interactionSource = press,
                    indication = null,
                    onClickLabel = "Call",
                    onLongClickLabel = "More",
                    onClick = ::call,
                    onLongClick = menu::open
                )
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 22.dp, horizontal = 10.dp)) {
                Box {
                    ContactAvatar(person.name, person.photo, 88.dp, look = person.look)
                    if (speedDigit != null) {
                        // The badge is 26 dp at least and grows with the digit's line (200 % font), kept round:
                        // measured with TextMeasurer (https://developer.android.com/develop/ui/compose/text/measure-text-layout).
                        val badgeStyle = MaterialTheme.typography.labelLarge
                        val measurer = rememberTextMeasurer()
                        val density = LocalDensity.current
                        val badge = remember(badgeStyle, density) {
                            val digit = measurer.measure("9", badgeStyle, softWrap = false, maxLines = 1).size
                            with(density) { maxOf(26.dp, maxOf(digit.width, digit.height).toDp() + 4.dp) }
                        }
                        ZoneSurface(shape = CircleShape, accent = true, modifier = Modifier.align(Alignment.BottomEnd).defaultMinSize(badge, badge)) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(speedDigit.toString(), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(person.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
        PillMenu(
            menu,
            listOf(
                PillItem(AppIcons.Call, "Call", PillMotion.BOUNCE, AnswerGreen) { call() },
                PillItem(AppIcons.Message, "Send a message", PillMotion.WIGGLE) { NumberActions.message(context, person.number) },
                PillItem(AppIcons.Recents, "Calls", PillMotion.BOUNCE) { onOpen() },
                // Favourites are set in Contacts (one job each): the menu opens the person there.
                PillItem(AppIcons.Person, "Open in Contacts", PillMotion.BOUNCE) { NumberActions.openContact(context, person.id) }
            )
        )
    }
}
