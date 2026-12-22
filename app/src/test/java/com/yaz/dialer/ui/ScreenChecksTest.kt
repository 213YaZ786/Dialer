package com.yaz.dialer.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// One test per rule of ScreenChecks: a faulty sample gives a finding of that rule, the healthy one none. The samples
// are measured as BoundsAssertions measures: the node's bounds and touch bounds on the drawn screen.
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/BoundsAssertions.kt#assertTouchWidthIsEqualTo
// not ported: assertTouchWidthIsEqualTo (platform: findings read, not asserted nodes)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class ScreenChecksTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var healthy by mutableStateOf(false)

    // The faulty sample, then the healthy one, on the same rule. [drawn] writes the screen's picture first.
    private fun assertRule(rule: String, drawn: Boolean = false, sample: @Composable (Boolean) -> Unit) {
        compose.activity.setContent { Box(Modifier.fillMaxSize()) { sample(healthy) } }
        assertTrue("$rule: nothing found on the faulty sample", found(rule, drawn))
        healthy = true
        assertFalse("$rule: found on the healthy sample", found(rule, drawn))
    }

    private fun found(rule: String, drawn: Boolean): Boolean {
        compose.waitForIdle()
        val picture = File.createTempFile("screen", ".png")
        if (drawn) {
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            picture.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } else {
            picture.delete()
        }
        val findings = screenFindings(picture.path)
        picture.delete()
        return findings.any { it.split(" | ")[1] == rule }
    }

    @Test
    fun gutter() = assertRule("gutter") { healthy ->
        Box(Modifier.fillMaxWidth().padding(horizontal = if (healthy) 16.dp else 0.dp).size(60.dp).clickable {})
    }

    // Foundation widens touch bounds to the view configuration's minimum, so the minimum is set to nothing here.
    @Test
    fun target() = assertRule("target") { healthy ->
        val current = LocalViewConfiguration.current
        val bare = object : ViewConfiguration by current {
            override val minimumTouchTargetSize: DpSize get() = DpSize.Zero
        }
        CompositionLocalProvider(LocalViewConfiguration provides bare) {
            Box(Modifier.padding(40.dp).size(if (healthy) 48.dp else 24.dp).clickable {})
        }
    }

    @Test
    fun label() = assertRule("label") { healthy ->
        Box(
            Modifier.padding(40.dp).size(60.dp).clickable {}
                .semantics { if (healthy) contentDescription = "Call" }
        )
    }

    @Test
    fun action() = assertRule("action") { healthy ->
        Box(
            Modifier.padding(40.dp).size(60.dp)
                .then(if (healthy) Modifier.clickable {} else Modifier)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = "Add"
                }
        )
    }

    @Test
    fun word() = assertRule("word") { healthy ->
        if (healthy) {
            Column {
                // A long word alone on its own line, and a hyphenated name broken at its hyphen.
                BasicText("Call Counterrevolutionaries", Modifier.widthIn(max = 150.dp))
                BasicText("Marie-Mo", Modifier.widthIn(max = 42.dp), style = TextStyle(fontSize = 14.sp))
            }
        } else {
            BasicText("Counterrevolutionaries", Modifier.widthIn(max = 60.dp))
        }
    }

    @Test
    fun cut() = assertRule("cut") { healthy ->
        BasicText(
            "Marie-Christine Delacroix",
            Modifier.widthIn(max = if (healthy) 300.dp else 60.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }

    @Test
    fun contrast() = assertRule("contrast", drawn = true) { healthy ->
        Box(Modifier.fillMaxSize().background(if (healthy) Color.White else Color(0xFF222222)).padding(40.dp)) {
            BasicText("Contrast", style = TextStyle(color = Color.Black, fontSize = 20.sp))
        }
    }

    // Roborazzi's composeDialog: the content set, the screen captured with its dialogs; then its contrast findings.
    // https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/WindowCaptureTest.kt#composeDialog
    @OptIn(ExperimentalRoborazziApi::class)
    private fun contrastFindings(content: @Composable () -> Unit): List<String> {
        compose.activity.setContent { content() }
        compose.waitForIdle()
        val picture = File.createTempFile("screen", ".png")
        picture.delete()
        captureScreenRoboImage(picture, RoborazziOptions(taskType = RoborazziTaskType.Record))
        assertTrue("no picture", picture.length() > 0)
        val findings = screenFindings(picture.path)
        picture.delete()
        return findings.filter { it.split(" | ")[1] == "contrast" }
    }

    // A dialog is its own window: its text read where Roborazzi draws it, not at the page's corner.
    // https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/WindowCaptureTest.kt#composeDialog
    @Test
    fun contrastInADialog() {
        val findings = contrastFindings {
            Column(Modifier.background(Color(0xFF222222)).fillMaxSize()) {
                Dialog(onDismissRequest = {}) {
                    Box(Modifier.size(200.dp, 120.dp).background(Color.White), contentAlignment = Alignment.Center) {
                        BasicText("Contrast", style = TextStyle(color = Color.Black, fontSize = 20.sp))
                    }
                }
            }
        }
        assertEquals(emptyList<String>(), findings)
    }

    // Over a gradient every exact colour is rare: the ground is still found.
    // https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/WindowCaptureTest.kt#composeDialog
    @Test
    fun contrastOnAGradient() {
        val findings = contrastFindings {
            Column(
                Modifier.background(Brush.horizontalGradient(listOf(Color(0xFF004040), Color(0xFF306060))))
                    .fillMaxSize()
                    .padding(40.dp)
            ) {
                BasicText("Contrast", style = TextStyle(color = Color.White, fontSize = 40.sp))
            }
        }
        assertEquals(emptyList<String>(), findings)
    }

    // A thin sign holds little of its button.
    // https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/WindowCaptureTest.kt#composeDialog
    @Test
    fun contrastOfAThinSign() {
        val findings = contrastFindings {
            Column(Modifier.background(Color.White).fillMaxSize().padding(40.dp)) {
                Box(Modifier.size(48.dp).clickable {}, contentAlignment = Alignment.Center) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(3) { Box(Modifier.size(4.dp).background(Color.Black, CircleShape)) }
                    }
                }
            }
        }
        assertEquals(emptyList<String>(), findings)
    }
}
