package com.yaz.dialer.ui.theme

import com.yaz.dialer.ui.component.ReadableMinSize
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * No text under 14 sp outside the call screen (requests.md point 4, Suite U1, ui-rules.md): the floor is the kit's
 * ReadableMinSize, Material 3's BodyMediumSize
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/TypeScaleTokens.kt#BodyMediumSize
 * Two checks: every role of the app's typography, the fifteen of Material's Typography
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Typography.kt#Typography
 * as Frontr's Type.kt sets its small styles
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/theme/Type.kt#Typography
 * and a grep of the app's sources for a size written by hand (fontSize or minFontSize = N.sp) under the floor. The
 * call screen (feature/call) keeps its sizes for its own point and is left out of the grep.
 */
class TextSizeFloorTest {

    @Test
    fun everyStyleOfTheTypographyIsAtLeast14sp() {
        val t = DialerTypography
        val styles = mapOf(
            "displayLarge" to t.displayLarge, "displayMedium" to t.displayMedium, "displaySmall" to t.displaySmall,
            "headlineLarge" to t.headlineLarge, "headlineMedium" to t.headlineMedium, "headlineSmall" to t.headlineSmall,
            "titleLarge" to t.titleLarge, "titleMedium" to t.titleMedium, "titleSmall" to t.titleSmall,
            "bodyLarge" to t.bodyLarge, "bodyMedium" to t.bodyMedium, "bodySmall" to t.bodySmall,
            "labelLarge" to t.labelLarge, "labelMedium" to t.labelMedium, "labelSmall" to t.labelSmall
        )
        val under = styles.filter { (_, style) -> !style.fontSize.isSp || style.fontSize.value < ReadableMinSize.value }
            .map { (name, style) -> "$name ${style.fontSize}" }
        assertTrue("under ${ReadableMinSize}: $under", under.isEmpty())
    }

    @Test
    fun noSizeWrittenByHandUnder14spOutsideTheCallScreen() {
        val sources = File("src/main/java/com/yaz/dialer")
        assertTrue("the sources are read from the module's folder", sources.isDirectory)
        val handSet = Regex("""\b(?:fontSize|minFontSize)\s*=\s*(\d+(?:\.\d+)?)\.sp\b""")
        val under = sources.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filterNot { it.invariantSeparatorsPath.contains("/feature/call/") }
            .flatMap { file ->
                file.readLines().withIndex().flatMap { (i, line) ->
                    handSet.findAll(line)
                        .filter { it.groupValues[1].toFloat() < ReadableMinSize.value }
                        .map { "${file.invariantSeparatorsPath}:${i + 1}: ${line.trim()}" }
                }
            }
            .toList()
        assertTrue(under.joinToString("\n"), under.isEmpty())
    }
}
