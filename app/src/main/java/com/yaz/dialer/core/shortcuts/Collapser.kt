package com.yaz.dialer.core.shortcuts

import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telephony.PhoneNumberUtils
import android.text.TextUtils
import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil

/**
 * Interface implemented by data types that can be collapsed into groups of similar data. This can be used for example
 * to collapse similar contact data items into a single item. LineageOS Dialer's Collapser (Apache-2.0, The Android
 * Open Source Project), which PhoneNumberInteraction runs on a contact's numbers.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/Collapser.java#collapseList
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/Collapser.java#Collapsible
 */
internal interface Collapsible<T> {
    fun collapseWith(t: T)
    fun shouldCollapseWith(t: T, context: Context): Boolean
}

/*
 * The Collapser uses an n^2 algorithm so we don't want it to run on
 * lists beyond a certain size. This specifies the maximum size to collapse.
 */
private const val MAX_LISTSIZE_TO_COLLAPSE = 20

/**
 * Collapses a list of Collapsible items into a list of collapsed items. Items are collapsed if
 * [Collapsible.shouldCollapseWith] returns true, and are collapsed through the [Collapsible.collapseWith] function
 * implemented by the data item. The model's list of <T extends Collapsible<T>>: every item of the list is of one
 * type, so each one takes the others as its own type.
 */
@Suppress("UNCHECKED_CAST")
internal fun collapseList(items: MutableList<out Collapsible<*>?>, context: Context) {
    val list = items as MutableList<Collapsible<Any?>?>
    val listSize = list.size
    // The algorithm below is n^2 so don't run on long lists
    if (listSize > MAX_LISTSIZE_TO_COLLAPSE) {
        return
    }

    for (i in 0 until listSize) {
        val iItem = list[i]
        if (iItem != null) {
            for (j in i + 1 until listSize) {
                val jItem = list[j]
                if (jItem != null) {
                    if (iItem.shouldCollapseWith(jItem, context)) {
                        iItem.collapseWith(jItem)
                        list[j] = null
                    } else if (jItem.shouldCollapseWith(iItem, context)) {
                        jItem.collapseWith(iItem)
                        list[i] = null
                        break
                    }
                }
            }
        }
    }

    // Remove the null items
    list.removeIf { it == null }
}

// LineageOS Dialer's MoreContactUtils (Apache-2.0): whether two numbers of a contact are one, as its chooser lists them.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/MoreContactUtils.java#L36
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/MoreContactUtils.java#L43-L112
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/MoreContactUtils.java#L144-L176
private val WAIT_SYMBOL_AS_STRING = PhoneNumberUtils.WAIT.toString()

internal fun shouldCollapse(
    mimetype1: CharSequence?,
    data1: CharSequence?,
    mimetype2: CharSequence?,
    data2: CharSequence?
): Boolean {
    // different mimetypes? don't collapse
    if (!TextUtils.equals(mimetype1, mimetype2)) {
        return false
    }

    // exact same string? good, bail out early
    if (TextUtils.equals(data1, data2)) {
        return true
    }

    // so if either is null, these two must be different
    if (data1 == null || data2 == null) {
        return false
    }

    // if this is not about phone numbers, we know this is not a match (of course, some
    // mimetypes could have more sophisticated matching is the future, e.g. addresses)
    if (!TextUtils.equals(Phone.CONTENT_ITEM_TYPE, mimetype1)) {
        return false
    }

    return shouldCollapsePhoneNumbers(data1.toString(), data2.toString())
}

private fun shouldCollapsePhoneNumbers(number1: String, number2: String): Boolean {
    // Work around to address a bug. We want to distinguish between #555, *555 and 555.
    // This makes no attempt to distinguish between 555 and 55*5, since 55*5 is an improbable
    // number. PhoneNumberUtil already distinguishes between 555 and 55#5.
    if (number1.contains("#") != number2.contains("#") || number1.contains("*") != number2.contains("*")) {
        return false
    }

    // Now do the full phone number thing. split into parts, separated by waiting symbol
    // and compare them individually (Java's String.split drops the trailing empty parts).
    val dataParts1 = number1.split(WAIT_SYMBOL_AS_STRING).dropLastWhile { it.isEmpty() }
    val dataParts2 = number2.split(WAIT_SYMBOL_AS_STRING).dropLastWhile { it.isEmpty() }
    if (dataParts1.size != dataParts2.size) {
        return false
    }
    val util = PhoneNumberUtil.getInstance()
    for (i in dataParts1.indices) {
        // Match phone numbers represented by keypad letters, in which case prefer the
        // phone number with letters.
        val dataPart1 = PhoneNumberUtils.convertKeypadLettersToDigits(dataParts1[i])
        val dataPart2 = dataParts2[i]

        // substrings equal? shortcut, don't parse
        if (TextUtils.equals(dataPart1, dataPart2)) {
            continue
        }

        // do a full parse of the numbers
        when (util.isNumberMatch(dataPart1, dataPart2)) {
            // don't understand the numbers? let's play it safe
            PhoneNumberUtil.MatchType.NOT_A_NUMBER -> return false
            PhoneNumberUtil.MatchType.NO_MATCH -> return false
            PhoneNumberUtil.MatchType.EXACT_MATCH -> Unit
            PhoneNumberUtil.MatchType.NSN_MATCH -> {
                try {
                    // For NANP phone numbers, match when one has +1 and the other does not.
                    // In this case, prefer the +1 version.
                    if (util.parse(dataPart1, null).countryCode == 1) {
                        // The model's cases: +14155551212 and 14155551212 (a trunk prefix 1) are not equal; +14155551212
                        // and 4155551212 are, so equality stays transitive.
                        // Distinguish between case 1 and 2 by checking for trunk prefix '1'
                        // at the start of number 2.
                        if (dataPart2.trim().firstOrNull() == '1') {
                            // case 1
                            return false
                        }
                        continue
                    }
                } catch (e: NumberParseException) {
                    // This is the case where the first number does not have a country code.
                    // Check the second number.  If it also does not have a country code, then
                    // we should collapse.  If it has a country code, then it's a different
                    // number and we should not collapse (this conclusion is based on an
                    // existing unit test).
                    try {
                        util.parse(dataPart2, null)
                    } catch (e2: NumberParseException) {
                        // Number 2 also does not have a country.  Collapse.
                        continue
                    }
                }
                return false
            }
            PhoneNumberUtil.MatchType.SHORT_NSN_MATCH -> return false
            else -> throw IllegalStateException("Unknown result value from phone number library")
        }
    }
    return true
}
