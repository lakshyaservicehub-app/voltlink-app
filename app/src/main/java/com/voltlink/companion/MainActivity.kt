package com.voltlink.companion

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.Executor

/**
 * VoltLink shell + device features that work WITHOUT the scooter:
 *   - real biometric / device-credential lock
 *   - real local notifications (test + daily reminder)
 *
 * The scooter engine (connect / lock / CAN / install) is still not included.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createNotificationChannel()
        requestNotifPermissionIfNeeded()

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.setSupportZoom(false)
            settings.builtInZoomControls = false
            settings.displayZoomControls = false
            settings.textZoom = 100
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setBackgroundColor(0xFF0A0D11.toInt())
            webViewClient = WebViewClient()
        }
        setContentView(webView)
        webView.addJavascriptInterface(Bridge(), "VoltLink")
        webView.loadUrl("file:///android_asset/index.html")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })
    }

    private fun toJs(fn: String) { webView.post { webView.evaluateJavascript(fn, null) } }

    /** JS bridge — device features only, no scooter access. */
    inner class Bridge {
        @JavascriptInterface fun authenticate() { runOnUiThread { showBiometric() } }
        @JavascriptInterface fun enableDailyReminder(hour: Int, minute: Int) { Reminders.scheduleDaily(this@MainActivity, hour, minute) }
        @JavascriptInterface fun cancelDailyReminder() { Reminders.cancel(this@MainActivity) }
        @JavascriptInterface fun notifyNow(title: String, text: String) { Reminders.notifyNow(this@MainActivity, title, text) }
    }

    private fun showBiometric() {
        val auths = BiometricManager.Authenticators.BIOMETRIC_WEAK
        if (BiometricManager.from(this).canAuthenticate(auths) != BiometricManager.BIOMETRIC_SUCCESS) {
            toJs("window.__authResult && window.__authResult('fallback')"); return
        }
        val executor: Executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                toJs("window.__authResult && window.__authResult('ok')")
            }
            override fun onAuthenticationError(code: Int, msg: CharSequence) {
                toJs("window.__authResult && window.__authResult('fallback')")
            }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock VoltLink")
            .setSubtitle("Confirm it's you")
            .setNegativeButtonText("Use PIN")
            .setAllowedAuthenticators(auths)
            .build()
        prompt.authenticate(info)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel("voltlink", "VoltLink", NotificationManager.IMPORTANCE_DEFAULT)
            ch.description = "Ride summaries and alerts"
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        }
    }
}
