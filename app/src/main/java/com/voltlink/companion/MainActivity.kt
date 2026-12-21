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
import android.content.Intent
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.voltlink.companion.scooter.model.ModApp
import com.voltlink.companion.scooter.model.ScooterManager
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
 * The scooter engine (discover / connect / install / shell) lives in the
 * com.voltlink.companion.scooter package and is exposed to the WebView UI
 * through the Bridge below. It is derived from ola-s1-mods (GPL-3.0); see NOTICE.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView

    private val uiScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val scooter by lazy {
        ScooterManager(applicationContext).also { sm ->
            sm.onLog = { line -> emit("log", JSONObject().put("line", line)) }
        }
    }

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

    /**
     * Pushes a typed event to the UI. The web layer implements:
     *   window.__voltlink = (type, payload) => { ... }   // payload is a parsed object
     * Backward-compatible: if that hook is absent nothing breaks.
     */
    private fun emit(type: String, payload: JSONObject) {
        val p = JSONObject.quote(payload.toString())
        toJs("window.__voltlink && window.__voltlink('$type', JSON.parse($p))")
    }

    private fun fail(op: String, e: Throwable) =
        emit("error", JSONObject().put("op", op).put("message", (e.message ?: e.toString())))

    /**
     * JS bridge. Device features (authenticate / reminders) plus the scooter engine.
     * Every scooter call is async: results arrive via window.__voltlink(type, payload).
     */
    inner class Bridge {
        // --- device features (unchanged) ---
        @JavascriptInterface fun authenticate() { runOnUiThread { showBiometric() } }
        @JavascriptInterface fun enableDailyReminder(hour: Int, minute: Int) { Reminders.scheduleDaily(this@MainActivity, hour, minute) }
        @JavascriptInterface fun cancelDailyReminder() { Reminders.cancel(this@MainActivity) }
        @JavascriptInterface fun notifyNow(title: String, text: String) { Reminders.notifyNow(this@MainActivity, title, text) }

        // --- scooter engine ---

        /** Auto-discover the scooter on the local hotspot. Emits "scanResult" {found, ip, scope}. */
        @JavascriptInterface fun scooterScan() = uiScope.launch {
            try {
                val found = scooter.autoDiscover()
                emit("scanResult", JSONObject()
                    .put("found", found != null)
                    .put("ip", found?.ip ?: "")
                    .put("scope", found?.scope ?: JSONObject.NULL))
            } catch (e: Exception) { fail("scan", e) }
        }

        /** Quick reachability test of port 50005. Emits "portTest" {open, ip}. */
        @JavascriptInterface fun scooterTest(ip: String) = uiScope.launch {
            try {
                val open = scooter.testConnection(ip.trim())
                emit("portTest", JSONObject().put("open", open).put("ip", ip.trim()))
            } catch (e: Exception) { fail("test", e) }
        }

        /** Connect the gRPC diagnostics link. ip blank -> auto-discover. Emits "connected" {model, moveOs, supported}. */
        @JavascriptInterface fun scooterConnect(ip: String) = uiScope.launch {
            try {
                var target = ip.trim()
                if (target.isBlank()) { target = scooter.autoDiscover()?.ip ?: "" }
                if (target.isBlank()) { fail("connect", IllegalStateException("No scooter found on the hotspot")); return@launch }
                scooter.connect(target)
                val s = scooter.fetchVehicleSummary()
                emit("connected", JSONObject()
                    .put("ip", target)
                    .put("model", s.model)
                    .put("moveOs", s.moveOs)
                    .put("supported", s.supported))
            } catch (e: Exception) { fail("connect", e) }
        }

        /** Run the full 1-click setup. selectedIds = JSON array of ModApp ids, e.g. ["balls","android_auto"]. Emits "setupDone" {success}. */
        @JavascriptInterface fun scooterRunSetup(selectedIds: String) = uiScope.launch {
            try {
                val ids = parseIds(selectedIds)
                val apps = ModApp.values().filter { ids.isEmpty() || it.id in ids }.toSet()
                scooter.runFullSetup(apps)
                emit("setupDone", JSONObject().put("success", scooter.setupSuccess.value))
            } catch (e: Exception) { fail("setup", e) }
        }

        /** Install one bundled mod by id. Emits "modInstalled" {id, result}. */
        @JavascriptInterface fun scooterInstallMod(id: String) = uiScope.launch {
            try {
                val app = ModApp.values().firstOrNull { it.id == id }
                    ?: throw IllegalArgumentException("Unknown mod: $id")
                val res = scooter.installSingleModApp(app)
                emit("modInstalled", JSONObject().put("id", id).put("result", res))
            } catch (e: Exception) { fail("installMod", e) }
        }

        /** Launch an app on the scooter display. Emits "launched" {pkg, ok}. */
        @JavascriptInterface fun scooterLaunch(pkg: String) = uiScope.launch {
            try { emit("launched", JSONObject().put("pkg", pkg).put("ok", scooter.openApp(pkg))) }
            catch (e: Exception) { fail("launch", e) }
        }

        /** Uninstall a package from the scooter. Emits "uninstalled" {pkg, result}. */
        @JavascriptInterface fun scooterUninstall(pkg: String) = uiScope.launch {
            try { emit("uninstalled", JSONObject().put("pkg", pkg).put("result", scooter.uninstallPackage(pkg))) }
            catch (e: Exception) { fail("uninstall", e) }
        }

        /** Live RAM stats. Emits "ram" {totalMb, usedMb, freeMb}. */
        @JavascriptInterface fun scooterRam() = uiScope.launch {
            try {
                val r = scooter.fetchRamInfo()
                if (r == null) emit("ram", JSONObject().put("available", false))
                else emit("ram", JSONObject().put("available", true)
                    .put("totalMb", r.totalMb).put("usedMb", r.usedMb).put("freeMb", r.freeMb))
            } catch (e: Exception) { fail("ram", e) }
        }

        /** Vehicle hardware/OS info. Emits "info" {model, moveOs, android, uid, mode}. */
        @JavascriptInterface fun scooterInfo() = uiScope.launch {
            try {
                val i = scooter.fetchScooterInfo()
                emit("info", JSONObject()
                    .put("model", i.model).put("moveOs", i.buildId)
                    .put("android", i.androidVersion).put("uid", i.uid).put("mode", i.scooterMode))
            } catch (e: Exception) { fail("info", e) }
        }

        /** Capture the scooter screen as a base64 PNG. Emits "screenshot" {pngBase64, w, h}. */
        @JavascriptInterface fun scooterScreenshot() = uiScope.launch {
            try {
                val bmp = scooter.captureScreenshot()
                val bos = ByteArrayOutputStream()
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bos)
                val b64 = Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
                emit("screenshot", JSONObject().put("pngBase64", b64).put("w", bmp.width).put("h", bmp.height))
            } catch (e: Exception) { fail("screenshot", e) }
        }

        /** Run a raw root shell command on the head unit (advanced). Emits "shell" {command, output}. */
        @JavascriptInterface fun scooterShell(command: String) = uiScope.launch {
            try { emit("shell", JSONObject().put("command", command).put("output", scooter.runRootShell(command))) }
            catch (e: Exception) { fail("shell", e) }
        }

        /** Live vehicle telemetry. Emits "telemetry" with nulls shown as -1 (UI renders "—"). */
        @JavascriptInterface fun scooterTelemetry() = uiScope.launch {
            try {
                val t = scooter.fetchTelemetry()
                emit("telemetry", JSONObject()
                    .put("soc", t.socPct ?: -1)
                    .put("rangeKm", t.rangeKm ?: -1)
                    .put("odoKm", t.odoKm ?: -1)
                    .put("battTempC", t.battTempC ?: -1)
                    .put("rangeFullKm", t.rangeFullKm ?: -1)
                    .put("matched", JSONArray(t.matched)))
            } catch (e: Exception) { fail("telemetry", e) }
        }

        /** Raw telemetry sources, so the exact data keys can be confirmed. Emits "telemetryDump" {text}. */
        @JavascriptInterface fun scooterTelemetryDump() = uiScope.launch {
            try { emit("telemetryDump", JSONObject().put("text", scooter.dumpTelemetrySources())) }
            catch (e: Exception) { fail("telemetryDump", e) }
        }

        /** Diagnose why a connection fails: tells apart "not on hotspot" vs "port 50005 closed". Emits "diagnosis". */
        @JavascriptInterface fun scooterDiagnose() = uiScope.launch {
            try {
                val d = scooter.diagnoseConnection()
                val arr = JSONArray()
                d.devices.forEach { arr.put(JSONObject().put("ip", it.first).put("open", it.second)) }
                emit("diagnosis", JSONObject()
                    .put("verdict", d.verdict)
                    .put("detail", d.detail)
                    .put("portOpenIp", d.portOpenIp ?: JSONObject.NULL)
                    .put("devices", arr))
            } catch (e: Exception) { fail("diagnose", e) }
        }

        /** Wake/sleep the head-unit display (infotainment screen only). Emits "screen" {on}. */
        @JavascriptInterface fun scooterScreen(on: Boolean) = uiScope.launch {
            try { scooter.setScreen(on); emit("screen", JSONObject().put("on", on)) }
            catch (e: Exception) { fail("screen", e) }
        }

        /** Drop the connection. */
        @JavascriptInterface fun scooterDisconnect() { try { scooter.disconnect() } catch (_: Exception) {} }

        /**
         * Hands vehicle-control actions (lock / unlock / boot) to the official Ola
         * Electric companion app, which performs them over Ola's supported link.
         * Opens the app if installed, otherwise its Play Store listing.
         * Emits "official" {installed}.
         */
        @JavascriptInterface fun openOfficialApp() = runOnUiThread {
            val pkg = "com.olaelectric.companion"
            val launch = packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launch)
                emit("official", JSONObject().put("installed", true))
            } else {
                val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    startActivity(market)
                } catch (_: Exception) {
                    startActivity(Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://play.google.com/store/apps/details?id=$pkg"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                emit("official", JSONObject().put("installed", false))
            }
        }

        private fun parseIds(json: String): Set<String> = try {
            val arr = JSONArray(json); (0 until arr.length()).map { arr.getString(it) }.toSet()
        } catch (_: Exception) { emptySet() }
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
