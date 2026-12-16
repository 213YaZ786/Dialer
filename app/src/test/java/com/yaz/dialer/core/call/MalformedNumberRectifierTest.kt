package com.yaz.dialer.core.call

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Requests.md point 63: LineageOS's UkRegionPrefixInInternationalFormatHandler, run on Android's own
 * PhoneNumberUtils (Robolectric: the plain JVM's android.jar has only stubs).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/precall/impl/UkRegionPrefixInInternationalFormatHandler.java#handle
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class MalformedNumberRectifierTest {

    @Test
    fun theZeroAfterPlus44IsRemoved() {
        assertEquals("+442079460958", MalformedNumberRectifier.rectify("+4402079460958"))
    }

    @Test
    fun formattingIsKeptAroundTheRemovedZero() {
        // The model drops the 0 only and copies every other character as it is.
        assertEquals("+44 () 20 7946 0958", MalformedNumberRectifier.rectify("+44 (0) 20 7946 0958"))
        assertEquals("+44  20 7946 0958", MalformedNumberRectifier.rectify("+44 0 20 7946 0958"))
        assertEquals("+44--20-7946-0958", MalformedNumberRectifier.rectify("+44-0-20-7946-0958"))
    }

    @Test
    fun postDialDigitsAreKept() {
        assertEquals("+442079460958,123", MalformedNumberRectifier.rectify("+4402079460958,123"))
    }

    @Test
    fun aWellFormedUkNumberIsUnchanged() {
        assertEquals("+442079460958", MalformedNumberRectifier.rectify("+442079460958"))
        assertEquals("+44 20 7946 0958", MalformedNumberRectifier.rectify("+44 20 7946 0958"))
    }

    @Test
    fun otherNumbersAreUnchanged() {
        assertEquals("+33612345678", MalformedNumberRectifier.rectify("+33612345678"))
        assertEquals("02079460958", MalformedNumberRectifier.rectify("02079460958"))
        assertEquals("00440207946", MalformedNumberRectifier.rectify("00440207946"))
        assertEquals("", MalformedNumberRectifier.rectify(""))
    }
}
