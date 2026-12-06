package com.yaz.dialer.feature.dialpad

import android.app.Application
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Requests.md point 29: the dialpad's match row as LineageOS Dialer's SearchContactViewHolder (Apache-2.0) binds it:
 * getLabel's type label (Phone.getTypeLabel, an empty custom label left empty), shouldShowPhoto's photo beside a
 * contact's first number only, getCallToAction's video call for a carrier's VT capable number.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/cp2/SearchContactViewHolder.java
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class SearchContactRowTest {

    private val resources = ApplicationProvider.getApplicationContext<Application>().resources

    @Test
    fun typeLabelsAreThePhoneBooks() {
        assertEquals("Mobile", getLabel(resources, Phone.TYPE_MOBILE, null))
        assertEquals("Work", getLabel(resources, Phone.TYPE_WORK, null))
        assertEquals("Home", getLabel(resources, Phone.TYPE_HOME, null))
    }

    @Test
    fun customTypeShowsItsOwnLabel() {
        assertEquals("Boat", getLabel(resources, Phone.TYPE_CUSTOM, "Boat"))
    }

    @Test
    fun customTypeWithoutLabelIsEmptyNotCustom() {
        assertEquals("", getLabel(resources, Phone.TYPE_CUSTOM, null))
        assertEquals("", getLabel(resources, Phone.TYPE_CUSTOM, ""))
    }

    @Test
    fun photoBesideTheFirstNumberOfAContactOnly() {
        val keys = listOf("anna", "anna", "bob", "anna")
        assertTrue(shouldShowPhoto(keys, 0))
        assertFalse(shouldShowPhoto(keys, 1))
        assertTrue(shouldShowPhoto(keys, 2))
        // The model looks at the row before only: a contact met again after another shows its photo again.
        assertTrue(shouldShowPhoto(keys, 3))
    }

    @Test
    fun aSingleRowShowsItsPhoto() {
        assertTrue(shouldShowPhoto(listOf("anna"), 0))
    }

    @Test
    fun videoCallOnlyForAVtCapableNumber() {
        assertEquals(CallToAction.NONE, getCallToAction(0))
        assertEquals(CallToAction.VIDEO_CALL, getCallToAction(Phone.CARRIER_PRESENCE_VT_CAPABLE))
        assertEquals(CallToAction.NONE, getCallToAction(0x02))
        assertEquals(CallToAction.VIDEO_CALL, getCallToAction(Phone.CARRIER_PRESENCE_VT_CAPABLE or 0x02))
    }
}
