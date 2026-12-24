package com.yaz.dialer.screenshot

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.test.performClick
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.feature.dialpad.DialpadScreen
import com.yaz.dialer.navigation.MainTabs
import com.yaz.dialer.navigation.TopDestination
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.component.keypadKeySide
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * Requests.md points 113, 114, 115 and 118, each behaviour proved on its attribute, drawn on the app's own composables
 * in DialpadBehaviourTest's frame (firstFrame: the app's theme, look and ground), the window's size, its font scale and
 * "Glass effects" set before the content as ScreenshotBase's captureEdge sets them: Voicemail and SOS the same with a
 * number on the clipboard and no Paste (dialpad_view_unthemed.xml's digits paste through Android's own long press), one
 * line at 200 % on 360 dp; Backspace one look with a key (deleteButton's btn_dialpad_key), SOS one look with Voicemail
 * (the kit's QuietButton); the keys filling the room they are given (dialpad.xml's rows of weight 1) on a phone held
 * sideways (layout-land/dialpad_fragment.xml) and at 200 %, today's size on a phone; no hint on an empty dialpad
 * (digits_hint gone), the refused contacts' one line and one action (new_permission_no_search), the hint card's one line.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/DialpadScreenshotTest.kt
 * not ported: DialpadScreenshotTest's pictures (platform: each point's own attribute is asserted here)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class DialpadLayoutBehaviourTest : ScreenshotBase() {

    private fun allow() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.CALL_PHONE
        )
    }

    private val savedFontScale = RuntimeEnvironment.getFontScale()

    @After
    fun fontBack() {
        if (RuntimeEnvironment.getFontScale() != savedFontScale) RuntimeEnvironment.setFontScale(savedFontScale)
    }

    // The side of a key the keypad takes today, read in the frame (keypadKeySide).
    private var natural: Dp = Dp.Unspecified

    // firstFrame's frame, the window's [qualifiers], [fontScale] and [glass] set first.
    private fun firstFrame(
        qualifiers: String = "w411dp-h914dp-420dpi",
        fontScale: Float = 1f,
        glass: Boolean = true,
        body: @Composable () -> Unit
    ) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        RuntimeEnvironment.setFontScale(fontScale)
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                DialerTheme(darkTheme = false, dynamicColor = false) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, glass, quiet = true, liquidZones = true)
                    CompositionLocalProvider(
                        LocalGlass provides look,
                        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                        LocalLeftHanded provides false
                    ) {
                        natural = keypadKeySide()
                        Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) { body() }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun pad(
        typed: String,
        qualifiers: String = "w411dp-h914dp-420dpi",
        fontScale: Float = 1f,
        glass: Boolean = true
    ) {
        val log = Calls.log(compose.activity.packageName)
        firstFrame(qualifiers, fontScale, glass) { DialpadScreen(initial = typed, onClose = {}, entries = Calls.people, calls = log) }
    }

    private fun key(digit: Char) = hasContentDescription(digit.toString()) and hasClickAction()
    // Its word, or its icon alone named for TalkBack when the word does not fit at 14 sp.
    private val voicemail = (hasText("Voicemail") or hasContentDescription("Voicemail")) and hasClickAction()
    private val sos = hasContentDescription("Emergency call", substring = true)
    private val backspace = hasContentDescription("Delete") and hasClickAction()
    private val callButton = hasContentDescription("Call") and hasClickAction()
    private val list = hasScrollToIndexAction()
    private val keys = "123456789*0#".toList()

    // Unclipped: a node laid past the window keeps its whole size (boundsInRoot is clipped to the window).
    private fun bounds(matcher: SemanticsMatcher): Rect = compose.onNode(matcher).fetchSemanticsNode().let { Rect(it.positionInRoot, it.size.toSize()) }

    private fun window(): Rect = compose.onRoot().fetchSemanticsNode().boundsInRoot

    private fun assertInside(what: String, rect: Rect, window: Rect) {
        val slack = 0.5f
        assertTrue("$what is not laid out: $rect", rect.width > 0f && rect.height > 0f)
        assertTrue(
            "$what at $rect lies outside the window $window",
            rect.left >= window.left - slack && rect.top >= window.top - slack &&
                rect.right <= window.right + slack && rect.bottom <= window.bottom + slack
        )
    }

    // A pixel of [node]'s picture at [x] from its start and half its height, as ARGB.
    private fun pixel(node: SemanticsNodeInteraction, x: Float, y: Float? = null): Int {
        val bitmap = node.captureToImage().asAndroidBitmap()
        return bitmap.getPixel(x.toInt().coerceIn(0, bitmap.width - 1), (y ?: (bitmap.height / 2f)).toInt().coerceIn(0, bitmap.height - 1))
    }

    private fun assertSameColour(what: String, expected: Int, actual: Int, tolerance: Int = 0) {
        val channels = listOf(24, 16, 8, 0).map { shift -> abs(((expected shr shift) and 0xff) - ((actual shr shift) and 0xff)) }
        assertTrue(
            "$what: ${Integer.toHexString(actual)} is not ${Integer.toHexString(expected)} (channels off by $channels)",
            channels.all { it <= tolerance }
        )
    }

    private fun px(dp: Dp): Float = dp.value * compose.activity.resources.displayMetrics.density

    // ---- Point 113.

    // A button or a pill of the row: a role of Button or a click.
    private fun buttonsOnTheRowOf(row: Rect): List<SemanticsNode> {
        val nodes = compose.onAllNodes(SemanticsMatcher("a button") { node ->
            node.config.getOrNull(SemanticsProperties.Role) == Role.Button || node.config.getOrNull(SemanticsActions.OnClick) != null
        }).fetchSemanticsNodes()
        return nodes.filter { it.boundsInRoot.center.y in row.top..row.bottom }
    }

    @Test
    fun aNumberOnTheClipboardMovesNothing() {
        allow()
        pad("")
        val voicemailBefore = bounds(voicemail)
        val sosBefore = bounds(sos)
        compose.activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", "+33 6 12 34 56 78"))
        pad("")
        compose.onAllNodesWithText("Paste").assertCountEquals(0)
        assertEquals(voicemailBefore, bounds(voicemail))
        assertEquals(sosBefore, bounds(sos))
        val row = Rect(0f, minOf(voicemailBefore.top, sosBefore.top), window().right, maxOf(voicemailBefore.bottom, sosBefore.bottom))
        assertEquals("the row holds ${buttonsOnTheRowOf(row).map { it.config }}", 2, buttonsOnTheRowOf(row).size)
    }

    @Test
    fun voicemailAndSosOnOneLineAt200() {
        allow()
        pad("", qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2f)
        val voicemailAt = bounds(voicemail)
        val sosAt = bounds(sos)
        assertTrue("Voicemail $voicemailAt and SOS $sosAt are not side by side", voicemailAt.right <= sosAt.left)
        assertEquals("Voicemail $voicemailAt and SOS $sosAt are not on one line", voicemailAt.center.y, sosAt.center.y, 1f)
        assertInside("SOS", sosAt, window())
        assertInside("Voicemail", voicemailAt, window())
    }

    // ---- Point 114.

    @Test
    fun plainBackspaceIsAKey() {
        allow()
        pad("5", glass = false)
        // Near the top of each circle, above its glyph and its digit.
        val keyNode = compose.onNode(key('5'))
        val keyColour = pixel(keyNode, bounds(key('5')).width / 2f, bounds(key('5')).height * 0.08f)
        val deleteColour = pixel(compose.onNode(backspace), bounds(backspace).width / 2f, bounds(backspace).height * 0.08f)
        assertSameColour("Backspace's container is not a key's", keyColour, deleteColour)
    }

    // Glass off, the pills' pixels at 8 dp inside their start compared; glass on, the glass samples the ground under it,
    // which changes along the row, so what each pane adds to the ground just before it (4 dp outside its start) is
    // compared.
    private fun sosLikeVoicemail(glass: Boolean) {
        allow()
        pad("", glass = glass)
        val inside = px(8.dp)
        if (!glass) {
            val voicemailColour = pixel(compose.onNode(voicemail), inside)
            val sosColour = pixel(compose.onNode(sos), inside)
            assertSameColour("SOS's container is not Voicemail's (glass off)", voicemailColour, sosColour)
            return
        }
        val root = compose.onRoot().captureToImage().asAndroidBitmap()
        val added = listOf(voicemail, sos).map { matcher ->
            val at = compose.onNode(matcher).fetchSemanticsNode().boundsInRoot
            val pane = root.getPixel((at.left + inside).toInt(), at.center.y.toInt())
            val ground = root.getPixel((at.left - px(4.dp)).toInt(), at.center.y.toInt())
            listOf(16, 8, 0).map { shift -> ((pane shr shift) and 0xff) - ((ground shr shift) and 0xff) }
        }
        assertTrue(
            "SOS's pane adds ${added[1]} to the ground, Voicemail's ${added[0]} (glass on)",
            added[0].zip(added[1]).all { (a, b) -> abs(a - b) <= 2 }
        )
    }

    @Test
    fun sosLikeVoicemailPlain() = sosLikeVoicemail(glass = false)

    @Test
    fun sosLikeVoicemailGlass() = sosLikeVoicemail(glass = true)

    // ---- Point 115.

    @Test
    fun sidewaysKeepsEverythingInside() {
        allow()
        pad("56", qualifiers = "w780dp-h360dp-land-xhdpi")
        val window = window()
        keys.forEach { assertInside("key $it", bounds(key(it)), window) }
        assertInside("the call button", bounds(callButton), window)
        assertInside("Delete", bounds(backspace), window)
        val rows = compose.onAllNodes(hasClickAction() and hasAnyAncestor(list)).fetchSemanticsNodes()
        assertTrue("no match row", rows.isNotEmpty())
        assertInside("the first match row", rows.first().let { Rect(it.positionInRoot, it.size.toSize()) }, window)
    }

    @Test
    fun font200KeepsTheMatchesARow() {
        allow()
        pad("56", qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2f)
        val window = window()
        keys.forEach { assertInside("key $it", bounds(key(it)), window) }
        assertInside("the call button", bounds(callButton), window)
        assertInside("Delete", bounds(backspace), window)
        val rows = compose.onAllNodes(hasClickAction() and hasAnyAncestor(list)).fetchSemanticsNodes()
        assertTrue("no match row", rows.isNotEmpty())
        val row = rows.maxOf { it.size.height.toFloat() }
        val matches = bounds(list).height
        assertTrue("the matches are $matches px, a row $row px", matches >= row)
    }

    @Test
    fun phoneKeysKeepTodaysSide() {
        allow()
        pad("")
        assertEquals(px(natural), bounds(key('5')).width, 0.5f)
        assertEquals(px(natural), bounds(key('5')).height, 0.5f)
    }

    // ---- Point 118.

    @Test
    fun emptyDialpadHasNoHint() {
        allow()
        pad("")
        compose.onAllNodesWithText("Type a number or a name").assertCountEquals(0)
    }

    @Test
    fun refusedContactsAskOneLineOneAction() {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_CALL_LOG, Manifest.permission.CALL_PHONE)
        shadowOf(compose.activity.application).denyPermissions(Manifest.permission.READ_CONTACTS)
        pad("")
        val title = compose.onAllNodesWithText("Find your contacts as you type", useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(1, title.size)
        val button = compose.onAllNodes(hasText("Allow contacts") and hasClickAction()).fetchSemanticsNodes()
        assertEquals(1, button.size)
        val pane = Rect(0f, title.single().boundsInRoot.top, window().right, button.single().boundsInRoot.bottom)
        val texts = compose.onAllNodes(SemanticsMatcher("a text") { it.config.getOrNull(SemanticsProperties.Text) != null }, useUnmergedTree = true)
            .fetchSemanticsNodes().filter { it.boundsInRoot.center.y in pane.top..pane.bottom }
            .flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }
        assertEquals(listOf("Find your contacts as you type", "Allow contacts"), texts)
    }

    // ---- Point 192: the call permission refused for good.

    // Android's answer to the request in front, a second after it was asked: refused.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/ui/component/PermissionAskTest.kt#answer
    private fun refuse(permission: String) {
        val shadow = shadowOf(compose.activity)
        val request = shadow.peekNextStartedActivity()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        shadow.receiveResult(
            request, Activity.RESULT_OK,
            Intent()
                .putExtra("android.content.pm.extra.REQUEST_PERMISSIONS_NAMES", arrayOf(permission))
                .putExtra("android.content.pm.extra.REQUEST_PERMISSIONS_RESULTS", intArrayOf(PackageManager.PERMISSION_DENIED))
        )
        shadow.clearNextStartedActivities()
        compose.waitForIdle()
    }

    @Test
    fun callRefusedTwiceOpensTheSettingsDialog() {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS)
        shadowOf(compose.activity.application).denyPermissions(Manifest.permission.CALL_PHONE)
        val manager = shadowOf(compose.activity.packageManager)
        manager.setShouldShowRequestPermissionRationale(Manifest.permission.CALL_PHONE, true)
        pad("0612345678")
        compose.onNode(callButton).performClick()
        refuse(Manifest.permission.CALL_PHONE)
        compose.onAllNodesWithText("Open settings").assertCountEquals(0)
        manager.setShouldShowRequestPermissionRationale(Manifest.permission.CALL_PHONE, false)
        compose.onNode(callButton).performClick()
        refuse(Manifest.permission.CALL_PHONE)
        compose.onAllNodesWithText("Open settings").assertCountEquals(1)
    }

    @Test
    fun hintCardIsOneLine() {
        allow()
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = false, lastTab = TopDestination.FAVORITES.ordinal) }
        val log = Calls.log(compose.activity.packageName)
        firstFrame { MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = log, contacts = Calls.people) }
        compose.mainClock.advanceTimeBy(1500L)
        compose.onAllNodesWithText("Hold the dialpad button to move it").assertCountEquals(1)
        compose.onAllNodesWithText("The dialpad button moves").assertCountEquals(0)
        compose.onAllNodesWithText("Hold it, then slide it").assertCountEquals(0)
    }

    // ---- Point 170: a list cut by a zone fades at that edge, bottom as well as top.

    // The ink of one pixel row of [bitmap]: the spread of its luminance from one pixel to the next (a row of ground has
    // none, its halos' soft light changes too slowly to count).
    private fun ink(bitmap: android.graphics.Bitmap, y: Int): Double {
        val lum = (0 until bitmap.width).map { x ->
            val c = bitmap.getPixel(x, y)
            0.299 * ((c shr 16) and 0xff) + 0.587 * ((c shr 8) and 0xff) + 0.114 * (c and 0xff)
        }
        return Math.sqrt(lum.zipWithNext { a, b -> (b - a) * (b - a) }.average())
    }

    // DialpadScreenshotTest's matches typed ("56"), on a window too short for them: with more rows beyond the
    // bottom edge the last 16 dp above the digits row fade, with none the list stays whole to it.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/DialpadScreenshotTest.kt
    @Test
    fun matchesFadeAtTheirBottomEdge() {
        allow()
        pad("5", qualifiers = "w411dp-h640dp-420dpi")
        val rest = compose.onNode(list).captureToImage().asAndroidBitmap()
        val band = px(16.dp).toInt()
        val restBand = (rest.height - band until rest.height).maxOf { ink(rest, it) }
        val restAll = (0 until rest.height).maxOf { ink(rest, it) }
        assertTrue("the rest of the list shows no ink in its last 16 dp: $restBand of $restAll", restBand > 0.0)
        // Scrolled away from rest, rows lie beyond the bottom edge: the cut edge's last pixel row is the ground.
        compose.onNode(list).performScrollToIndex(Calls.people.size - 1)
        // Moved on by a line, so a row's words lie across that edge, not the room under them in its capsule.
        compose.onNode(list).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -px(32.dp)) }
        compose.waitForIdle()
        val away = compose.onNode(list).captureToImage().asAndroidBitmap()
        val awayAll = (0 until away.height).maxOf { ink(away, it) }
        val edge = ink(away, away.height - 1)
        assertTrue("the last pixel row keeps $edge of ink, the list's most is $awayAll", edge <= 0.1 * awayAll)
        val above = (away.height - 2 * band until away.height - band).maxOf { ink(away, it) }
        assertTrue("the 16 dp above the band hold no ink: $above", above > edge)
    }
}
