package com.yaz.dialer.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

// Plain JUnit 4 on the JVM, as UpdatesTest: the dialpad button's place across the room, as MovableDialpadButton reads
// and stores it through invert, Mihon's Region.invert (1f - x when inverted horizontally).
// https://raw.githubusercontent.com/mihonapp/mihon/main/app/src/main/java/eu/kanade/tachiyomi/ui/reader/viewer/ViewerNavigation.kt#invert
class DialpadButtonMirrorTest {

    private val delta = 1e-6f

    @Test
    fun `right-handed, the fraction is kept as it is`() {
        assertEquals(0f, invert(0f, horizontal = false), delta)
        assertEquals(0.25f, invert(0.25f, horizontal = false), delta)
        assertEquals(1f, invert(1f, horizontal = false), delta)
    }

    @Test
    fun `left-handed, the fraction is mirrored across, the edges swapped and the middle kept`() {
        assertEquals(1f, invert(0f, horizontal = true), delta)
        assertEquals(0.75f, invert(0.25f, horizontal = true), delta)
        assertEquals(0.5f, invert(0.5f, horizontal = true), delta)
        assertEquals(0f, invert(1f, horizontal = true), delta)
    }

    @Test
    fun `inverted twice, the place comes back`() {
        listOf(0f, 0.1f, 0.33f, 0.5f, 0.9f, 1f).forEach { x ->
            assertEquals(x, invert(invert(x, horizontal = true), horizontal = true), delta)
        }
    }

    @Test
    fun `dropped left-handed, it stays under the finger and shows mirrored once the setting is off`() {
        val roomX = 1000f
        val dropped = 100f
        val stored = invert(dropped / roomX, horizontal = true)
        assertEquals(0.9f, stored, delta)
        // Shown left-handed: where the finger let it go.
        assertEquals(dropped, invert(stored, horizontal = true) * roomX, 1e-3f)
        // Setting off: the mirrored place, as far from the right edge as it was from the left.
        assertEquals(roomX - dropped, invert(stored, horizontal = false) * roomX, 1e-3f)
    }

    @Test
    fun `dropped right-handed, it shows mirrored once the setting is on`() {
        val roomX = 800f
        val dropped = 760f
        val stored = invert(dropped / roomX, horizontal = false)
        assertEquals(0.95f, stored, delta)
        assertEquals(roomX - dropped, invert(stored, horizontal = true) * roomX, 1e-3f)
    }

    @Test
    fun `no room across, the right edge fallback is stored mirrored left-handed`() {
        // MovableDialpadButton stores 1f when roomX is 0; left-handed that is the left edge.
        assertEquals(0f, invert(1f, horizontal = true), delta)
    }
}
