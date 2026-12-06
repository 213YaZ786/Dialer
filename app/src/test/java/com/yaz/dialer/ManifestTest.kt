package com.yaz.dialer

import java.io.File
import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

// Requests.md point 5, read in the merged manifest the unit tests run on, named by the Android Gradle plugin in
// com/android/tools/test_config.properties (android_merged_manifest), as Store's ManifestTest reads it
// (https://github.com/213YaZ786/Store/blob/main/app/src/test/java/com/yaz/store/ManifestTest.kt), written as Contacts'
// ManifestTest of its point 8: Store's door as StoreLink's header asks for it (the permission and Store in the
// queries; in a debug build the debug Store and its own permission too), and enforceIntentFilter on the application
// while every component other apps or the system reach keeps its filters. Both builds: the debug build's merged
// manifest, the main manifest the release build merges alone, and the release build's merged manifest once built.
class ManifestTest {

    private val android = "http://schemas.android.com/apk/res/android"

    private fun props(): Properties {
        val props = Properties()
        val stream = javaClass.classLoader!!.getResourceAsStream("com/android/tools/test_config.properties")
        assertNotNull("test_config.properties missing", stream)
        stream!!.use { props.load(it) }
        return props
    }

    private fun parse(file: File): Element {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(file).documentElement
    }

    private fun merged(): Element = parse(File(props().getProperty("android_merged_manifest")))

    // The module's folder: the merged manifest sits under its build/ folder.
    private fun module(): File {
        var dir: File? = File(props().getProperty("android_merged_manifest")).absoluteFile
        while (dir != null && dir.name != "build") dir = dir.parentFile
        return dir!!.parentFile
    }

    private fun Element.attr(name: String): String = getAttributeNS(android, name)

    private fun Element.all(tag: String): List<Element> {
        val nodes = getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private fun Element.permissions(): Set<String> = all("uses-permission").map { it.attr("name") }.toSet()

    private fun Element.packagesSeen(): Set<String> = all("queries").flatMap { it.all("package") }.map { it.attr("name") }.toSet()

    private fun application(): Element = merged().all("application").single()

    private fun component(tag: String, name: String): Element = application().all(tag).single { it.attr("name") == name }

    private fun actions(component: Element): Set<String> = component.all("action").map { it.attr("name") }.toSet()

    @Test
    fun `the application enforces intent filters and keeps memtag sync`() {
        val application = application()
        assertEquals("enforceIntentFilter", application.attr("intentMatchingFlags"))
        assertEquals("sync", application.attr("memtagMode"))
    }

    // Predictive back off (the user, 2026-12-04), the opt-out of https://developer.android.com/guide/navigation/custom-back/predictive-back-gesture#opt-predictive
    @Test
    fun `the application turns predictive back off`() {
        assertEquals("false", application().attr("enableOnBackInvokedCallback"))
    }

    // The unit tests run on the debug build, whose manifest adds the debug Store and its door (src/debug/AndroidManifest.xml).
    @Test
    fun `the debug build asks for both doors and sees both Stores`() {
        val manifest = merged()
        assertTrue("com.yaz.store.permission.DOOR" in manifest.permissions())
        assertTrue("com.yaz.store.debug.permission.DOOR" in manifest.permissions())
        assertTrue("com.yaz.store" in manifest.packagesSeen())
        assertTrue("com.yaz.store.debug" in manifest.packagesSeen())
    }

    // The release build merges src/main alone: Store's door and Store, never the debug Store.
    @Test
    fun `the release build asks for Store's door and sees Store alone`() {
        val main = parse(File(module(), "src/main/AndroidManifest.xml"))
        assertTrue("com.yaz.store.permission.DOOR" in main.permissions())
        assertTrue("com.yaz.store" in main.packagesSeen())
        assertFalse(main.permissions().any { it.startsWith("com.yaz.store.debug") })
        assertFalse("com.yaz.store.debug" in main.packagesSeen())
        assertEquals("enforceIntentFilter", main.all("application").single().attr("intentMatchingFlags"))
    }

    // The release build's merged manifest, read the same way when build.sh has built it, as Store's ManifestTest reads its own;
    // one older than the main manifest is a former build's, left unread.
    @Test
    fun `the release manifest when built carries the door and enforces intent filters`() {
        val release = File(module(), "build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml")
        if (!release.isFile || release.lastModified() < File(module(), "src/main/AndroidManifest.xml").lastModified()) return
        val manifest = parse(release)
        assertEquals("enforceIntentFilter", manifest.all("application").single().attr("intentMatchingFlags"))
        assertTrue("com.yaz.store.permission.DOOR" in manifest.permissions())
        assertTrue("com.yaz.store" in manifest.packagesSeen())
        assertFalse(manifest.permissions().any { it.startsWith("com.yaz.store.debug") })
        assertFalse("com.yaz.store.debug" in manifest.packagesSeen())
    }

    @Test
    fun `MainActivity keeps every action other apps and the system send it`() {
        val main = component("activity", "com.yaz.dialer.MainActivity")
        assertEquals("true", main.attr("exported"))
        assertEquals(
            setOf(
                "android.intent.action.MAIN",
                "android.intent.action.DIAL",
                "android.intent.action.VIEW",
                "android.intent.action.CALL_BUTTON",
                "com.android.phone.action.TOUCH_DIALER",
                "com.android.phone.action.RECENT_CALLS",
                "com.dialer.app.action.SHOW_NUMBER"
            ),
            actions(main)
        )
        // Requests.md point 26: the launcher's static shortcuts, the model's MainActivity meta-data.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/AndroidManifest.xml#MainActivity
        val shortcuts = main.all("meta-data").single { it.attr("name") == "android.app.shortcuts" }
        assertTrue(shortcuts.attr("resource").isNotEmpty())
    }

    // Requests.md point 26: the shortcuts' invisible caller, as the model declares it: not exported, no filter, so only
    // the shortcuts the app publishes start it.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/AndroidManifest.xml#CallContactActivity
    @Test
    fun `the shortcuts' call activity has no filter and is not exported`() {
        val callContact = component("activity", "com.yaz.dialer.core.shortcuts.CallContactActivity")
        assertEquals("false", callContact.attr("exported"))
        assertTrue(callContact.all("intent-filter").isEmpty())
        assertEquals("true", callContact.attr("noHistory"))
        assertEquals("true", callContact.attr("excludeFromRecents"))
    }

    // Reached only by the app's own explicit intents and PendingIntents: not exported, no filter, so no intent of
    // ours is ever checked against one (AOSP's SaferIntentUtils skips a component without filters).
    @Test
    fun `the call screen and the notifications' receiver have no filter and are not exported`() {
        val call = component("activity", "com.yaz.dialer.feature.call.CallActivity")
        assertEquals("false", call.attr("exported"))
        assertTrue(call.all("intent-filter").isEmpty())
        val actionsReceiver = component("receiver", "com.yaz.dialer.core.call.CallActionReceiver")
        assertEquals("false", actionsReceiver.attr("exported"))
        assertTrue(actionsReceiver.all("intent-filter").isEmpty())
    }

    @Test
    fun `the system's components keep their filters behind the system's permissions`() {
        val inCall = component("service", "com.yaz.dialer.core.call.DialerInCallService")
        assertEquals(setOf("android.telecom.InCallService"), actions(inCall))
        assertEquals("android.permission.BIND_INCALL_SERVICE", inCall.attr("permission"))
        val screening = component("service", "com.yaz.dialer.core.call.Screening")
        assertEquals(setOf("android.telecom.CallScreeningService"), actions(screening))
        assertEquals("android.permission.BIND_SCREENING_SERVICE", screening.attr("permission"))
        val missed = component("receiver", "com.yaz.dialer.core.call.MissedCallReceiver")
        assertEquals(setOf("android.telecom.action.SHOW_MISSED_CALLS_NOTIFICATION"), actions(missed))
        assertEquals("android.permission.MODIFY_PHONE_STATE", missed.attr("permission"))
        val updated = component("receiver", "com.yaz.dialer.core.update.UpdatedReceiver")
        assertEquals(setOf("android.intent.action.MY_PACKAGE_REPLACED"), actions(updated))
        assertEquals("false", updated.attr("exported"))
    }
}
