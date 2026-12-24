package com.yaz.dialer.screenshot

import android.Manifest
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.net.Uri
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.compose.runtime.collection.MutableVector
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onRoot
import com.yaz.dialer.core.helplines.HelplineItem
import com.yaz.dialer.core.helplines.Item
import com.yaz.dialer.feature.helplines.HelplinesRoute
import com.yaz.dialer.feature.helplines.HelplinesScreen
import com.yaz.dialer.feature.helplines.configure
import com.yaz.dialer.feature.helplines.createWebViewClient
import com.yaz.dialer.feature.helplines.isHttpsSite
import com.yaz.dialer.feature.helplines.purgeWebView
import org.robolectric.shadows.ShadowSubscriptionManager.SubscriptionInfoBuilder
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.R
import com.yaz.dialer.data.settings.BlockedPrefix
import com.yaz.dialer.data.settings.PrefixAction
import com.yaz.dialer.data.settings.PrefixStore
import com.yaz.dialer.feature.main.rememberSetupTiles
import com.yaz.dialer.feature.settings.SettingsScreen
import com.yaz.dialer.navigation.ReadableScroll
import com.yaz.dialer.ui.component.SetupTile
import com.yaz.dialer.ui.component.left
import com.yaz.dialer.ui.glass.glassLookOf
import com.yaz.dialer.ui.theme.DialerDarkColors
import com.yaz.dialer.ui.theme.DialerLightColors
import com.yaz.dialer.ui.theme.DialerSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Requests.md points 129 to 132, 135 and 136 (lot 6a), 133, 134 and 137 (lot 6b), each behaviour proved on the app's own Settings and guide drawn
 * through MainActivity's DialerSurface, as SettingsBothWaysTest draws Settings (settingsAbout) and taps a node found by
 * its text; a dialog with a text field never rests, so its frames are run by hand as ReviewScreenshotTest's
 * openRestless runs them; the activity paused and resumed as PermissionAskTest's showsTheListComingBack does.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ListsBehaviourTest.kt#ListsBehaviourTest
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/SettingsBothWaysTest.kt#settingsAbout
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ReviewScreenshotTest.kt#openRestless
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/ui/component/PermissionAskTest.kt#showsTheListComingBack
 * not ported: firstFrame, tabs, longPressed, clickLabel (ListsBehaviourTest's tabs and menus: Settings is drawn here)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class SettingsBehaviourTest : ScreenshotBase() {

    // Telecom's quick responses page, so the Calls section shows its tile as on a phone (SettingsScreenshotTest's).
    @Before
    fun telecomQuickResponses() {
        RuntimeEnvironment.setQualifiers(PHONE)
        val telecom = ComponentName("com.android.server.telecom", "com.android.server.telecom.RespondViaSmsSettings")
        val packages = shadowOf(compose.activity.packageManager)
        packages.addActivityIfNotPresent(telecom)
        packages.addIntentFilterForActivity(
            telecom,
            IntentFilter(TelecomManager.ACTION_SHOW_RESPOND_VIA_SMS_SETTINGS).apply { addCategory(Intent.CATEGORY_DEFAULT) }
        )
        shadowOf(compose.activity.getSystemService(TelephonyManager::class.java)).setNetworkCountryIso("fr")
    }

    private fun settingsPage() {
        compose.activity.setContent {
            with(compose.activity) { DialerSurface { ReadableScroll { SettingsScreen(onBack = {}) } } }
        }
        compose.waitForIdle()
    }

    // Brought into the page's view first: an open section pushes the rows below it out of the window.
    private fun tap(text: String) {
        compose.onAllNodesWithText(text).onFirst().performScrollTo().performClick()
        compose.waitForIdle()
    }

    // A dialog with a field: the clock held, frames run one by one, the main looper idled between them so the dialog's
    // window is laid (openRestless and framesUntil).
    private fun frames(count: Int = 30) = repeat(count) {
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeByFrame()
    }

    private fun openRestless(text: String) {
        compose.mainClock.autoAdvance = false
        compose.onAllNodesWithText(text).onFirst().performClick()
        frames()
    }

    // A node of the dialog, never of the page behind it, as ListsBehaviourTest's pillMenu finds its row.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ListsBehaviourTest.kt#pillMenu
    private fun inDialog(text: String) = hasText(text) and hasAnyAncestor(isDialog())

    private fun count(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size

    private fun stated(text: String) = compose.onAllNodes(
        SemanticsMatcher("state $text") { it.config.getOrNull(SemanticsProperties.StateDescription) == text }
    ).fetchSemanticsNodes().size

    private fun prefixes(count: Int) {
        val store: PrefixStore = GlobalContext.get().get()
        store.update { (0 until count).map { BlockedPrefix("+33281${100 + it}", "02 81 ${100 + it}", PrefixAction.BLOCK) } }
    }

    // ---- 129. Long dialogs scroll ----

    // Thirty prefixes: the last one is reached by a scroll inside the dialog, Done still shown.
    @Test
    fun prefixesScrollToTheLast() {
        prefixes(30)
        settingsPage()
        tap("Calls")
        tap("Blocked prefixes")
        compose.onAllNodesWithText("02 81 129").onFirst().performScrollTo().assertIsDisplayed()
        compose.onAllNodesWithText("Done").onFirst().assertIsDisplayed()
    }

    // The prefix entry at the 200 % font on a 360 by 640 dp phone: its last choice is reached, Save is shown.
    @Test
    fun prefixEntryAtTwiceTheFont() {
        val savedFontScale = RuntimeEnvironment.getFontScale()
        try {
            RuntimeEnvironment.setQualifiers("w360dp-h640dp-xhdpi")
            RuntimeEnvironment.setFontScale(2f)
            settingsPage()
            tap("Calls")
            tap("Blocked prefixes")
            openRestless("Add")
            compose.onNode(inDialog("Silence")).performScrollTo().assertIsDisplayed()
            frames()
            compose.onAllNodesWithText("Save").onFirst().assertIsDisplayed()
        } finally {
            RuntimeEnvironment.setFontScale(savedFontScale)
        }
    }

    // ---- 130. The prefix dialog ----

    // The title follows the choice; one line under the field; the sentences about each choice and contacts gone.
    @Test
    fun prefixDialogTitleFollowsTheChoice() {
        // Glass effects off: with the clock held, the glass dialog never reports idle again once a choice changes.
        settings.update { it.copy(glass = false) }
        settingsPage()
        tap("Calls")
        tap("Blocked prefixes")
        openRestless("Add")
        assertEquals(1, count("Block numbers starting with"))
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("0281")
        frames()
        assertEquals(1, compose.onAllNodes(hasText("Covers", substring = true)).fetchSemanticsNodes().size)
        listOf("Rejected before it rings.", "Rings without sound.", "Numbers saved in your contacts always ring.")
            .forEach { assertEquals(it, 0, count(it)) }
        compose.onNode(inDialog("Silence")).performSemanticsAction(SemanticsActions.OnClick)
        frames()
        assertEquals(1, count("Silence numbers starting with"))
        assertEquals(0, count("Block numbers starting with"))
        compose.onNode(inDialog("Silence")).assert(isSelected())
    }


    // ---- 131. Do not disturb during calls after Android's page ----

    private val dndTitle get() = compose.activity.getString(R.string.incall_enable_dnd_title)
    private val notificationManager get() = compose.activity.getSystemService(NotificationManager::class.java)

    private fun comeBack() {
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
    }

    private fun askDnd() {
        settingsPage()
        tap("Calls")
        compose.onAllNodesWithContentDescription(dndTitle).onFirst().performClick()
        compose.waitForIdle()
        assertFalse(settings.current.enableDndInCall)
    }

    // Asked, the access given in Android's page, back: the setting is on.
    @Test
    fun dndOnWhenAccessGiven() {
        shadowOf(notificationManager).setNotificationPolicyAccessGranted(false)
        askDnd()
        shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)
        comeBack()
        assertTrue(settings.current.enableDndInCall)
    }

    // Asked, the access refused, back: still off.
    @Test
    fun dndOffWhenAccessRefused() {
        shadowOf(notificationManager).setNotificationPolicyAccessGranted(false)
        askDnd()
        comeBack()
        assertFalse(settings.current.enableDndInCall)
    }

    // Back without having asked, the access given meanwhile: unchanged.
    @Test
    fun dndUnchangedWithoutAsking() {
        settings.update { it.copy(enableDndInCall = false) }
        settingsPage()
        shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)
        comeBack()
        assertFalse(settings.current.enableDndInCall)
    }

    // ---- 132. The screening role's warning above the sections ----

    private fun screeningRole(held: Boolean) {
        val roles = shadowOf(compose.activity.getSystemService(RoleManager::class.java))
        roles.addAvailableRole(RoleManager.ROLE_CALL_SCREENING)
        if (held) roles.addHeldRole(RoleManager.ROLE_CALL_SCREENING)
    }

    // Role missing, the sections folded on a phone: the warning shown; Calls opened: still once, above it.
    @Test
    fun screeningWarningAboveFoldedSections() {
        screeningRole(held = false)
        settingsPage()
        compose.onAllNodesWithText("Spam calls can ring").onFirst().assertIsDisplayed()
        tap("Calls")
        compose.onAllNodesWithText("Spam calls can ring").assertCountEquals(1)
    }

    // Role missing on a tablet: the warning shown above the list and the page.
    @Test
    fun screeningWarningOnTablet() {
        RuntimeEnvironment.setQualifiers(TABLET)
        screeningRole(held = false)
        settingsPage()
        compose.onAllNodesWithText("Spam calls can ring").onFirst().assertIsDisplayed()
        compose.onAllNodesWithText("Spam calls can ring").assertCountEquals(1)
    }

    // Role held: no warning anywhere, Calls open or not.
    @Test
    fun noScreeningWarningWhenHeld() {
        screeningRole(held = true)
        settingsPage()
        assertEquals(0, count("Spam calls can ring"))
        tap("Calls")
        assertEquals(0, count("Spam calls can ring"))
    }

    // ---- 135. A second line only for a live value ----

    // None of the eight explanations on any section; a tile with a value keeps it (Blocked prefixes, None).
    @Test
    fun noExplainingSecondLines() {
        settingsPage()
        val explanations = listOf(
            "Android's texts", "Android's list", "Android's settings", "Your carrier's", "Which SIM calls",
            "Number, alerts", "Android's sound settings", "Hearing aids, text"
        )
        listOf("Calls", "Network security", "Phone").forEach { section ->
            tap(section)
            explanations.forEach { text ->
                assertEquals("$text in $section", 0, count(text))
                assertEquals("$text as a state in $section", 0, stated(text))
            }
            if (section == "Calls") assertEquals(1, stated("None"))
        }
        // The tiles themselves are still there, named by their title.
        assertTrue(compose.onAllNodesWithContentDescription("Accessibility").fetchSemanticsNodes().isNotEmpty())
    }

    // ---- 136. The guide's Left-handed tile is a preference ----

    // Left-handed off: the tile done, not counted in the steps left, its state Off.
    @Test
    fun leftHandedIsAPreference() {
        settings.update { it.copy(leftHanded = false) }
        var tiles: List<SetupTile> = emptyList()
        compose.activity.setContent {
            val seen = rememberSetupTiles()
            SideEffect { tiles = seen }
        }
        compose.waitForIdle()
        val leftHanded = tiles.first { it.id == "leftHanded" }
        assertTrue(leftHanded.done)
        assertFalse(leftHanded.required)
        assertEquals("Off", leftHanded.state)
        assertEquals(tiles.count { it.id != "leftHanded" && !it.done }, tiles.left())
    }

    // ---- 133. A section opened under an open one is brought back into view ----

    // Calls open, Phone tapped below it on a small phone at twice the font (Phone's tiles taller than the window, so the
    // page keeps a scroll): once the fold has moved, Phone's heading is inside the window, under the title.
    @Test
    fun openedSectionComesBackIntoView() {
        val savedFontScale = RuntimeEnvironment.getFontScale()
        try {
            RuntimeEnvironment.setQualifiers("w360dp-h640dp-xhdpi")
            RuntimeEnvironment.setFontScale(2f)
            settingsPage()
            tap("Calls")
            tap("Phone")
            val heading = compose.onNode(hasText("Phone") and SemanticsMatcher("expanded") {
                it.config.getOrNull(SemanticsProperties.StateDescription) == "Expanded"
            }).fetchSemanticsNode().boundsInRoot
            val title = compose.onAllNodesWithText("Settings").onFirst().fetchSemanticsNode().boundsInRoot
            val window = compose.onRoot().fetchSemanticsNode().boundsInRoot
            assertTrue("Phone's heading at ${heading.top}, the title ends at ${title.bottom}", heading.top >= title.bottom)
            assertTrue("Phone's heading ends at ${heading.bottom}, the window at ${window.bottom}", heading.bottom <= window.bottom)
        } finally {
            RuntimeEnvironment.setFontScale(savedFontScale)
        }
    }

    // ---- 134. One icon per setting ----

    // The name of the vector an icon draws: the VectorPainter a modifier of its node holds (its name is the ImageVector's,
    // AppIcons' build(name, ...)).
    private fun vectorName(modifier: Any): String? {
        var type: Class<*>? = modifier.javaClass
        while (type != null) {
            for (field in type.declaredFields) {
                if (java.lang.reflect.Modifier.isStatic(field.modifiers)) continue
                field.isAccessible = true
                val value = field.get(modifier)
                if (value is VectorPainter) return value.javaClass.methods.first { it.name.startsWith("getName") }.invoke(value) as String
            }
            type = type.superclass
        }
        return null
    }

    // Every vector drawn under a node, its layout tree walked (the layout node's public getZSortedChildren).
    private fun vectorNames(info: LayoutInfo): List<String> {
        val here = info.getModifierInfo().mapNotNull { vectorName(it.modifier) }
        val children = info.javaClass.getMethod("getZSortedChildren").invoke(info) as MutableVector<*>
        return here + children.asMutableList().flatMap { vectorNames(it as LayoutInfo) }
    }

    // A tile of the grid: a switch or a button named by its title and saying its state (the kit's TileFace).
    private val tile = SemanticsMatcher("a tile") {
        val role = it.config.getOrNull(SemanticsProperties.Role)
        (role == Role.Switch || role == Role.Button) &&
            it.config.getOrNull(SemanticsProperties.ContentDescription) != null &&
            it.config.getOrNull(SemanticsProperties.StateDescription) != null
    }

    // Each section opened in turn: the icons of its tiles, as drawn, are all different.
    @Test
    fun noIconTwiceInASection() {
        settingsPage()
        listOf("Calls", "Network security", "Phone", "Appearance", "About").forEach { section ->
            tap(section)
            val icons = compose.onAllNodes(tile).fetchSemanticsNodes().map { node ->
                val names = vectorNames(node.layoutInfo)
                assertEquals("${node.config.getOrNull(SemanticsProperties.ContentDescription)} in $section", 1, names.size)
                names.single()
            }
            assertTrue("no tile in $section", icons.isNotEmpty())
            assertEquals("$section: $icons", icons.distinct().size, icons.size)
        }
    }

    // ---- 137. Helplines: the empty view by its cause, the site opened safely ----

    private fun helplinesPage(phoneAllowed: Boolean, vararg sims: SubscriptionInfo) {
        val app = shadowOf(compose.activity.application)
        if (phoneAllowed) app.grantPermissions(Manifest.permission.READ_PHONE_STATE)
        else app.denyPermissions(Manifest.permission.READ_PHONE_STATE)
        shadowOf(compose.activity.getSystemService(SubscriptionManager::class.java)).setActiveSubscriptionInfos(*sims)
        compose.activity.setContent {
            with(compose.activity) { DialerSurface { HelplinesRoute(onLeave = {}, onDial = {}) } }
        }
    }

    private fun waitFor(text: String) = compose.waitUntil(10_000) { count(text) > 0 }

    // The phone permission refused: the ask, never the SIM's line.
    @Test
    fun helplinesAskWhenPhoneRefused() {
        helplinesPage(phoneAllowed = false)
        waitFor("Phone access not allowed")
        compose.onAllNodesWithText("Allow").onFirst().assertIsDisplayed()
        assertEquals(0, count("Insert a SIM card and try again"))
    }

    // Allowed, no SIM: the model's line.
    @Test
    fun helplinesNoSim() {
        helplinesPage(phoneAllowed = true)
        waitFor("Insert a SIM card and try again")
        assertEquals(0, count("No helplines for this country"))
    }

    // Allowed, a SIM of a network the list has no entry for (MCC 001, ITU's test network): its own line.
    @Test
    fun helplinesNoneForTheCountry() {
        helplinesPage(
            phoneAllowed = true,
            SubscriptionInfoBuilder.newBuilder().setId(1).setMcc("001").setCountryIso("zz").buildSubscriptionInfo()
        )
        waitFor("No helplines for this country")
        assertEquals(0, count("Insert a SIM card and try again"))
    }

    // The WebView as the app builds it: JavaScript, file and content access off, no cache, cookies refused.
    @Test
    fun helplineSiteWebViewSettings() {
        CookieManager.getInstance().setAcceptCookie(true)
        val webView = WebView(compose.activity)
        webView.configure(onPageFinished = {}, onRenderProcessGone = {})
        assertFalse(webView.settings.javaScriptEnabled)
        assertFalse(webView.settings.allowFileAccess)
        assertFalse(webView.settings.allowContentAccess)
        assertEquals(WebSettings.LOAD_NO_CACHE, webView.settings.cacheMode)
        assertFalse(CookieManager.getInstance().acceptCookie())
        purgeWebView(webView)
    }

    // Leaving the site leaves no trace: DuckDuckGo's tests of clearData, on purgeWebView, read from Robolectric's
    // ShadowWebView instead of their TestWebView (Apache License 2.0).
    // https://raw.githubusercontent.com/duckduckgo/Android/main/app/src/androidTest/java/com/duckduckgo/app/browser/WebViewDataManagerTest.kt#L101-L126
    @Test
    fun whenDataClearedThenWebViewHistoryCleared() {
        val webView = WebView(compose.activity)
        purgeWebView(webView)
        assertTrue(shadowOf(webView).wasClearHistoryCalled())
    }

    @Test
    fun whenDataClearedThenWebViewCacheCleared() {
        val webView = WebView(compose.activity)
        purgeWebView(webView)
        assertTrue(shadowOf(webView).wasClearCacheCalled())
        assertTrue(shadowOf(webView).didClearCacheIncludeDiskFiles())
    }

    @Test
    fun whenDataClearedThenWebViewFormDataCleared() {
        val webView = WebView(compose.activity)
        purgeWebView(webView)
        assertTrue(shadowOf(webView).wasClearFormDataCalled())
    }

    // The WebView sends nothing to a third party: PdfViewer's and DuckDuckGo's application meta-data, metrics opted out
    // and Safe Browsing off, read back from the installed application.
    // https://raw.githubusercontent.com/GrapheneOS/PdfViewer/main/app/src/main/AndroidManifest.xml#application
    @Test
    fun helplineSiteWebViewMetricsOptOutAndNoSafeBrowsing() {
        val metaData = compose.activity.packageManager
            .getApplicationInfo(compose.activity.packageName, PackageManager.GET_META_DATA).metaData
        assertTrue(metaData.getBoolean("android.webkit.WebView.MetricsOptOut", false))
        assertFalse(metaData.getBoolean("android.webkit.WebView.EnableSafeBrowsing", true))
    }

    // Only an https address with a host is opened; in the details any other stays text with no tap.
    @Test
    fun helplineSiteHttpsOnly() {
        assertTrue(isHttpsSite("https://www.113.nl/"))
        listOf("http://www.113.nl/", "file:///sdcard/a.html", "content://x/y", "javascript:alert(1)", "intent://x#Intent;end", "https://", "")
            .forEach { assertFalse(it, isHttpsSite(it)) }
        val res = compose.activity.resources
        val plain = HelplineItem(res, Item("113", "Suicide prevention", "suicide", null, "Stichting 113", "http://www.113.nl/"), "")
        compose.activity.setContent {
            with(compose.activity) { DialerSurface { HelplinesScreen(listOf(plain), initiateCall = {}, initialDetails = plain) } }
        }
        compose.waitForIdle()
        compose.onNode(hasText("http://www.113.nl/") and hasClickAction()).assertDoesNotExist()
        val safe = HelplineItem(res, Item("113", "Suicide prevention", "suicide", null, "Stichting 113", "https://www.113.nl/"), "")
        compose.activity.setContent {
            with(compose.activity) { DialerSurface { HelplinesScreen(listOf(safe), initiateCall = {}, initialDetails = safe) } }
        }
        compose.waitForIdle()
        compose.onNode(hasText("https://www.113.nl/") and hasClickAction()).assertExists()
    }

    private fun request(address: String, redirect: Boolean = false) = object : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(address)
        override fun isForMainFrame() = true
        override fun isRedirect() = redirect
        override fun hasGesture() = !redirect
        override fun getMethod() = "GET"
        override fun getRequestHeaders(): Map<String, String> = emptyMap()
    }

    // A tapped link to another host or over http is refused (handled, nothing opens); one on the shown page's host stays.
    // The page shown: Robolectric's WebView only records the address it is given (no page is fetched), its url.
    // A renderer gone is handled, the dialog told to close.
    @Test
    fun helplineSiteKeepsItsHost() {
        var gone = false
        val client = createWebViewClient(onPageFinished = {}, onRenderProcessGone = { gone = true })
        val webView = WebView(compose.activity).apply { loadUrl("https://www.113.nl/") }
        assertTrue(client.shouldOverrideUrlLoading(webView, request("https://tracker.example/x")))
        assertTrue(client.shouldOverrideUrlLoading(webView, request("http://www.113.nl/hulp")))
        assertTrue(client.shouldOverrideUrlLoading(webView, request("intent://www.113.nl/#Intent;end")))
        assertFalse(client.shouldOverrideUrlLoading(webView, request("https://www.113.nl/hulp")))
        val crash = object : RenderProcessGoneDetail() {
            override fun didCrash() = true
            override fun rendererPriorityAtExit() = 0
        }
        assertTrue(client.onRenderProcessGone(webView, crash))
        assertTrue(gone)
        purgeWebView(webView)
    }

    // The site's own redirect is followed to another https host (113.nl to www.113.nl, a renamed helpline); never to http.
    // The client under test ports PdfViewer's:
    // https://raw.githubusercontent.com/GrapheneOS/PdfViewer/main/app/src/main/java/app/grapheneos/pdfviewer/PdfViewerScreen.kt#createWebViewClient
    // not ported: fromAsset, shouldInterceptRequest, onPageFinished, onRenderProcessGone (in app/src/main/java/com/yaz/dialer/feature/helplines/HelplineSite.kt#createWebViewClient)
    @Test
    fun helplineSiteFollowsItsRedirects() {
        val client = createWebViewClient(onPageFinished = {}, onRenderProcessGone = {})
        val webView = WebView(compose.activity).apply { loadUrl("https://113.nl/") }
        assertFalse(client.shouldOverrideUrlLoading(webView, request("https://www.113.nl/", redirect = true)))
        assertFalse(client.shouldOverrideUrlLoading(webView, request("https://www.zelfmoordpreventie.nl/", redirect = true)))
        assertTrue(client.shouldOverrideUrlLoading(webView, request("http://www.113.nl/", redirect = true)))
        purgeWebView(webView)
    }

    // The app's ground is Contacts' four halos (the user, 2026-12-24), by day and by night, on the app's own colours, as
    // DialerSurface asks for its look (quiet, liquid zones); the container's halo stands third, at the bottom left.
    // https://raw.githubusercontent.com/213YaZ786/Contacts/main/app/src/main/java/com/yaz/contacts/ui/glass/Glass.kt#glassLookOf
    @Test
    fun glassLookOfGroundIsFourHalos() {
        for ((scheme, alpha) in listOf(DialerLightColors to 0.80f, DialerDarkColors to 0.55f)) {
            val halos = glassLookOf(scheme, quiet = true, liquidZones = true).halos
            assertEquals(4, halos.size)
            val halo = halos[2]
            assertEquals(0.25f, halo.x, 0f)
            assertEquals(0.85f, halo.y, 0f)
            assertEquals(0.55f, halo.radius, 0f)
            assertEquals(scheme.primaryContainer.copy(alpha = alpha), halo.color)
        }
    }

    private companion object {
        const val PHONE = "w411dp-h914dp-420dpi"
        const val TABLET = "w1280dp-h800dp-320dpi"
    }
}
