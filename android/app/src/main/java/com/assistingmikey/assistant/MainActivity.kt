package com.assistingmikey.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import android.speech.tts.TextToSpeech
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private lateinit var webView: WebView
    private val voiceEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!::webView.isInitialized) return
            when (intent.action) {
                "com.assistingmikey.assistant.WAKE" -> {
                    textToSpeech?.stop()
                    webView.evaluateJavascript("if(typeof stopSpeech==='function') stopSpeech();", null)
                }
                "com.assistingmikey.assistant.COMMAND" -> {
                    val command = intent.getStringExtra("text") ?: return
                    val quoted = org.json.JSONObject.quote(command)
                    webView.evaluateJavascript("if(typeof send==='function'){document.getElementById('msg').value=" + quoted + ";send();}", null)
                }
            }
        }
    }
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startWakeService()
        else Toast.makeText(this, "Microphone permission is required", Toast.LENGTH_SHORT).show()
    }
    private fun startWakeService() {
        val intent = Intent(this, WakeService::class.java)
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Could not start listening", Toast.LENGTH_SHORT).show()
        }
    }
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var pendingGeoOrigin: String? = null
    private var pendingGeoCallback: GeolocationPermissions.Callback? = null

    private val locationPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        pendingGeoCallback?.invoke(pendingGeoOrigin, granted, false)
        pendingGeoCallback = null
        pendingGeoOrigin = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val filter = IntentFilter().apply {
            addAction("com.assistingmikey.assistant.WAKE")
            addAction("com.assistingmikey.assistant.COMMAND")
        }
        ContextCompat.registerReceiver(this, voiceEvents, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        textToSpeech = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = textToSpeech?.setLanguage(Locale("en", "IN"))
                ttsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                    result != TextToSpeech.LANG_NOT_SUPPORTED
            }
        }
        webView = WebView(this)
        setContentView(webView)

        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.setGeolocationEnabled(true)
        webView.addJavascriptInterface(AndroidBridge(), "AndroidAssistant")

        webView.webChromeClient = object : WebChromeClient() {
            override fun onGeolocationPermissionsShowPrompt(
                origin: String,
                callback: GeolocationPermissions.Callback
            ) {
                if (origin != "https://assistingmikey.github.io") {
                    callback.invoke(origin, false, false)
                    return
                }
                val fine = ContextCompat.checkSelfPermission(
                    this@MainActivity, Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                val coarse = ContextCompat.checkSelfPermission(
                    this@MainActivity, Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                if (fine || coarse) {
                    callback.invoke(origin, true, false)
                } else {
                    pendingGeoOrigin = origin
                    pendingGeoCallback = callback
                    locationPermission.launch(arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    ))
                }
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                if (url.startsWith("https://assistingmikey.github.io/")) return false
                if (url.startsWith("intent:") || url.startsWith("https://") || url.startsWith("http://")) {
                    launchExternalUrl(url)
                    return true
                }
                return true
            }

            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                view.evaluateJavascript("""
                    (function() {
                      if (window.__nativeOpenPatched) return;
                      window.__nativeOpenPatched = true;
                      const originalOpen = window.open;
                      window.open = function(url) {
                        if (window.AndroidAssistant && url) {
                          window.AndroidAssistant.openAppFromUrl(String(url));
                          return null;
                        }
                        return originalOpen.apply(window, arguments);
                      };
                    })();
                """.trimIndent(), null)
            }
        }

        if (savedInstanceState == null) {
            webView.loadUrl("https://assistingmikey.github.io/AI-Assistant-/?v=3")
        } else {
            webView.restoreState(savedInstanceState)
        }
    }

    private inner class AndroidBridge {
        @JavascriptInterface
        fun enableBackgroundListening() {
            runOnUiThread {
                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startWakeService()
                else micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        @JavascriptInterface
        fun speak(text: String) {
            runOnUiThread {
                if (ttsReady) {
                    textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "assistant_reply")
                } else {
                    Toast.makeText(this@MainActivity, "Text-to-speech is not ready", Toast.LENGTH_SHORT).show()
                }
            }
        }

        @JavascriptInterface
        fun openAppFromUrl(rawUrl: String) {
            runOnUiThread { launchExternalUrl(rawUrl) }
        }
    }

    private fun launchExternalUrl(rawUrl: String) {
        val packageName = when {
            rawUrl.contains("com.whatsapp.w4b") || rawUrl.contains("whatsapp-business", true) -> "com.whatsapp.w4b"
            rawUrl.contains("whatsapp", true) -> "com.whatsapp"
            rawUrl.contains("instagram", true) -> "com.instagram.android"
            rawUrl.contains("youtube", true) || rawUrl.contains("youtu.be", true) -> "com.google.android.youtube"
            else -> null
        }
        try {
            if (rawUrl.startsWith("intent:")) {
                val intent = Intent.parseUri(rawUrl, Intent.URI_INTENT_SCHEME)
                startActivity(intent)
                return
            }
            if (packageName != null) {
                val launch = packageManager.getLaunchIntentForPackage(packageName)
                if (launch != null) startActivity(launch)
                else Toast.makeText(this, "App is not installed", Toast.LENGTH_SHORT).show()
                return
            }
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl)))
        } catch (_: Exception) {
            Toast.makeText(this, "Couldn't open that app", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        textToSpeech?.stop()
        unregisterReceiver(voiceEvents)
        textToSpeech?.shutdown()
        textToSpeech = null
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        webView.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack()
        else super.onBackPressed()
    }
}
