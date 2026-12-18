package com.yaz.dialer.feature.dialpad

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.yaz.dialer.core.dial.People
import com.yaz.dialer.core.dial.Person
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.feature.contacts.NumberChooser
import com.yaz.dialer.ui.theme.customColors
import com.yaz.dialer.ui.component.ContactAvatar
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.SearchPill
import com.yaz.dialer.ui.component.ZoneAlertDialog
import com.yaz.dialer.ui.component.softBottomEdge
import com.yaz.dialer.ui.component.softTopEdge
import androidx.compose.foundation.lazy.rememberLazyListState
import com.yaz.dialer.ui.icon.AppIcons

/**
 * Giving a key of the dialpad to someone: held from then on, it calls
 * them. Favourites first, then everyone, with a search. A person with one
 * number is taken at once; with several, each channel's [label] and number
 * are offered (DisambigDialog) and the tapped one is stored.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/DisambigDialog.java#insertOptions
 */
@Composable
fun SpeedDialDialog(digit: Int, people: List<Person>, onPick: (String) -> Unit, onDismiss: () -> Unit, label: (PhoneEntry) -> String = { "" }) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(people, query) { People.search(people, query) }
    // DisambigDialog.show: the speedDialUiItem whose channels are offered, kept by id across a rotation; dismiss brings
    // the list back. insertOptions: one option per channel, its label and its number (NumberChooser).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/DisambigDialog.java#insertOptions
    // not ported: insertOptions (in app/src/main/java/com/yaz/dialer/feature/contacts/ContactsScreen.kt#NumberChooser)
    var speedDialUiItem by rememberSaveable { mutableStateOf<Long?>(null) }
    val dialog = people.firstOrNull { it.id == speedDialUiItem }
    if (dialog != null) {
        NumberChooser(dialog, onDismiss = { speedDialUiItem = null }, title = dialog.name, label = label, onPick = onPick)
        return
    }
    ZoneAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Speed dial $digit") },
        text = {
            Column {
                Text(
                    "Choose who holding $digit calls.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                SearchPill(query, { query = it }, hint = "Search", modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                // The list keeps its 360 dp whatever matches, so the dialog, centred on its content's size as Material's
                // AlertDialogContent lays it out, never moves under typing; its text slot takes weight(1f, fill = false),
                // so a short window still gives the list only the room left. No match says so inside that room.
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AlertDialog.kt#AlertDialogContent
                // not ported: AlertDialogContent (the kit's ZoneAlertDialog is its port; only its sizing is read here)
                // fixed size: the dialog's height never follows the matches
                // Both cut edges fade while more waits beyond them (point 170); FadedEdgeBox scrolls a Column, so the
                // lazy list takes its two gradients from the kit's soft edges, driven by its own state.
                // https://raw.githubusercontent.com/android/snippets/main/compose/snippets/src/main/java/com/example/compose/snippets/graphics/GraphicsModifiersSnippets.kt#FadedEdgeBox
                val listState = rememberLazyListState()
                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .softTopEdge({ 0.dp }, { if (listState.canScrollBackward) 1f else 0f })
                        .softBottomEdge({ 0.dp }, { if (listState.canScrollForward) 1f else 0f }),
                    state = listState
                ) {
                    if (shown.isEmpty()) item(key = "none") {
                        Box(Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No one found", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    items(shown, key = { it.id }) { person ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                // A row inside a dialog: Material 3's large corner (ShapeDefaults,
                                // https://developer.android.com/reference/kotlin/androidx/compose/material3/ShapeDefaults).
                                .clip(ShapeDefaults.Large)
                                .clickable {
                                    // One number: taken at once; several: which one, asked first.
                                    if (person.numbers.distinctBy { it.number }.size > 1) speedDialUiItem = person.id
                                    else onPick(person.number)
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            ContactAvatar(person.name, person.photo, 40.dp, look = person.look)
                            Text(person.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(start = 12.dp))
                            if (person.starred) Icon(AppIcons.Star, contentDescription = null, tint = customColors().star.accent, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { QuietButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
