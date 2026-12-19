# Keep the JS bridge interface names intact for WebView <-> native calls.
-keepclassmembers class com.voltlink.companion.** {
    @android.webkit.JavascriptInterface <methods>;
}
