package com.yaz.dialer.core.shortcuts

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking

/**
 * The launcher shortcuts' work a test started (the favourites' refresh when their tab leaves, the usage a call reports)
 * runs on its own worker, as the model's DialerExecutor runs it, and may outlive the activity or the test: a test that
 * starts it waits for it before Robolectric resets the sandbox it works in. Each object's scope read by reflection,
 * then its children joined until none is left, as IntelliJ's CoroutinesTestUtil waits for a scope's children
 * (scope.coroutineContext.job.children.toList().joinAll()):
 * https://github.com/JetBrains/intellij-community/blob/master/platform/testFramework/src/com/intellij/testFramework/utils/coroutines/CoroutinesTestUtil.kt
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/shortcuts/ShortcutRefresher.java#refresh
 */
internal fun awaitShortcutWork() {
    val scopes = listOf(
        ShortcutRefresher::class.java to "serial",
        ShortcutUsageReporter::class.java to "scope"
    ).map { (owner, name) ->
        owner.getDeclaredField(name).apply { isAccessible = true }.get(null) as CoroutineScope
    }
    runBlocking {
        for (cs in scopes) {
            while (cs.coroutineContext.job.children.toList().isNotEmpty()) {
                cs.coroutineContext.job.children.toList().joinAll()
            }
        }
    }
}
