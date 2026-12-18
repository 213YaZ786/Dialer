/*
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
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/LoadHelplinesTask.java#execute
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/HelplineItem.java#HelplineItem
 */
package com.yaz.dialer.core.helplines

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/* When loading all the items we modify the name based on the subscription.
 * Using the setter would modify it permanently, resulting in modifications on each load.
 * Therefore we don't use Item directly but use this little helper class so the modified
 * name can be stored
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/HelplineItem.java#HelplineItem
 * not ported: getItem, getName (Kotlin's properties item and name)
 */
class HelplineItem(val item: Item, val name: String) {
    constructor(res: Resources, item: Item, countryIso: String) : this(item, HelplineUtils.getName(res, item, countryIso))
}

/**
 * The helplines of every active SIM's country, each country once, sorted by name.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/LoadHelplinesTask.java#LoadHelplinesTask
 * not ported: Callback, onLoadListProgress and the Handler posting the progress (the screen shows the app's LoadingMark,
 * no percentage), the single thread ExecutorService (a suspend function on Dispatchers.IO), onLoadCompleted (the list is
 * returned).
 */
class LoadHelplinesTask(
    private val mContext: Context,
    private val mResources: Resources = mContext.resources,
    private val mSubManager: SubscriptionManager? = mContext.getSystemService(SubscriptionManager::class.java)
) {

    suspend fun execute(): List<HelplineItem> = withContext(Dispatchers.IO) {
        val helplineList = ArrayList<HelplineItem>()
        /* when the network's and the user's country iso differ from each other,
         * include the iso code in the name so one can be sure that the number is the correct
         * one (think of accidental roaming close to the country border) */
        var addCountryCode = false

        val subList = getSubscriptionInfos()
        if (subList != null) {
            val localeCountryIso = mResources.configuration.locales[0].country.lowercase()
            val alreadyProcessedMccs = ArrayList<String?>()
            for (subInfo in subList) {
                val subCountryIso = subInfo.countryIso
                if (subCountryIso != localeCountryIso) {
                    addCountryCode = true
                }

                val mcc = subInfo.mccString
                if (alreadyProcessedMccs.contains(mcc)) {
                    continue
                }
                alreadyProcessedMccs.add(mcc)

                val spn = SensitivePhoneNumbers.getInstance(mContext)
                val pns = spn.getSensitivePnInfosForMcc(mcc)
                for (item in pns) {
                    helplineList.add(HelplineItem(mResources, item, if (addCountryCode) subCountryIso else ""))
                }
            }
        }

        helplineList.sortBy { it.name }
        helplineList
    }

    /**
     * Whether execute found a SIM to read, so an empty list tells "no SIM" (the model's empty view) from "no helplines
     * for this SIM's country": execute's own getSubscriptionInfos, off the main thread as execute.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/LoadHelplinesTask.java#getSubscriptionInfos
     */
    suspend fun hasSubscriptionInfos(): Boolean = withContext(Dispatchers.IO) {
        val subList = getSubscriptionInfos()
        subList != null && subList.isNotEmpty()
    }

    // Without READ_PHONE_STATE an installed app reads no subscription (SecurityException): no list, as when the model
    // finds no SIM.
    @SuppressLint("MissingPermission")
    private fun getSubscriptionInfos(): List<SubscriptionInfo>? {
        if (mContext.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        val subManager = mSubManager ?: return null
        return runCatching {
            var subList: List<SubscriptionInfo>? = subManager.activeSubscriptionInfoList
            if (subList == null) {
                val info = subManager.getActiveSubscriptionInfo(SubscriptionManager.getDefaultVoiceSubscriptionId())
                if (info != null) {
                    subList = listOf(info)
                }
            }
            subList
        }.getOrNull()
    }
}
