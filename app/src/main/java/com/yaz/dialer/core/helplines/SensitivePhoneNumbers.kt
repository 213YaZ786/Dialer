/*
 * SPDX-FileCopyrightText: 2017 The Android Open Source Project
 * SPDX-FileCopyrightText: 2017-2021 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 *
 * Ported from LineageOS's lineage-sdk and the schema its parser is generated from:
 * https://raw.githubusercontent.com/LineageOS/android_lineage-sdk/lineage-23.0/lib/src/java/org/lineageos/lib/phone/SensitivePhoneNumbers.java#SensitivePhoneNumbers
 * https://raw.githubusercontent.com/LineageOS/android_vendor_lineage/lineage-23.0/spn/SpnInfo.xsd#item
 */
package com.yaz.dialer.core.helplines

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.AssetManager
import android.telephony.PhoneNumberUtils
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.text.TextUtils
import android.util.Log
import android.util.Xml
import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberFormat
import com.google.i18n.phonenumbers.Phonenumber
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.io.InputStream

/**
 * The schema's `item`: one helpline, its number and the optional elements in the schema's order. On LineageOS the
 * class is generated from SpnInfo.xsd by xsdc (org.lineageos.lib.phone.spn.Item); here it is written from the schema.
 * https://raw.githubusercontent.com/LineageOS/android_vendor_lineage/lineage-23.0/spn/SpnInfo.xsd#item
 */
data class Item(
    val number: String,
    val name: String? = null,
    val categories: String? = null,
    val languages: String? = null,
    val organization: String? = null,
    val website: String? = null
)

/**
 * The schema's `sensitivePN`: the items of one or several networks (MCCs separated by commas).
 * https://raw.githubusercontent.com/LineageOS/android_vendor_lineage/lineage-23.0/spn/SpnInfo.xsd#sensitivePN
 */
data class SensitivePN(val network: String, val item: List<Item>)

/**
 * The schema's root, `sensitivePNS`, read as xsdc's generated XmlParser reads it: each element by its name, the text of
 * the leaves, anything unknown skipped. Android's XmlPullParser, namespaces and the DOCTYPE left off (its defaults), so no
 * entity from outside the file is ever read.
 * https://raw.githubusercontent.com/LineageOS/android_vendor_lineage/lineage-23.0/spn/SpnInfo.xsd#sensitivePNS
 */
object XmlParser {

    @Throws(XmlPullParserException::class, IOException::class)
    fun read(input: InputStream): List<SensitivePN> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        parser.setInput(input, null)
        parser.nextTag()
        parser.require(XmlPullParser.START_TAG, null, "sensitivePNS")
        val sensitivePN = mutableListOf<SensitivePN>()
        while (parser.next() != XmlPullParser.END_TAG) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            if (parser.name == "sensitivePN") sensitivePN += readSensitivePN(parser) else skip(parser)
        }
        return sensitivePN
    }

    private fun readSensitivePN(parser: XmlPullParser): SensitivePN {
        val network = parser.getAttributeValue(null, "network").orEmpty()
        val item = mutableListOf<Item>()
        while (parser.next() != XmlPullParser.END_TAG) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            if (parser.name == "item") item += readItem(parser) else skip(parser)
        }
        return SensitivePN(network, item)
    }

    private fun readItem(parser: XmlPullParser): Item {
        var number = ""
        var name: String? = null
        var categories: String? = null
        var languages: String? = null
        var organization: String? = null
        var website: String? = null
        while (parser.next() != XmlPullParser.END_TAG) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            when (parser.name) {
                "number" -> number = readText(parser)
                "name" -> name = readText(parser)
                "categories" -> categories = readText(parser)
                "languages" -> languages = readText(parser)
                "organization" -> organization = readText(parser)
                "website" -> website = readText(parser)
                else -> skip(parser)
            }
        }
        return Item(number, name, categories, languages, organization, website)
    }

    private fun readText(parser: XmlPullParser): String {
        var result = ""
        if (parser.next() == XmlPullParser.TEXT) {
            result = parser.text
            parser.nextTag()
        }
        return result.trim()
    }

    private fun skip(parser: XmlPullParser) {
        var depth = 1
        while (depth != 0) {
            when (parser.next()) {
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.START_TAG -> depth++
            }
        }
    }
}

/**
 * The helplines of each network (MCC), read once from LineageOS's sensitive_pn.xml, and whether a number is one of them.
 * The list rides in the app's assets (assets/helplines/sensitive_pn.xml, the file as LineageOS ships it in
 * /product/etc); everything else as the model, except the comparison of two numbers: the model's
 * PhoneNumberUtils.compare is loose (it matches on the last 7 digits), so a 7-digit private number ending as a helpline
 * read Unknown and lost its log rows. Here libphonenumber's isNumberMatch, only EXACT_MATCH or NSN_MATCH (never
 * SHORT_NSN_MATCH, one number the tail of the other); a string it cannot read as a number matches only by equal digits.
 * https://raw.githubusercontent.com/LineageOS/android_lineage-sdk/lineage-23.0/lib/src/java/org/lineageos/lib/phone/SensitivePhoneNumbers.java#SensitivePhoneNumbers
 * https://raw.githubusercontent.com/google/libphonenumber/master/java/libphonenumber/src/com/google/i18n/phonenumbers/PhoneNumberUtil.java#isNumberMatch
 */
class SensitivePhoneNumbers private constructor(private val assets: AssetManager) {
    private val LOG_TAG = "SensitivePhoneNumbers"

    private val mSensitiveNumbersMap = HashMap<String, ArrayList<Item>>()

    @Volatile
    private var sNumbersLoaded = false

    // The file is read from the app's assets instead of SENSIBLE_PHONENUMBERS_FILE_PATH; loaded once, whichever thread
    // asks first (the screens ask off the main thread).
    @Synchronized
    private fun loadSensiblePhoneNumbers() {
        if (sNumbersLoaded) {
            return
        }

        val sensiblePNInputStream: InputStream = try {
            assets.open(SENSIBLE_PHONENUMBERS_FILE_PATH)
        } catch (e: IOException) {
            Log.w(LOG_TAG, "Can not open $SENSIBLE_PHONENUMBERS_FILE_PATH")
            return
        }

        try {
            sensiblePNInputStream.use { stream ->
                for (sensitivePN in XmlParser.read(stream)) {
                    val mccs = sensitivePN.network.split(",")
                    for (mcc in mccs) {
                        mSensitiveNumbersMap[mcc] = ArrayList(sensitivePN.item)
                    }
                }
            }
        } catch (e: IOException) {
            Log.w(LOG_TAG, "Exception in spn-conf parser", e)
        } catch (e: XmlPullParserException) {
            Log.w(LOG_TAG, "Exception in spn-conf parser", e)
        }

        sNumbersLoaded = true
    }

    fun getSensitivePnInfosForMcc(mcc: String?): ArrayList<Item> {
        loadSensiblePhoneNumbers()
        return mSensitiveNumbersMap.getOrDefault(mcc, ArrayList())
    }

    fun isSensitiveNumber(context: Context, numberToCheck: String, subId: Int): Boolean {
        var subId = subId
        val nationalNumber = formatNumberToNational(context, numberToCheck)
        if (TextUtils.isEmpty(nationalNumber)) {
            return false
        }
        loadSensiblePhoneNumbers()

        // Without READ_PHONE_STATE (the system's app holds it, an installed one may be refused) no SIM is read.
        if (context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            return false
        }

        val subManager = context.getSystemService(SubscriptionManager::class.java)
        val list: List<SubscriptionInfo>? = runCatching { subManager?.activeSubscriptionInfoList }.getOrNull()
        if (list != null) {
            // Test all subscriptions so an accidential use of a wrong sim also hides the number
            for (subInfo in list) {
                // getMcc() is deprecated since API 29: its string, the same three digits.
                val mcc = subInfo.mccString
                if (isSensitiveNumber(nationalNumber, mcc)) {
                    return true
                }
            }
        }

        // Fall back to check with the passed subId
        var telephonyManager = context.getSystemService(TelephonyManager::class.java) ?: return false
        if (subId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            subId = SubscriptionManager.getDefaultSubscriptionId()
        }
        telephonyManager = telephonyManager.createForSubscriptionId(subId)
        val networkUsed = telephonyManager.networkOperator
        if (!TextUtils.isEmpty(networkUsed) && networkUsed.length >= 3) {
            val networkMCC = networkUsed.substring(0, 3)
            if (isSensitiveNumber(nationalNumber, networkMCC)) {
                return true
            }
        }

        // Also try the sim's operator
        if (telephonyManager.simState == TelephonyManager.SIM_STATE_READY) {
            val simOperator = telephonyManager.simOperator
            if (!TextUtils.isEmpty(simOperator) && simOperator.length >= 3) {
                val networkMCC = simOperator.substring(0, 3)
                if (isSensitiveNumber(nationalNumber, networkMCC)) {
                    return true
                }
            }
        }

        return false
    }

    private fun isSensitiveNumber(numberToCheck: String, mcc: String?): Boolean {
        val items = mSensitiveNumbersMap[mcc] ?: return false
        for (item in items) {
            if (isNumberMatch(numberToCheck, item.number)) {
                return true
            }
        }
        return false
    }

    // In place of the model's PhoneNumberUtils.compare: libphonenumber's isNumberMatch, the whole national significant
    // number or more; NOT_A_NUMBER falls back to the digits of both, equal.
    // https://raw.githubusercontent.com/google/libphonenumber/master/java/libphonenumber/src/com/google/i18n/phonenumbers/PhoneNumberUtil.java#isNumberMatch
    private fun isNumberMatch(firstNumber: String, secondNumber: String): Boolean {
        return when (PhoneNumberUtil.getInstance().isNumberMatch(firstNumber, secondNumber)) {
            PhoneNumberUtil.MatchType.EXACT_MATCH, PhoneNumberUtil.MatchType.NSN_MATCH -> true
            PhoneNumberUtil.MatchType.NOT_A_NUMBER -> {
                val firstDigits = PhoneNumberUtils.normalizeNumber(firstNumber)
                firstDigits.isNotEmpty() && firstDigits == PhoneNumberUtils.normalizeNumber(secondNumber)
            }
            else -> false
        }
    }

    private fun formatNumberToNational(context: Context, number: String): String {
        val util = PhoneNumberUtil.getInstance()
        // Configuration.locale is deprecated: the first of its locales.
        val countryIso = context.resources.configuration.locales[0].country

        var pn: Phonenumber.PhoneNumber? = null
        try {
            pn = util.parse(number, countryIso)
        } catch (e: NumberParseException) {
        }

        return if (pn != null) {
            util.format(pn, PhoneNumberFormat.NATIONAL)
        } else {
            number
        }
    }

    companion object {
        /** The model's /product/etc/sensitive_pn.xml, in the app's assets. */
        const val SENSIBLE_PHONENUMBERS_FILE_PATH = "helplines/sensitive_pn.xml"

        @Volatile
        private var sInstance: SensitivePhoneNumbers? = null

        @JvmStatic
        fun getInstance(context: Context): SensitivePhoneNumbers =
            sInstance ?: synchronized(this) {
                sInstance ?: SensitivePhoneNumbers(context.applicationContext.assets).also { sInstance = it }
            }
    }
}
