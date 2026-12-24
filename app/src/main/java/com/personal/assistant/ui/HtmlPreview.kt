package com.personal.assistant.ui

import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.personal.assistant.files.Preview

/** Idea 20: a page shown with no network and no files. The only use of WebView in the app. */
@Composable
fun HtmlPreview(html: String, script: Boolean, modifier: Modifier = Modifier) {
    // A new view when the switch changes, so nothing from a running script stays.
    key(script) {
        AndroidView(
            modifier = modifier,
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = script
                    settings.blockNetworkLoads = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                    }
                    loadDataWithBaseURL(null, Preview.sealed(html), "text/html", "utf-8", null)
                }
            },
            onRelease = { it.destroy() }
        )
    }
}
