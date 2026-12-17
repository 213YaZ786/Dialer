/*
 * Copyright (C) 2016 The CyanogenMod project
 * Copyright (C) 2019-2023 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Ported from LineageOS's Dialer:
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/utils/HelplineUtils.java#getName
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/utils/ResourceUtils.java#getLocalizedString
 */
package com.yaz.dialer.core.helplines

import android.content.res.Resources
import android.text.TextUtils
import android.util.Log
import com.yaz.dialer.R

/**
 * A helpline's name, categories and languages in words, from the keys of sensitive_pn.xml and the strings
 * helpline_name_*, helpline_category_*, helpline_language_*.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/utils/HelplineUtils.java#HelplineUtils
 */
object HelplineUtils {

    private val TAG = HelplineUtils::class.java.simpleName
    private const val NAME_STR_FORMAT = "helpline_name_%s"
    private const val CATEGORY_STR_FORMAT = "helpline_category_%s"
    private const val LANGUAGE_STR_FORMAT = "helpline_language_%s"

    /* Get the name of the helpline, fall back to the number if not given */
    @JvmStatic
    fun getName(res: Resources, item: Item?, countryIso: String?): String {
        if (item != null) {
            val name = item.name
            val displayName = if (!TextUtils.isEmpty(name)) {
                getDisplayString(res, name, NAME_STR_FORMAT)
            } else {
                item.number
            }
            return if (!TextUtils.isEmpty(countryIso)) {
                res.getString(R.string.helpline_name_format_country, displayName, countryIso)
            } else {
                displayName
            }
        }

        return ""
    }

    /* Split the given categories and translate them, fall back to "generic" if not given */
    @JvmStatic
    fun getCategories(res: Resources, item: HelplineItem?): String {
        if (item != null) {
            val str = getDisplayString(res, item.item.categories, CATEGORY_STR_FORMAT)
            if (!TextUtils.isEmpty(str)) {
                return str
            }
        }

        return res.getString(R.string.helpline_category_generic)
    }

    /* Split and translate the given languages, return empty string if not given */
    @JvmStatic
    fun getLanguages(res: Resources, item: HelplineItem?): String {
        if (item != null) {
            return getDisplayString(res, item.item.languages, LANGUAGE_STR_FORMAT)
        }

        return ""
    }

    /* Split the content at the pipe symbol and get a resource named according to each item
       matching a pattern
     */
    private fun getDisplayString(res: Resources, content: String?, pattern: String): String {
        if (content != null && content.isNotEmpty()) {
            val listItems = TextUtils.split(content, "\\|")
            val list = ArrayList<String>()
            for (item in listItems) {
                val l = ResourceUtils.getLocalizedString(res, item, pattern)
                list.add(l)
            }
            if (list.size > 0) {
                return TextUtils.join(", ", list)
            }
            return content
        }
        return ""
    }
}

/**
 * A string resource found by a name built from a key, the key itself when there is none.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/utils/ResourceUtils.java#ResourceUtils
 */
object ResourceUtils {

    private val TAG = ResourceUtils::class.java.simpleName
    private const val DEBUG = false

    @JvmStatic
    fun getLocalizedString(res: Resources, stringName: String, stringFormat: String): String {
        var name = stringName.lowercase()
        val nonTokens = arrayOf("'", ",", "- ", "-", "(", ")")
        for (token in nonTokens) {
            name = name.replace(token, "")
        }
        val underscoreTokens = arrayOf(" ", "/")
        for (token in underscoreTokens) {
            name = name.replace(token, "_")
        }
        val nameRes = String.format(stringFormat, name)
        return getStringForResourceName(res, nameRes, stringName)
    }

    @JvmStatic
    fun getStringForResourceName(res: Resources, resourceName: String, defaultValue: String): String {
        // The model names its own package ("com.android.dialer"); here the package the app's resources are built
        // under, read from one of them, so a debug build's ".debug" id finds them too.
        val resId = res.getIdentifier(resourceName, "string", res.getResourcePackageName(R.string.helpline_category_generic))
        return if (resId <= 0) {
            if (DEBUG) Log.d(TAG, "No resource found for $resourceName")
            defaultValue
        } else {
            res.getString(resId)
        }
    }
}
