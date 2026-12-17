package com.yaz.dialer

import android.Manifest
import android.app.Application
import android.telephony.SubscriptionManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.helplines.HelplineItem
import com.yaz.dialer.core.helplines.HelplineUtils
import com.yaz.dialer.core.helplines.Item
import com.yaz.dialer.core.helplines.LoadHelplinesTask
import com.yaz.dialer.core.helplines.ResourceUtils
import com.yaz.dialer.core.helplines.SensitivePhoneNumbers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSubscriptionManager.SubscriptionInfoBuilder

/**
 * LineageOS's helplines as Dialer reads them: the list LineageOS ships (assets/helplines/sensitive_pn.xml) parsed by
 * the port of its lineage-sdk, the names, categories and languages of its Dialer's HelplineUtils, and LoadHelplinesTask's
 * list for the SIMs Robolectric's ShadowSubscriptionManager gives.
 * https://raw.githubusercontent.com/LineageOS/android_lineage-sdk/lineage-23.0/lib/src/java/org/lineageos/lib/phone/SensitivePhoneNumbers.java#getSensitivePnInfosForMcc
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/utils/HelplineUtils.java#getCategories
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/utils/ResourceUtils.java#getLocalizedString
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/LoadHelplinesTask.java#getSubscriptionInfos
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class SensitivePhoneNumbersTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val res get() = context.resources

    @Test
    fun franceHoldsChildHelplineAnd3919() {
        val pns = SensitivePhoneNumbers.getInstance(context).getSensitivePnInfosForMcc("208")
        val child = pns.first { it.number == "119" }
        assertEquals("Child Helpline International", child.name)
        assertEquals("children", child.categories)
        assertTrue(pns.any { it.number == "3919" && it.name == null })
        // The same entry for every MCC of its network attribute (Guadeloupe, 340).
        assertEquals(pns, SensitivePhoneNumbers.getInstance(context).getSensitivePnInfosForMcc("340"))
    }

    @Test
    fun unknownMccGivesNothing() {
        assertTrue(SensitivePhoneNumbers.getInstance(context).getSensitivePnInfosForMcc("999").isEmpty())
        assertTrue(SensitivePhoneNumbers.getInstance(context).getSensitivePnInfosForMcc(null).isEmpty())
    }

    @Test
    fun keysNormalisedToResourceNames() {
        assertEquals("Domestic violence", ResourceUtils.getLocalizedString(res, "Domestic Violence", "helpline_category_%s"))
        assertEquals("LGBTQ+", ResourceUtils.getLocalizedString(res, "lgbtq", "helpline_category_%s"))
        assertEquals("English", ResourceUtils.getLocalizedString(res, "english", "helpline_language_%s"))
        // No resource: the key itself, as the model's getStringForResourceName.
        assertEquals("ukranian", ResourceUtils.getLocalizedString(res, "ukranian", "helpline_language_%s"))
    }

    @Test
    fun namesCategoriesLanguagesAndTheirFallbacks() {
        val named = HelplineItem(res, Item("116111", "European Helpline", "children|adolescents", "english|french"), "")
        assertEquals("European Helpline", named.name)
        assertEquals("Children, Adolescents", HelplineUtils.getCategories(res, named))
        assertEquals("English, French", HelplineUtils.getLanguages(res, named))
        // No name: the number; another country than the locale's: "(xx)" after it.
        val bare = HelplineItem(res, Item("3919"), "fr")
        assertEquals("3919 (fr)", bare.name)
        // No categories: the generic one; no languages: nothing.
        assertEquals("Generic", HelplineUtils.getCategories(res, bare))
        assertEquals("", HelplineUtils.getLanguages(res, bare))
        assertEquals("", HelplineUtils.getName(res, null, "fr"))
    }

    @Test
    fun listOfTheSimsCountrySortedByName() {
        shadowOf(context).grantPermissions(Manifest.permission.READ_PHONE_STATE)
        val subs = context.getSystemService(SubscriptionManager::class.java)
        val sim = SubscriptionInfoBuilder.newBuilder().setId(1).setMcc("208").setCountryIso("fr").buildSubscriptionInfo()
        // Two SIMs of the same country: the country is read once.
        val second = SubscriptionInfoBuilder.newBuilder().setId(2).setMcc("208").setCountryIso("fr").buildSubscriptionInfo()
        shadowOf(subs).setActiveSubscriptionInfos(sim, second)
        val list = runBlocking { LoadHelplinesTask(context).execute() }
        val names = list.map { it.name }
        assertEquals(SensitivePhoneNumbers.getInstance(context).getSensitivePnInfosForMcc("208").size, list.size)
        assertEquals(names.sorted(), names)
        // Robolectric's locale is the US: the SIM's other country is named.
        assertTrue("Child Helpline International (fr)" in names)
        assertTrue("3919 (fr)" in names)
    }

    // Point 84: a German SIM, its helpline 0800 1110111. The whole number matches, as dialled or in +49 form; seven
    // digits only ending like it (the model's PhoneNumberUtils.compare matched them) do not: libphonenumber's
    // isNumberMatch, its SHORT_NSN_MATCH refused.
    // https://raw.githubusercontent.com/google/libphonenumber/master/java/libphonenumber/src/com/google/i18n/phonenumbers/PhoneNumberUtil.java#isNumberMatch
    @Test
    fun aHelplineMatchesWholeNeverByItsLastSevenDigits() {
        shadowOf(context).grantPermissions(Manifest.permission.READ_PHONE_STATE)
        val subs = context.getSystemService(SubscriptionManager::class.java)
        val sim = SubscriptionInfoBuilder.newBuilder().setId(1).setMcc("262").setCountryIso("de").buildSubscriptionInfo()
        shadowOf(subs).setActiveSubscriptionInfos(sim)
        // The SIM's own TelephonyManager, read once no SIM's list matched (its network and SIM operator).
        val telephony = context.getSystemService(android.telephony.TelephonyManager::class.java)
        shadowOf(telephony).setTelephonyManagerForSubscriptionId(1, telephony)
        val helplines = SensitivePhoneNumbers.getInstance(context)
        assertTrue(helplines.getSensitivePnInfosForMcc("262").any { it.number == "08001110111" })
        assertTrue(helplines.isSensitiveNumber(context, "08001110111", 1))
        assertTrue(helplines.isSensitiveNumber(context, "0800 1110111", 1))
        assertTrue(helplines.isSensitiveNumber(context, "+49 800 1110111", 1))
        org.junit.Assert.assertFalse(helplines.isSensitiveNumber(context, "1110111", 1))    }

    @Test
    fun noPhoneStatePermissionGivesNothing() {
        shadowOf(context).denyPermissions(Manifest.permission.READ_PHONE_STATE)
        assertTrue(runBlocking { LoadHelplinesTask(context).execute() }.isEmpty())
    }
}
