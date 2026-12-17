package com.yaz.dialer.feature.recents

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yaz.dialer.data.calllog.CallHistory
import com.yaz.dialer.ui.component.OneHandedMode
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.component.FloatingPane
import com.yaz.dialer.ui.component.PageGutter
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.rememberHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Calls deleted from Recents or a number's page wait a few seconds out of sight before the call log
 * is touched, so "Undo" only shows them again (Google Messages and Gmail do the same: the delete is
 * committed when the bar goes). Source: SMS's undo bar and its pending state
 * (https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/feature/conversations/ConversationsScreen.kt,
 * `swiped` and the AnimatedVisibility "Moved to Trash" / "Undo"), with the Material Snackbar timing of
 * a few seconds (https://m3.material.io/components/snackbar/guidelines); the delete itself is
 * [CallHistory.delete] (ContentResolver.delete on CallLog.Calls by `_ID`,
 * https://developer.android.com/reference/android/provider/CallLog.Calls).
 */
@Stable
class UndoDelete(private val history: CallHistory, private val scope: CoroutineScope) {
    /** Ids of the calls out of the list: waiting to be deleted, or just deleted until the log is read again. */
    var hidden by mutableStateOf(emptySet<Long>())
        private set

    /** The calls the bar can bring back; null when the bar is down. */
    var waiting by mutableStateOf<List<Long>?>(null)
        private set

    /** What the bar says; kept while the bar slides away. */
    var label by mutableStateOf("")
        private set

    private var timer: Job? = null

    fun delete(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        commit()
        hidden = hidden + ids
        waiting = ids.toList()
        label = if (ids.size == 1) "Call deleted" else "${ids.size} calls deleted"
        timer = scope.launch {
            delay(UNDO_MS)
            commit()
        }
    }

    fun undo() {
        timer?.cancel()
        val ids = waiting ?: return
        waiting = null
        hidden = hidden - ids.toSet()
    }

    /** Deletes for good what waits (a second delete, the bar's time, the screen left). */
    fun commit() {
        timer?.cancel()
        val ids = waiting ?: return
        waiting = null
        history.delete(ids)
        // The log is read again by its observer; should the delete have been refused, the calls come back.
        scope.launch {
            delay(1500)
            hidden = hidden - ids.toSet()
        }
    }

    private companion object {
        const val UNDO_MS = 5000L
    }
}

@Composable
fun rememberUndoDelete(history: CallHistory): UndoDelete {
    val scope = rememberCoroutineScope()
    val undo = remember(history) { UndoDelete(history, scope) }
    DisposableEffect(undo) { onDispose { undo.commit() } }
    return undo
}

/**
 * The bar itself, a pane of glass with the text and "Undo", at the bottom of its box. Source: SMS's
 * ConversationsScreen "Moved to Trash" bar (URL above the class).
 */
@Composable
fun BoxScope.UndoBar(undo: UndoDelete, bottom: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    // The main screen hears that an Undo bar is up, so its post call prompt gives way (DialerApp).
    val undoShown = LocalUndoShown.current
    val waiting = undo.waiting != null
    SideEffect { undoShown?.value = waiting }
    DisposableEffect(undoShown) { onDispose { undoShown?.value = false } }
    UndoPane(offer = if (undo.waiting != null) UndoOffer(undo.label, "Undo", undo::undo) else null, bottom = bottom, modifier = modifier)
}

/** Whether an Undo bar is up, for the screen that provides it (MainTabs); null where none asks. */
val LocalUndoShown = compositionLocalOf<MutableState<Boolean>?> { null }

/** What the pane offers: its line, its action's word, and what the action does. SMS's UndoOffer, with the word. */
class UndoOffer(val text: String, val action: String, val undo: () -> Any?)

/**
 * The pane itself, at the bottom of its box: the Undo bar's, and the main screen's post call prompt (DialerApp), its
 * words kept while it slides out. SMS's Undo pane, its TextButton the kit's QuietButton, its place the box's bottom
 * over [bottom] between the page's gutters.
 * https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/main/java/com/yaz/sms/feature/conversations/ConversationsScreen.kt#L677-L701
 * not ported: ime (the pane stands over the dock, no keyboard under it)
 * [shape]: the Undo bar's capsule; Material's ExtraLarge where the words may stand on two rows (the post call
 * prompt at a large font), so the rounding never cuts them.
 */
@Composable
fun BoxScope.UndoPane(
    offer: UndoOffer?,
    bottom: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = CircleShape
) {
    val rememberedHaptics = rememberHaptics()
    val undoWords = remember { arrayOfNulls<UndoOffer>(1) }
    if (offer != null) undoWords[0] = offer
    // The bar slides on the theme's default spatial spring, its fades the effects specs (in on the default one, out on
    // the fast one).
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
    // not ported: expressive (the theme's MotionScheme.expressive(), Theme.kt)
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = offer != null,
        enter = slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(motion.defaultEffectsSpec()),
        exit = slideOutVertically(motion.defaultSpatialSpec()) { it } + fadeOut(motion.fastEffectsSpec()),
        modifier = modifier.align(Alignment.BottomCenter).padding(bottom = bottom, start = PageGutter, end = PageGutter)
    ) {
        FloatingPane(shape = shape) {
            // One row while the words and the action fit; else the action goes under the words, centred, and the words
            // wrap whole (a long line, the 200 % font), as Material's Snackbar puts its action on a new line. Compose's
            // FlowRow, as the filter pills above Recents.
            // https://developer.android.com/develop/ui/compose/layouts/flow
            // The row as FlorisBoard's ImeUi row: the action laid after the words for END (a right hand) and before them
            // for START (Settings' Left-handed), the paddings trading sides with it.
            // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
            // not ported: OneHandedPanel, oneHandedModeScaleFactor and keyboardWeight (nothing is narrowed), the
            // portrait-only test, the Ltr provided around the row, SnyggBox, bottomOffset
            val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                itemVerticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(
                    start = if (oneHandedMode == OneHandedMode.START) 6.dp else 20.dp,
                    end = if (oneHandedMode == OneHandedMode.START) 20.dp else 6.dp,
                    top = 4.dp,
                    bottom = 4.dp
                )
            ) {
                val words: @Composable () -> Unit = {
                    Text(
                        undoWords[0]?.text.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
                if (oneHandedMode == OneHandedMode.END) words()
                QuietButton(onClick = {
                    rememberedHaptics.done()
                    offer?.undo?.invoke()
                }) { Text(undoWords[0]?.action.orEmpty()) }
                if (oneHandedMode == OneHandedMode.START) words()
            }
        }
    }
}
