/*
 * Copyright (C) 2013 The Android Open Source Project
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
 */

package com.yaz.dialer.core.call

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.provider.Settings
import android.telecom.InCallService
import android.telecom.TelecomManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The screen of an emergency call: Telecom gives it to the phone's own Phone app (the system dialer), never to the
 * default phone app (InCallController's EmergencyInCallServiceConnection and bindToServices). When the user turned
 * that app off, Telecom's bind fails and the call goes on with no screen at all. [missing] asks the package manager
 * what Telecom asks it, so Dialer can say so before and at the call.
 */
object SystemCallScreen {

    /**
     * The system dialer's call screen is turned off: at least one of its InCallServices found and none enabled.
     * Unknown is never a warning: no system dialer, nothing found, Dialer itself the system dialer, or any failure
     * answers false.
     */
    fun missing(context: Context): Boolean = runCatching {
        val packageName = context.getSystemService(TelecomManager::class.java)?.systemDialerPackage
        if (packageName.isNullOrEmpty() || packageName == context.packageName) return@runCatching false
        val found = getInCallServiceComponents(context, packageName, null, ignoreDisabled = false)
        val enabled = getInCallServiceComponents(context, packageName, null, ignoreDisabled = true)
        found.isNotEmpty() && enabled.isEmpty()
    }.getOrDefault(false)

    /**
     * The InCallServices of [packageName] (or the one [componentName]) as Telecom lists them: every service answering
     * InCallService.SERVICE_INTERFACE, disabled ones included in the query, then kept when [ignoreDisabled] is false
     * or the service is enabled.
     * https://raw.githubusercontent.com/LineageOS/android_packages_services_Telecomm/lineage-23.0/src/com/android/server/telecom/InCallController.java#L2413-L2484
     * not ported: createContextAsUser, queryIntentServicesAsUser (platform: one user, our own context)
     * not ported: getInCallServiceType, requestedType, mKnownNonUiInCallServices (platform: Telecom's own binding types)
     * not ported: canInteractAcrossUsersOrProfiles (platform: needs cross user permissions)
     * not ported: isExternalCallsSupported, isSelfManageCallsSupported, InCallServiceInfo (platform: binding details unused here)
     * not ported: Log.i (platform: nothing of a call logged)
     */
    private fun getInCallServiceComponents(
        context: Context,
        packageName: String?,
        componentName: ComponentName?,
        ignoreDisabled: Boolean
    ): List<ComponentName> {
        val retval = mutableListOf<ComponentName>()

        val serviceIntent = Intent(InCallService.SERVICE_INTERFACE)
        if (packageName != null) {
            serviceIntent.setPackage(packageName)
        }
        if (componentName != null) {
            serviceIntent.setComponent(componentName)
        }
        val packageManager = context.packageManager

        for (entry in packageManager.queryIntentServices(
            serviceIntent,
            PackageManager.GET_META_DATA or PackageManager.MATCH_DISABLED_COMPONENTS
        )) {
            val serviceInfo = entry.serviceInfo ?: continue
            val foundComponentName = ComponentName(serviceInfo.packageName, serviceInfo.name)
            val isEnabled = isServiceEnabled(foundComponentName, serviceInfo, packageManager)
            if (!ignoreDisabled || isEnabled) {
                retval.add(foundComponentName)
            }
        }
        return retval
    }

    // https://raw.githubusercontent.com/LineageOS/android_packages_services_Telecomm/lineage-23.0/src/com/android/server/telecom/InCallController.java#L2486-L2503
    private fun isServiceEnabled(
        componentName: ComponentName,
        serviceInfo: ServiceInfo,
        packageManager: PackageManager?
    ): Boolean {
        if (packageManager == null) {
            return serviceInfo.isEnabled
        }

        val componentEnabledState = packageManager.getComponentEnabledSetting(componentName)

        if (componentEnabledState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
            return true
        }

        if (componentEnabledState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
            return serviceInfo.isEnabled
        }

        return false
    }

    /**
     * Android's page of the system dialer, where it is turned on, as PermissionHelp's openAppSettings opens Dialer's
     * own page; null when there is no system dialer.
     */
    fun settingsIntent(context: Context): Intent? {
        val packageName = runCatching { context.getSystemService(TelecomManager::class.java)?.systemDialerPackage }.getOrNull()
        if (packageName.isNullOrEmpty()) return null
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Starts [settingsIntent]; nothing when there is none or no app answers it. */
    fun openSettings(context: Context) {
        val intent = settingsIntent(context) ?: return
        runCatching { context.startActivity(intent) }
    }

    // An emergency call placed while the call screen is missing: memory only, as PostCall keeps its state. The app's
    // root turns it into a dialog; closing it clears it.
    private val _notice = MutableStateFlow(false)
    val notice: StateFlow<Boolean> = _notice.asStateFlow()

    internal fun setNotice() {
        _notice.value = true
    }

    fun clearNotice() {
        _notice.value = false
    }
}
