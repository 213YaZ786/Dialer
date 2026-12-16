package com.yaz.dialer.core.call

import android.app.Application
import android.app.Notification
import android.app.Person
import android.graphics.Bitmap
import android.net.Uri
import android.provider.ContactsContract.Contacts
import android.telecom.PhoneAccount
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Requests.md point 71, the caller's photo and reference on the call's own notification, as LineageOS InCallUI's
 * StatusBarNotifier gives them (Apache-2.0): getLargeIconToDisplay's contact photo (none for a conference), and
 * addPersonReference's uri, the contact's lookup uri unless a work contact, else tel: of the number.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/StatusBarNotifier.java#L547-L561
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/StatusBarNotifier.java#L563-L600
 * The contact info given as ContactInfoCache gives it back (onContactInfoComplete), the notification read through
 * Android's own extras (EXTRA_CALL_PERSON, EXTRA_PEOPLE_LIST) as SpeakerActionTest reads the notification it builds.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class CallPersonReferenceTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    private val lookupUri: Uri = Contacts.getLookupUri(42L, "0r42-ABC")

    // The number's uri as the model builds it (Uri.fromParts encodes the + as %2B).
    private val telUri: String = Uri.fromParts(PhoneAccount.SCHEME_TEL, "+33612345678", null).toString()

    private fun call(
        phase: CallPhase = CallPhase.RINGING,
        isConference: Boolean = false,
        numberPresentation: Int = TelecomManager.PRESENTATION_ALLOWED
    ) = CallInfo(
        id = 7, phase = phase, name = "Ada", number = "+33612345678", connectedAt = 0L,
        isConference = isConference, canHold = true, canMute = true, canMerge = false, canSwap = false,
        endedReason = null, sims = emptyList(), numberPresentation = numberPresentation
    )

    private fun photo(): Bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)

    /** The notification of [call] once its contact info [entry] came back. */
    private fun buildAndSendNotification(call: CallInfo, entry: ContactCacheEntry): Notification {
        var rebuilt = 0
        val notifier = CallNotifier(app) { rebuilt++ }
        notifier.onContactInfoComplete(call.id, entry)
        assertEquals(1, rebuilt)
        return notifier.build(CallsState(listOf(call)), screenShown = false)!!
    }

    private fun callPerson(notification: Notification): Person =
        notification.extras.getParcelable(Notification.EXTRA_CALL_PERSON, Person::class.java)!!

    private fun peopleUris(notification: Notification): List<String?> =
        notification.extras.getParcelableArrayList(Notification.EXTRA_PEOPLE_LIST, Person::class.java).orEmpty().map { it.uri }

    @Test
    fun aContactWithAPhotoGivesTheIconAndTheLookupUri() {
        for (phase in listOf(CallPhase.RINGING, CallPhase.ACTIVE)) {
            val note = buildAndSendNotification(call(phase), ContactCacheEntry(lookupUri, photo = photo()))
            val person = callPerson(note)
            assertNotNull(person.icon)
            assertEquals(lookupUri.toString(), person.uri)
            assertTrue(lookupUri.toString() in peopleUris(note))
        }
    }

    @Test
    fun noPhotoNoIconAndTheNumberAsUri() {
        val note = buildAndSendNotification(call(), ContactCacheEntry(null, photo = null))
        val person = callPerson(note)
        assertNull(person.icon)
        assertEquals(telUri, person.uri)
        assertTrue(telUri in peopleUris(note))
    }

    @Test
    fun aConferenceHasNoIcon() {
        val note = buildAndSendNotification(call(phase = CallPhase.ACTIVE, isConference = true), ContactCacheEntry(lookupUri, photo = photo()))
        assertNull(callPerson(note).icon)
    }

    @Test
    fun aWorkContactGivesTheNumberNotItsLookupUri() {
        val note = buildAndSendNotification(call(), ContactCacheEntry(lookupUri, ContactInfo.USER_TYPE_WORK, photo()))
        assertEquals(telUri, callPerson(note).uri)
    }

    @Test
    fun aHiddenNumberGivesNoUri() {
        val note = buildAndSendNotification(
            call(numberPresentation = TelecomManager.PRESENTATION_RESTRICTED),
            ContactCacheEntry(null, photo = null)
        )
        assertNull(callPerson(note).uri)
        assertTrue(peopleUris(note).filterNotNull().isEmpty())
    }
}
