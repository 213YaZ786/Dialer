/*
 * A helpline's site, shown as LineageOS's Dialer shows it: a dialog holding a WebView, cookies refused, the page asked
 * with "no-cache" and "Do not track", a loading mark until the page has finished, the history cleared at OK and at
 * dismissal. Copyright (C) 2019-2023 The LineageOS Project, Apache License 2.0:
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/HelplineActivity.java#fillOrHideDialogRow
 * not ported: initiateCall, onCreate, onCreateOptionsMenu, onItemClicked, onLoadCompleted, onLoadListProgress, onOptionsItemSelected, onPause, prefs, getPrefs, showHelp, showMoreInfo, showUi, setupInsets (in app/src/main/java/com/yaz/dialer/feature/helplines/HelplinesScreen.kt#HelplinesRoute)
 * not ported: fillOrHideDialogRow (in app/src/main/java/com/yaz/dialer/feature/helplines/HelplinesScreen.kt#fillOrHideDialogRow)
 *
 * Hardened beyond the model, each setting taken from a maintained app that loads content it does not trust:
 * GrapheneOS PdfViewer (MIT, Copyright GrapheneOS): content and file access off, no cache, cookies refused, its
 * client's shouldOverrideUrlLoading and onRenderProcessGone, its purge of the WebView when it leaves;
 * https://raw.githubusercontent.com/GrapheneOS/PdfViewer/main/app/src/main/java/app/grapheneos/pdfviewer/PdfViewerScreen.kt#createWebViewClient
 * https://raw.githubusercontent.com/GrapheneOS/PdfViewer/main/app/src/main/java/app/grapheneos/pdfviewer/PdfViewerScreen.kt#purgeWebView
 * Thunderbird for Android (Apache License 2.0): JavaScript off for content from outside, the zoom of a page read in a
 * small window.
 * https://raw.githubusercontent.com/thunderbird/thunderbird-android/main/legacy/ui/legacy/src/main/java/com/fsck/k9/view/MessageWebView.kt#configure
 * DuckDuckGo Android (Apache License 2.0, Copyright DuckDuckGo): its clearing of a WebView's data, run at the purge.
 * https://raw.githubusercontent.com/duckduckgo/Android/main/app/src/main/java/com/duckduckgo/app/browser/WebDataManager.kt#clearData
 */
package com.yaz.dialer.feature.helplines

import android.content.pm.PackageManager
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.yaz.dialer.ui.component.LoadingMark
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.ZoneAlertDialog

/**
 * Whether a helpline's website may be opened: an https address with a host, nothing else (an http, file, content,
 * intent or javascript address is never loaded; the details then show it as text). The host test of PdfViewer's
 * shouldInterceptRequest (its url.host), on the scheme too.
 * https://raw.githubusercontent.com/GrapheneOS/PdfViewer/main/app/src/main/java/app/grapheneos/pdfviewer/PdfViewerScreen.kt#createWebViewClient
 * not ported: fromAsset, shouldInterceptRequest (platform: the site comes from the network)
 */
internal fun isHttpsSite(content: String?): Boolean {
    if (content.isNullOrEmpty()) return false
    val url = Uri.parse(content)
    return url.scheme == "https" && !url.host.isNullOrEmpty()
}

/**
 * The WebView's client: the model's (shouldOverrideUrlLoading, onPageFinished hiding the loading mark) hardened as
 * PdfViewer's. The rule: https only, always. A redirect of the page being loaded (request.isRedirect, the site's own
 * answer) is followed wherever the site sends it, so a site that moved still opens. A link the person taps is followed
 * only on the host of the page shown (the WebView's url, after its redirects). Anything else is refused (true:
 * handled, so nothing loads, no intent is sent and no other app opens). A renderer that crashed or was killed closes
 * the dialog ([onRenderProcessGone]) and is reported handled, so it never takes the app down (PdfViewer returns false
 * for a kill: true here for both, the WebView then purged by the dialog leaving).
 * https://raw.githubusercontent.com/GrapheneOS/PdfViewer/main/app/src/main/java/app/grapheneos/pdfviewer/PdfViewerScreen.kt#createWebViewClient
 * not ported: fromAsset, shouldInterceptRequest (platform: the site comes from the network)
 */
internal fun createWebViewClient(onPageFinished: () -> Unit, onRenderProcessGone: () -> Unit): WebViewClient {
    return object : WebViewClient() {
        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest
        ): Boolean {
            val url = request.url
            if (url.scheme != "https" || url.host.isNullOrEmpty()) return true
            if (request.isRedirect) return false
            val shown = view.url?.let { Uri.parse(it).host }
            return shown == null || url.host != shown
        }

        override fun onPageFinished(view: WebView, url: String) {
            super.onPageFinished(view, url)
            onPageFinished()
        }

        override fun onRenderProcessGone(
            view: WebView,
            detail: RenderProcessGoneDetail
        ): Boolean {
            onRenderProcessGone()
            return true
        }
    }
}

/**
 * The WebView's settings: Thunderbird's configure for content from outside (JavaScript off, the page zoomed to the
 * window's width, pinch zoom without on-screen buttons where the screen takes two fingers) and PdfViewer's (content
 * and file access off, no cache, cookies refused). The manifest switches Safe Browsing and the WebView's metrics off,
 * as GrapheneOS's PdfViewer and DuckDuckGo do, since Safe Browsing can send the visited address to Google. No JavaScript interface,
 * no WebChromeClient (so no file chooser, no geolocation prompt, no new window) and no DownloadListener are ever set.
 * https://raw.githubusercontent.com/thunderbird/thunderbird-android/main/legacy/ui/legacy/src/main/java/com/fsck/k9/view/MessageWebView.kt#configure
 * not ported: configureDarkLightMode, textZoom, blockNetworkData, setWebContentsDebuggingEnabled, setLayerType, isLongClickable (platform: a live site shown as published)
 */
internal fun WebView.configure(onPageFinished: () -> Unit, onRenderProcessGone: () -> Unit) {
    isVerticalScrollBarEnabled = true
    scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
    with(settings) {
        setSupportZoom(true)
        builtInZoomControls = true
        useWideViewPort = true
        loadWithOverviewMode = true
        javaScriptEnabled = false
        loadsImagesAutomatically = true
        allowContentAccess = false
        allowFileAccess = false
        cacheMode = WebSettings.LOAD_NO_CACHE
    }
    disableDisplayZoomControls()
    overScrollMode = View.OVER_SCROLL_NEVER
    // Disable cookies
    CookieManager.getInstance().setAcceptCookie(false)
    webViewClient = createWebViewClient(onPageFinished, onRenderProcessGone)
}

private fun WebView.disableDisplayZoomControls() {
    val packageManager = context.packageManager
    val supportsMultiTouch = packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH) ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_FAKETOUCH_MULTITOUCH_DISTINCT)

    settings.displayZoomControls = !supportsMultiTouch
}

/**
 * DuckDuckGo's clearData for one WebView, in its order: the cache with its disk files, the history, the web storage,
 * the form data. Run on the main thread, where the WebStorage API must be called.
 * https://raw.githubusercontent.com/duckduckgo/Android/main/app/src/main/java/com/duckduckgo/app/browser/WebDataManager.kt#clearData
 * WebViewClient's default onReceivedHttpAuthRequest cancels the request, so no credential is ever stored.
 * not ported: clearAuthentication (platform: WebViewClient's default cancels authentication)
 * not ported: clearExternalCookies (in app/src/main/java/com/yaz/dialer/feature/helplines/HelplineSite.kt#configure)
 * not ported: clearWebViewDirectories, clearOnlyDuckAiWebViewDirectories (point 137)
 * not ported: sendCrashPixel, shouldClearDuckAiData, shouldClearBrowserData (point 137)
 */
internal fun clearData(webView: WebView, webStorage: WebStorage) {
    clearWebViewCache(webView)
    clearHistory(webView)
    clearWebLocalStorage(webStorage)
    clearFormData(webView)
}

private fun clearWebViewCache(webView: WebView) {
    webView.clearCache(true)
}

private fun clearHistory(webView: WebView) {
    webView.clearHistory()
}

/**
 * The source's fallback branch: every origin's storage deleted (its selective clearing keeps a browser's other sites).
 * https://raw.githubusercontent.com/duckduckgo/Android/main/app/src/main/java/com/duckduckgo/app/browser/WebDataManager.kt#clearWebLocalStorage
 * not ported: webLocalStorageManager, androidBrowserConfigFeature (point 137)
 */
private fun clearWebLocalStorage(webStorage: WebStorage) {
    deleteAllData(webStorage)
}

private fun deleteAllData(webStorage: WebStorage) {
    // WebStorage API must be called on main thread
    webStorage.deleteAllData()
}

private fun clearFormData(webView: WebView) {
    webView.clearFormData()
}

/**
 * PdfViewer's purge: the WebView's data cleared first ([clearData]), then taken out of its parent and destroyed.
 * https://raw.githubusercontent.com/GrapheneOS/PdfViewer/main/app/src/main/java/app/grapheneos/pdfviewer/PdfViewerScreen.kt#purgeWebView
 * not ported: removeJavascriptInterface (point 137)
 */
internal fun purgeWebView(webView: WebView) {
    clearData(webView, WebStorage.getInstance())
    (webView.parent as? ViewGroup)?.removeView(webView)
    webView.destroy()
}

/**
 * The model's website dialog (fillOrHideDialogRow's click): the WebView hidden and the loading mark shown until
 * onPageFinished, the page asked with its headers, OK and a dismissal clearing the history; drawn on the kit's
 * ZoneAlertDialog with QuietButton as the details. [onDismiss] closes it, also when the renderer is gone.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/helplines/HelplineActivity.java#fillOrHideDialogRow
 * https://raw.githubusercontent.com/GrapheneOS/PdfViewer/main/app/src/main/java/app/grapheneos/pdfviewer/PdfViewerScreen.kt#purgeWebView
 * not ported: initiateCall, onCreate, onCreateOptionsMenu, onItemClicked, onLoadCompleted, onLoadListProgress, onOptionsItemSelected, onPause, prefs, getPrefs, showHelp, showMoreInfo, showUi, setupInsets (in app/src/main/java/com/yaz/dialer/feature/helplines/HelplinesScreen.kt#HelplinesRoute)
 * not ported: fillOrHideDialogRow (in app/src/main/java/com/yaz/dialer/feature/helplines/HelplinesScreen.kt#fillOrHideDialogRow)
 */
@Composable
internal fun HelplineSiteDialog(content: String, onDismiss: () -> Unit) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var finished by remember { mutableStateOf(false) }
    // Clear any WebView history
    val dismiss = {
        webView?.clearHistory()
        onDismiss()
    }
    ZoneAlertDialog(
        onDismissRequest = dismiss,
        text = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            configure(onPageFinished = { finished = true }, onRenderProcessGone = onDismiss)
                            // Override headers to disable cache and add "Do not track"
                            val headers = HashMap<String, String>(3)
                            headers["Pragma"] = "no-cache"
                            headers["Cache-Control"] = "no-cache"
                            headers["DNT"] = "1"
                            // Start loading the URL
                            loadUrl(content, headers)
                        }.also { webView = it }
                    },
                    update = { it.visibility = if (finished) View.VISIBLE else View.INVISIBLE },
                    onRelease = { releasingWebView ->
                        webView = null
                        purgeWebView(releasingWebView)
                    },
                    modifier = Modifier.fillMaxSize()
                )
                if (!finished) LoadingMark(size = 72.dp)
            }
        },
        confirmButton = { QuietButton(onClick = dismiss) { Text(stringResource(android.R.string.ok)) } }
    )
}
