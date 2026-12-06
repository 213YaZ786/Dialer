package com.yaz.dialer.feature.dialpad

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.text.Selection
import android.view.Menu
import android.widget.EditText
import androidx.core.os.BundleCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Requests.md point 18: the dialpad's overflow menu, the note's dialog and the search's action rows, as LineageOS
 * Dialer's DialpadFragment, CallSubjectDialog, CallUtil and NewSearchFragment (Apache-2.0) do them. canAddDigit's cases
 * are the model's own DialpadFragmentTest, as they are; updateDialString's are the same rules on a real EditText; the
 * menu's states are buildOptionsMenu's show(), the actions getActions', the subject support CallUtil's, over
 * Robolectric's ShadowTelecomManager's accounts.
 * https://raw.githubusercontent.com/CyanogenMod/android_packages_apps_Dialer/cm-14.1/tests/src/com/android/dialer/dialpad/DialpadFragmentTest.java
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class DialpadMenuTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val telecom: TelecomManager get() = context.getSystemService(TelecomManager::class.java)
    private val registered = mutableListOf<PhoneAccountHandle>()

    @After
    fun unregister() {
        registered.forEach { telecom.unregisterPhoneAccount(it) }
        shadowOf(telecom).removeDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL)
        getDefaultSharedPreferences(context).edit().clear().commit()
    }

    // A SIM's account as Telecom lists it: registered through ShadowTelecomManager, enabled as the hidden
    // PhoneAccount.Builder.setIsEnabled marks the SIMs' own (getCallCapablePhoneAccounts lists only enabled ones).
    private fun account(id: String, label: String, capabilities: Int): PhoneAccountHandle {
        val handle = PhoneAccountHandle(ComponentName("com.android.phone", "com.android.services.telephony.TelephonyConnectionService"), id)
        val builder = PhoneAccount.builder(handle, label)
            .setCapabilities(capabilities)
            .addSupportedUriScheme(PhoneAccount.SCHEME_TEL)
        PhoneAccount.Builder::class.java.getMethod("setIsEnabled", Boolean::class.javaPrimitiveType).invoke(builder, true)
        telecom.registerPhoneAccount(builder.build())
        registered += handle
        return handle
    }

    private fun allowPhoneState() =
        shadowOf(context as Application).grantPermissions(Manifest.permission.READ_PHONE_STATE)

    private fun digits(text: String, start: Int, end: Int = start): EditText =
        EditText(context).apply {
            keyListener = UnicodeDialerKeyListener.INSTANCE
            setText(text)
            setSelection(start, end)
        }

    // DialpadFragmentTest, as it is.

    @Test
    fun testCanAddDigit_Valid() {
        // end, middle, selection to end, middle selection
        assertTrue(canAddDigit("123", 3, 3, ';'))
        assertTrue(canAddDigit("123", 1, 1, ','))
        assertTrue(canAddDigit("123", 1, 3, ';'))
        assertTrue(canAddDigit("123", 1, 2, ','))
    }

    @Test
    fun testCanAddDigit_InvalidCharacter() {
        // only handles wait/pause
        try {
            canAddDigit("123", 1, 1, '5')
            fail("Calling canAddDigit with invalid character should throw an exception")
        } catch (e: IllegalArgumentException) {
        }
    }

    @Test
    fun testCanAddDigit_BadOrNoSelection() {
        // no selection
        assertFalse(canAddDigit("123", -1, -1, ';'))
        assertFalse(canAddDigit("123", -1, 1, ','))

        // start > end
        assertFalse(canAddDigit("123", 2, 1, ','))
    }

    @Test
    fun testCanAddDigit_OutOfBounds() {
        // start or end is > digits.length()
        assertFalse(canAddDigit("123", 1, 4, ';'))
        assertFalse(canAddDigit("123", 4, 4, ','))
    }

    @Test
    fun testCanAddDigit_AsFirstCharacter() {
        assertFalse(canAddDigit("", 0, 0, ','))
        assertFalse(canAddDigit("123", 0, 0, ';'))
        assertFalse(canAddDigit("123", 0, 2, ','))
        assertFalse(canAddDigit("123", 0, 3, ','))
    }

    @Test
    fun testCanAddDigit_AdjacentCharacters_Before() {
        // before
        assertFalse(canAddDigit("55;55", 2, 2, ';')) // WAIT
        assertFalse(canAddDigit("55;55", 1, 2, ';'))
        assertTrue(canAddDigit("55,55", 2, 2, ',')) // PAUSE
        assertTrue(canAddDigit("55,55", 1, 2, ','))
        assertTrue(canAddDigit("55;55", 2, 2, ',')) // WAIT & PAUSE
        assertTrue(canAddDigit("55,55", 1, 2, ';'))
    }

    @Test
    fun testCanAddDigit_AdjacentCharacters_After() {
        // after
        assertFalse(canAddDigit("55;55", 3, 3, ';')) // WAIT
        assertFalse(canAddDigit("55;55", 3, 4, ';'))
        assertTrue(canAddDigit("55,55", 3, 3, ',')) // PAUSE
        assertTrue(canAddDigit("55,55", 3, 4, ','))
        assertTrue(canAddDigit("55;55", 3, 3, ',')) // WAIT & PAUSE
        assertTrue(canAddDigit("55,55", 3, 4, ';'))
    }

    // updateDialString on the digits: at the cursor, in place of a selection (the cursor then after it), at the end
    // with no selection, never first, never beside a wait.

    @Test
    fun aPauseGoesInAtTheCursor() {
        val digits = digits("0612", 2)
        updateDialString(digits, ',')
        assertEquals("06,12", digits.text.toString())
    }

    @Test
    fun aWaitTakesTheSelectionsPlaceAndTheCursorFollowsIt() {
        val digits = digits("0612", 1, 3)
        updateDialString(digits, ';')
        assertEquals("0;2", digits.text.toString())
        assertEquals(2, digits.selectionStart)
        assertEquals(2, digits.selectionEnd)
    }

    @Test
    fun withNoSelectionItGoesAtTheEnd() {
        val digits = digits("0612", 0)
        Selection.removeSelection(digits.text)
        updateDialString(digits, ',')
        assertEquals("0612,", digits.text.toString())
    }

    @Test
    fun neverFirstNorBesideAWait() {
        val first = digits("0612", 0)
        updateDialString(first, ',')
        assertEquals("0612", first.text.toString())

        val besideWait = digits("06;12", 3)
        updateDialString(besideWait, ';')
        assertEquals("06;12", besideWait.text.toString())
    }

    @Test(expected = IllegalArgumentException::class)
    fun onlyAPauseOrAWait() = updateDialString(digits("0612", 2), '5')

    // buildOptionsMenu's show(): every item enabled only with digits; the note only with an account calling with a
    // subject; Call via only with two accounts or more, the chosen one checked, else Telecom's default.

    private fun shown(isDigitsEmpty: Boolean, selectedAccount: PhoneAccountHandle? = null): Map<Int, OptionsMenuItem> {
        val popupMenu = buildOptionsMenu()
        popupMenu.show(context, isDigitsEmpty, selectedAccount)
        return popupMenu.menu.associateBy { it.itemId }
    }

    @Test
    fun theItemsComeInDialpadOptionsOrder() {
        assertEquals(
            listOf("Call via", "Add 2-sec pause", "Add wait", "Call with a note"),
            buildOptionsMenu().menu.map { it.title.toString() }
        )
    }

    @Test
    fun everyItemIsDisabledWithoutDigits() {
        assertTrue(shown(isDigitsEmpty = true).values.none { it.isEnabled })
        assertTrue(shown(isDigitsEmpty = false).values.all { it.isEnabled })
    }

    @Test
    fun theNoteAndCallViaHideWithoutAccounts() {
        val menu = shown(isDigitsEmpty = false)
        assertFalse(menu.getValue(MENU_CALL_WITH_NOTE).isVisible)
        assertFalse(menu.getValue(CALL_WITH).isVisible)
        assertTrue(menu.getValue(MENU_2S_PAUSE).isVisible)
        assertTrue(menu.getValue(MENU_ADD_WAIT).isVisible)
    }

    @Test
    fun callViaListsTwoAccountsTheDefaultChecked() {
        allowPhoneState()
        val first = account("1", "Orange", PhoneAccount.CAPABILITY_CALL_PROVIDER)
        val second = account("2", "Free", PhoneAccount.CAPABILITY_CALL_PROVIDER)
        shadowOf(telecom).setDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL, second)

        val callWith = shown(isDigitsEmpty = false).getValue(CALL_WITH)
        assertTrue(callWith.isVisible)
        assertEquals(listOf("Orange", "Free"), callWith.subMenu.map { it.title.toString() })
        assertEquals(listOf(false, true), callWith.subMenu.map { it.isChecked })
        assertTrue(callWith.subMenu.all { it.groupId == Menu.FIRST })
        val carried = callWith.subMenu.map {
            BundleCompat.getParcelable(it.intent!!.extras!!, TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, PhoneAccountHandle::class.java)
        }
        assertEquals(listOf(first, second), carried)

        // The account chosen wins over the default.
        val chosen = shown(isDigitsEmpty = false, selectedAccount = first).getValue(CALL_WITH)
        assertEquals(listOf(true, false), chosen.subMenu.map { it.isChecked })
    }

    @Test
    fun callViaHidesWithOneAccount() {
        allowPhoneState()
        account("1", "Orange", PhoneAccount.CAPABILITY_CALL_PROVIDER)
        assertFalse(shown(isDigitsEmpty = false).getValue(CALL_WITH).isVisible)
    }

    // CallUtil's isCallWithSubjectSupported: an account with CAPABILITY_CALL_SUBJECT, read with READ_PHONE_STATE only.

    @Test
    fun theSubjectNeedsAnAccountThatSendsOne() {
        allowPhoneState()
        account("1", "Orange", PhoneAccount.CAPABILITY_CALL_PROVIDER)
        assertFalse(CallUtil.isCallWithSubjectSupported(context))

        account("2", "Free", PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_CALL_SUBJECT)
        assertTrue(CallUtil.isCallWithSubjectSupported(context))
        assertTrue(shown(isDigitsEmpty = false).getValue(MENU_CALL_WITH_NOTE).isVisible)
    }

    @Test
    fun theSubjectIsNeverReadWithoutThePhonesState() {
        account("1", "Orange", PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_CALL_SUBJECT)
        assertFalse(CallUtil.isCallWithSubjectSupported(context))
    }

    // getActions for a dialpad search: none for 0 or 1 character; Create new contact, Add to a contact, Send SMS, then
    // Make video call when an account calls with video. A regular search: a dialable query calls and texts, else none.

    @Test
    fun noActionsUnderTwoCharacters() {
        assertEquals(emptyList<Int>(), getActions(context, null, CallInitiationType.DIALPAD))
        assertEquals(emptyList<Int>(), getActions(context, "", CallInitiationType.DIALPAD))
        assertEquals(emptyList<Int>(), getActions(context, "5", CallInitiationType.DIALPAD))
    }

    @Test
    fun theDialpadsActions() {
        assertEquals(
            listOf(Action.CREATE_NEW_CONTACT, Action.ADD_TO_CONTACT, Action.SEND_SMS),
            getActions(context, "56", CallInitiationType.DIALPAD)
        )
    }

    @Test
    fun aVideoAccountAddsTheVideoCall() {
        allowPhoneState()
        account("1", "Orange", PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_VIDEO_CALLING)
        assertTrue(CallUtil.isVideoEnabled(context))
        assertEquals(
            listOf(Action.CREATE_NEW_CONTACT, Action.ADD_TO_CONTACT, Action.SEND_SMS, Action.MAKE_VILTE_CALL),
            getActions(context, "0612", CallInitiationType.DIALPAD)
        )
    }

    @Test
    fun aRegularSearch() {
        assertEquals(listOf(Action.MAKE_VOICE_CALL, Action.SEND_SMS), getActions(context, "0612", CallInitiationType.REGULAR_SEARCH))
        assertEquals(emptyList<Int>(), getActions(context, "Joëlle", CallInitiationType.REGULAR_SEARCH))
    }

    @Test
    fun theQueryKeepsTheDialpadsDigits() {
        assertEquals("33612", normalizeNumber("+33 6-12"))
        assertEquals("", normalizeNumber("*#,;"))
    }

    // CallSubjectDialog: the history keeps the five latest subjects; the counter turns at the limit, in bytes with an
    // encoding; the account's own limit read from its extras.

    @Test
    fun theHistoryKeepsTheFiveLatest() {
        val prefs = getDefaultSharedPreferences(context)
        val history = (1..6).map { "Note $it" }.toMutableList()
        CallSubjectDialog.saveSubjectHistory(prefs, history)
        assertEquals((2..6).map { "Note $it" }, CallSubjectDialog.loadSubjectHistory(prefs))
    }

    @Test
    fun theCounterTurnsAtTheLimit() {
        assertEquals("3 / 16" to false, CallSubjectDialog.updateCharacterLimit("abc", 16, null))
        assertEquals("16 / 16" to true, CallSubjectDialog.updateCharacterLimit("a".repeat(16), 16, null))
        assertEquals("6 / 16" to false, CallSubjectDialog.updateCharacterLimit("abc", 16, Charsets.UTF_16BE))
    }

    @Test
    fun theAccountsLimitAndEncoding() {
        allowPhoneState()
        val handle = PhoneAccountHandle(ComponentName("com.android.phone", "com.android.services.telephony.TelephonyConnectionService"), "9")
        val extras = Bundle().apply {
            putInt(PhoneAccount.EXTRA_CALL_SUBJECT_MAX_LENGTH, 40)
            putString(PhoneAccount.EXTRA_CALL_SUBJECT_CHARACTER_ENCODING, "UTF-8")
        }
        telecom.registerPhoneAccount(
            PhoneAccount.builder(handle, "Orange").setCapabilities(PhoneAccount.CAPABILITY_CALL_SUBJECT).setExtras(extras).build()
        )
        registered += handle
        assertEquals(40 to Charsets.UTF_8, CallSubjectDialog.loadConfiguration(context, handle))
        assertEquals(CallSubjectDialog.CALL_SUBJECT_LIMIT to null, CallSubjectDialog.loadConfiguration(context, null))
    }

    @Test
    fun theDialogStartsWithTheNumber() {
        val arguments = CallSubjectDialog.start("0612345678")
        assertEquals("0612345678", arguments.getString(CallSubjectDialog.ARG_NUMBER))
        assertEquals("0612345678", arguments.getString(CallSubjectDialog.ARG_NAME_OR_NUMBER))
        assertEquals(CallSubjectDialog.TYPE_DEFAULT, arguments.getInt(CallSubjectDialog.ARG_CONTACT_TYPE))
    }

    // CallIntentBuilder's extras: the account and the subject when set, the video state always.

    @Test
    fun theCallsExtras() {
        val handle = PhoneAccountHandle(ComponentName("com.android.phone", "com.android.services.telephony.TelephonyConnectionService"), "1")
        val extras = CallIntentBuilder().setPhoneAccountHandle(handle).setCallSubject("On my way").build()
        assertEquals(handle, BundleCompat.getParcelable(extras, TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, PhoneAccountHandle::class.java))
        assertEquals("On my way", extras.getString(TelecomManager.EXTRA_CALL_SUBJECT))
        assertEquals(VideoProfile.STATE_AUDIO_ONLY, extras.getInt(TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE))

        val plain = CallIntentBuilder().setIsVideoCall(true).build()
        assertFalse(plain.containsKey(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE))
        assertNull(plain.getString(TelecomManager.EXTRA_CALL_SUBJECT))
        assertEquals(VideoProfile.STATE_BIDIRECTIONAL, plain.getInt(TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE))
    }
}
