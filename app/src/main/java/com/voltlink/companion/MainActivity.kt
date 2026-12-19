package com.voltlink.companion

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity

/**
 * VoltLink shell.
 *
 * The whole UI (every screen you reviewed) ships as a single offline page in
 * app/src/main/assets/index.html and renders in this WebView.
 *
 * The scooter layer is intentionally NOT included. When you implement it,
 * expose it to the UI with addJavascriptInterface(...) below, and call it from
 * the page via window.Scooter.<method>(). Example stub left commented.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
            webViewClient = WebViewClient()
            setBackgroundColor(0xFF05070A.toInt())
        }
        setContentView(webView)

        // --- Hook your native scooter engine in here when ready ---------------
        // webView.addJavascriptInterface(ScooterBridge(this), "Scooter")

        webView.loadUrl("file:///android_asset/index.html")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })

        // Edge-to-edge dark look
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }
}
