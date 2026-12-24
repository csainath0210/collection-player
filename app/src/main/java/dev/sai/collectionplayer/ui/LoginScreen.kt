package dev.sai.collectionplayer.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.view.ViewGroup.LayoutParams
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/** Instagram's own login or security check page. The app only watches for navigation, never the page's contents. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(startUrl: String, onNavigated: () -> Unit, modifier: Modifier = Modifier) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }

    BackHandler(enabled = canGoBack) { webView?.goBack() }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                        !isLoginHost(request.url)

                    // Login finishes without a full page load, so page events alone would miss it.
                    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                        canGoBack = view.canGoBack()
                        onNavigated()
                    }

                    override fun onPageFinished(view: WebView, url: String?) = onNavigated()
                }
                loadUrl(startUrl)
                webView = this
            }
        },
        onRelease = { it.destroy() },
    )
}

/** Facebook is allowed because Instagram offers it as a login option. Blocks app-open links too. */
private fun isLoginHost(url: Uri): Boolean {
    val host = url.host ?: return false
    return url.scheme == "https" &&
        listOf("instagram.com", "facebook.com").any { host == it || host.endsWith(".$it") }
}
