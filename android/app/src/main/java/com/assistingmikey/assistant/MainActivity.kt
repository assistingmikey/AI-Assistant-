package com.assistingmikey.assistant

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.speech.*
import android.speech.tts.TextToSpeech
import android.util.Base64
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.util.Locale
import kotlin.math.roundToInt
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

/** Independent native launcher and assistant. No JARVIS UI or runtime is embedded. */
class MainActivity : ComponentActivity() {
    private lateinit var root: FrameLayout
    private lateinit var page: LinearLayout
    private lateinit var widgetHost: AppWidgetHost
    private lateinit var widgetManager: AppWidgetManager
    private var widgetContainer: FrameLayout? = null
    private var iconTarget: String? = null
    private var iconRefresh: (() -> Unit)? = null
    private var homePage = 0
    private var widgetPage = 0
    private var pendingWidgetId = -1
    private var speech: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val history = mutableListOf<Pair<String, String>>()
    private var introShown = false
    private var activeTab = "home"
    private var assistantStatus = "READY"
    private val prefs by lazy { getSharedPreferences("assistant_settings", MODE_PRIVATE) }
    private val audio by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }

    private val voiceEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_WAKE -> { assistantStatus = "LISTENING"; showAssistant() }
                ACTION_COMMAND -> {
                    val command = intent.getStringExtra("text").orEmpty()
                    if (command.isNotBlank()) { showAssistant(); sendPrompt(command) }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) { tts?.language = Locale("en", "IN"); runOnUiThread { if (activeTab == "assistant") greetOnce() } }
        }
        widgetManager = AppWidgetManager.getInstance(this)
        widgetHost = AppWidgetHost(this, APP_WIDGET_HOST_ID)
        val filter = IntentFilter().apply { addAction(ACTION_WAKE); addAction(ACTION_COMMAND) }
        ContextCompat.registerReceiver(this, voiceEvents, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        buildShell()
        if (intent?.categories?.contains(Intent.CATEGORY_HOME) == true) showHome()
        else showWebWorkspace()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.categories?.contains(Intent.CATEGORY_HOME) == true) showHome()
    }

    private fun buildShell() {
        root = FrameLayout(this)
        val wallpaper = prefs.getString("wallpaper_uri", null)
        if (wallpaper.isNullOrBlank()) Polish.background(root)
        if (!wallpaper.isNullOrBlank()) {
            try {
                root.addView(ImageView(this).apply {
                    setImageURI(Uri.parse(wallpaper))
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }, FrameLayout.LayoutParams(-1, -1))
            } catch (_: Exception) {}
        }
        root.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(if (wallpaper.isNullOrBlank()) Color.TRANSPARENT else Color.argb(prefs.getInt("wallpaper_dim", 160), 5, 9, 18), if (wallpaper.isNullOrBlank()) Color.TRANSPARENT else Color.argb(prefs.getInt("wallpaper_dim", 160), 10, 19, 36), if (wallpaper.isNullOrBlank()) Color.TRANSPARENT else Color.argb(prefs.getInt("wallpaper_dim", 160), 4, 8, 16)))
        }, FrameLayout.LayoutParams(-1, -1))
        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnApplyWindowInsetsListener { v, insets ->
                v.setPadding(dp(14), dp(8) + insets.systemWindowInsetTop, dp(14), dp(8) + insets.systemWindowInsetBottom)
                insets
            }
        }
        space = Space3D(this)
        root.addView(space, FrameLayout.LayoutParams(-1, -1))
        page.setOnTouchListener(object : View.OnTouchListener {
            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            var x = 0f; var y = 0f
            val hold = Runnable { if (activeTab == "home") showLauncherMenu() }
            override fun onTouch(v: View, e: android.view.MotionEvent): Boolean {
                when (e.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        x = e.rawX; y = e.rawY
                        if (activeTab == "home") handler.postDelayed(hold, 900L)
                    }
                    android.view.MotionEvent.ACTION_MOVE -> if (kotlin.math.abs(e.rawX-x)+kotlin.math.abs(e.rawY-y)>dp(12)) handler.removeCallbacks(hold)
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(hold)
                }
                return true
            }
        })
        root.addView(page, FrameLayout.LayoutParams(-1, -1))
        installSystemPanel(root)
        setContentView(root)
    }

    private fun header(title: String, subtitle: String = "YOUR SPACE • YOUR ASSISTANT"): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(12)) }
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(TextView(this).apply {
            text = title; textSize = 28f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(textButton("⚙", 22) { showSettings() })
        wrap.addView(row)
        wrap.addView(label(subtitle, 10, MUTED))
        return wrap
    }

    private var lastGreeting = 0L
    private fun greeting(): String {
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val period = when (hour) { in 5..11 -> "morning"; in 12..16 -> "afternoon"; else -> "evening" }
        val assistant = prefs.getString("assistant_name", "⚚ IGRIS").orEmpty().ifBlank { "⚚ IGRIS" }
        return "Good $period, ${displayName()}. $assistant, in service."
    }
    private fun greetOnce() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastGreeting != 0L && now - lastGreeting < 60000) return
        if (prefs.getBoolean("greeting_voice", true) && ttsReady) {
            lastGreeting = now
            tts?.speak(greeting(), TextToSpeech.QUEUE_FLUSH, null, "greeting")
        }
    }

    private var homeEditing = false

    private fun showHome() {
        homePage = 0
        space?.visibility = View.VISIBLE
        activeTab = "home"; page.removeAllViews()
        page.requestApplyInsets()
        val canvas = FrameLayout(this)
        page.addView(canvas, LinearLayout.LayoutParams(-1, 0, 1f))
        val editing = homeEditing
        val density = resources.displayMetrics.density
        fun place(key: String, view: View, defaultW: Int, defaultH: Int, x: Float, y: Float) {
            val wrapper = FrameLayout(this)
            wrapper.addView(view, FrameLayout.LayoutParams(-1, -1))
            val w = prefs.getInt("home_" + key + "_w", defaultW)
            val h = prefs.getInt("home_" + key + "_h", defaultH)
            val lp = FrameLayout.LayoutParams(dp(w), dp(h))
            canvas.addView(wrapper, lp)
            canvas.post {
                val maxX = (canvas.width - lp.width).coerceAtLeast(0)
                val maxY = (canvas.height - lp.height).coerceAtLeast(0)
                lp.leftMargin = prefs.getInt("home_" + key + "_x", (maxX * x / density).toInt()).let { dp(it) }.coerceIn(0, maxX)
                lp.topMargin = prefs.getInt("home_" + key + "_y", (maxY * y / density).toInt()).let { dp(it) }.coerceIn(0, maxY)
                wrapper.layoutParams = lp
            }
            if (editing) {
                wrapper.foreground = rounded(Color.TRANSPARENT, 12).apply { setStroke(dp(1), CYAN) }
                val handle = TextView(this).apply {
                    text = "⠿"; gravity = Gravity.CENTER; setTextColor(CYAN)
                    background = rounded(Color.rgb(16, 30, 38), 10)
                    contentDescription = "Move or resize " + key
                }
                wrapper.addView(handle, FrameLayout.LayoutParams(dp(32), dp(32), Gravity.TOP or Gravity.END))
                handle.setOnTouchListener(object : View.OnTouchListener {
                    var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
                    override fun onTouch(v: View, e: android.view.MotionEvent): Boolean {
                        val p = wrapper.layoutParams as FrameLayout.LayoutParams
                        when (e.actionMasked) {
                            android.view.MotionEvent.ACTION_DOWN -> {
                                sx = e.rawX; sy = e.rawY; ox = p.leftMargin; oy = p.topMargin; moved = false
                                v.parent.requestDisallowInterceptTouchEvent(true); return true
                            }
                            android.view.MotionEvent.ACTION_MOVE -> {
                                val dx = e.rawX - sx; val dy = e.rawY - sy
                                if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > dp(5)) moved = true
                                if (moved) {
                                    p.leftMargin = (ox + dx).toInt().coerceIn(0, (canvas.width - p.width).coerceAtLeast(0))
                                    p.topMargin = (oy + dy).toInt().coerceIn(0, (canvas.height - p.height).coerceAtLeast(0))
                                    wrapper.layoutParams = p
                                }; return true
                            }
                            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                                v.parent.requestDisallowInterceptTouchEvent(false)
                                if (moved) prefs.edit().putInt("home_" + key + "_x", (p.leftMargin / density).toInt())
                                    .putInt("home_" + key + "_y", (p.topMargin / density).toInt()).apply()
                                else if (e.actionMasked == android.view.MotionEvent.ACTION_UP) {
                                    val sizes = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
                                    val sw = SeekBar(this@MainActivity).apply { max = 520; progress = (p.width / density).toInt().coerceIn(80, 600) - 80 }
                                    val sh = SeekBar(this@MainActivity).apply { max = 536; progress = (p.height / density).toInt().coerceIn(64, 600) - 64 }
                                    sizes.addView(label("Width", 14, CYAN)); sizes.addView(sw)
                                    sizes.addView(label("Height", 14, CYAN)); sizes.addView(sh)
                                    android.app.AlertDialog.Builder(this@MainActivity).setTitle("Resize " + key).setView(sizes)
                                        .setNegativeButton("Cancel", null).setPositiveButton("Apply") { _, _ ->
                                            prefs.edit().putInt("home_" + key + "_w", sw.progress + 80)
                                                .putInt("home_" + key + "_h", sh.progress + 64).apply()
                                            showHome()
                                        }.show()
                                }
                                return true
                            }
                        }; return false
                    }
                })
            }
        }
        val screenW = (resources.displayMetrics.widthPixels / density).toInt() - 28
        val clock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            addView(TextView(this@MainActivity).apply {
                text = java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date())
                Glass.clock(this); gravity = Gravity.CENTER
                typeface = Typeface.create(prefs.getString("clock_font", "sans-serif-thin"), Typeface.NORMAL)
                textSize = prefs.getInt("clock_size", 96).toFloat()
            })
            addView(label(java.text.SimpleDateFormat("EEEE, dd MMMM", Locale.getDefault()).format(java.util.Date()), 14, MUTED))
        }
        place("clock", clock, screenW, 140, .5f, .12f)
        val orbit = OrbitView(this)
        place("orbit", orbit, screenW, 210, .5f, .38f)
        if (prefs.getBoolean("dock_visible", true)) {
            val dock = LinearLayout(this).apply { gravity = Gravity.CENTER; Glass.card(this, radius = 32, pad = 6) }
            dockPackages().forEach { info ->
                dock.addView(glassIcon(customIcon(info)).apply {
                    contentDescription = appLabel(info)
                    setOnLongClickListener { editApp(info) { showHome() }; true }
                    setOnClickListener { packageManager.getLaunchIntentForPackage(info.activityInfo.packageName)?.let { startActivity(it) } }
                }, LinearLayout.LayoutParams(0, dp(48), 1f))
            }
            if (prefs.getBoolean("dock_drawer", true)) dock.addView(textButton("▦", 22) { showApps() }, LinearLayout.LayoutParams(0, dp(48), 1f))
            place("dock", dock, screenW, 60, .5f, .73f)
        }
        val heart = FrameLayout(this).apply {
            contentDescription = "Open AI workspace"; setOnClickListener { showWebWorkspace() }
            addView(HeartCoreView(this@MainActivity), FrameLayout.LayoutParams(-1, -1))
        }
        place("assistant", heart, screenW, prefs.getInt("heart_height", 96), .5f, .92f)
        // Keep existing widget positions in their own full-screen coordinate space.
        restoreWidgets(canvas)
        val apps = launchableApps()
        val selected = prefs.getString("home_free_apps", "").orEmpty().split(",").filter { it.isNotBlank() }
        selected.forEachIndexed { i, pkg ->
            val info = apps.firstOrNull { it.activityInfo.packageName == pkg } ?: return@forEachIndexed
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                addView(glassIcon(customIcon(info)), LinearLayout.LayoutParams(dp(48), dp(48)))
                addView(label(appLabel(info), 11, Color.WHITE))
                setOnClickListener { packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) } }
                setOnLongClickListener { editApp(info) { showHome() }; true }
            }
            place("app_" + pkg, item, 80, 88, .1f + (i % 4) * .24f, .25f + (i / 4 % 4) * .16f)
        }
        if (editing) {
            page.addView(actionButton("Done editing") { homeEditing = false; showHome() })
        }
    }

    private fun chooseHomeApps() {
        val all = launchableApps()
        val selected = prefs.getString("home_free_apps", "").orEmpty().split(",").filter { it.isNotBlank() }.toMutableSet()
        val checked = BooleanArray(all.size) { all[it].activityInfo.packageName in selected }
        android.app.AlertDialog.Builder(this).setTitle("Home apps")
            .setMultiChoiceItems(all.map { it.loadLabel(packageManager).toString() }.toTypedArray(), checked) { _, i, on ->
                val pkg = all[i].activityInfo.packageName
                if (on) selected.add(pkg) else selected.remove(pkg)
            }.setNegativeButton("Cancel", null).setPositiveButton("Save") { _, _ ->
                prefs.edit().putString("home_free_apps", selected.joinToString(",")).apply()
                homeEditing = true; showHome()
            }.show()
    }

    private fun editHomeCanvas() {
        homeEditing = true; showHome()
        android.app.AlertDialog.Builder(this).setTitle("Edit home")
            .setItems(arrayOf("Choose home apps", "Add widget", "Reset layout")) { _, i ->
                when (i) {
                    0 -> chooseHomeApps()
                    1 -> { homePage = 0; pickWidget() }
                    2 -> {
                        val editor = prefs.edit()
                        prefs.all.keys.filter { it.startsWith("home_") && it != "home_free_apps" }.forEach { editor.remove(it) }
                        editor.apply(); showHome()
                    }
                }
            }.setNegativeButton("Move items", null).show()
    }

    // Five launcher pages: two editable spaces on either side of the main home.
    private fun pageApps(index: Int): List<android.content.pm.ResolveInfo> {
        val all = launchableApps()
        return prefs.getString("page_apps_" + index, "").orEmpty().split(",")
            .filter { it.isNotBlank() }.mapNotNull { pkg -> all.firstOrNull { it.activityInfo.packageName == pkg } }
    }
    private fun pickPageApps(index: Int) {
        val all = launchableApps()
        val selected = pageApps(index).map { it.activityInfo.packageName }.toMutableSet()
        val checked = BooleanArray(all.size) { all[it].activityInfo.packageName in selected }
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Page apps")
            .setMultiChoiceItems(all.map { it.loadLabel(packageManager).toString() }.toTypedArray(), checked) { _, i, on ->
                val pkg = all[i].activityInfo.packageName
                if (on) selected.add(pkg) else selected.remove(pkg)
            }.setNegativeButton("Cancel", null).setPositiveButton("Save") { _, _ ->
                prefs.edit().putString("page_apps_" + index, selected.joinToString(",")).apply()
                showExtraPage(index)
            }.show()
    }
    private fun pageWidgetIds(index: Int): Set<String> =
        prefs.getStringSet("page_widgets_" + index, emptySet()).orEmpty()
    private fun showExtraPage(index: Int) {
        if (index == 0) { showHome(); return }
        if (index !in -2..2) return
        homePage = index
        activeTab = "home"
        space?.visibility = View.VISIBLE
        page.removeAllViews(); page.requestApplyInsets()
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(textButton("‹", 24) { showExtraPage(index - 1) }, LinearLayout.LayoutParams(dp(42), dp(42)))
        bar.addView(label("SPACE " + (index + 3) + " / 5", 12, CYAN).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(textButton("›", 24) { showExtraPage(index + 1) }, LinearLayout.LayoutParams(dp(42), dp(42)))
        page.addView(bar)
        val scroll = ScrollView(this)
        val content = FrameLayout(this)
        scroll.addView(content); page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        pageWidgetIds(index).forEach { raw ->
            val id = raw.toIntOrNull() ?: return@forEach
            widgetManager.getAppWidgetInfo(id)?.let { addWidgetView(content, id, it) }
        }
        val apps = pageApps(index)
        val columns = prefs.getInt("drawer_columns", 4).coerceIn(3, 6)
        val cell = (resources.displayMetrics.widthPixels - dp(28)) / columns
        val startY = content.minimumHeight
        apps.forEachIndexed { i, info ->
            val pkg = info.activityInfo.packageName
            val key = "page_app_" + index + "_" + pkg
            val size = appSize(info)
            val item = FrameLayout(this)
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setOnClickListener { packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) } }
                addView(glassIcon(customIcon(info)), LinearLayout.LayoutParams(dp(size), dp(size)))
                addView(label(appLabel(info), 11, Color.WHITE).apply { gravity = Gravity.CENTER })
            }
            item.addView(body, FrameLayout.LayoutParams(-1, -1))
            val w = prefs.getInt(key + "_w", (cell / resources.displayMetrics.density).toInt().coerceAtLeast(80))
            val h = prefs.getInt(key + "_h", 88)
            val x = prefs.getInt(key + "_x", (i % columns * cell / resources.displayMetrics.density).toInt())
            val y = prefs.getInt(key + "_y", (startY / resources.displayMetrics.density).toInt() + i / columns * 92)
            val lp = FrameLayout.LayoutParams(dp(w), dp(h)).apply { leftMargin = dp(x); topMargin = dp(y) }
            content.addView(item, lp)
            content.minimumHeight = maxOf(content.minimumHeight, lp.topMargin + lp.height + dp(8))
            installMoveResize(item, key, w, h, content) { editApp(info) { showExtraPage(index) } }
        }
        if (apps.isEmpty() && pageWidgetIds(index).isEmpty())
            content.addView(label("Empty space • Add apps or widgets below", 15, MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(48), 0, dp(24)) })
        content.setOnLongClickListener { showLauncherMenu(); true }
        page.addView(actionButton("Edit page") { editExtraPage(index) })
        page.addView(actionButton("Main home") { showHome() })
    }
    private fun editExtraPage(index: Int) {
        val ids = pageWidgetIds(index).mapNotNull { it.toIntOrNull() }
        val options = mutableListOf("Choose apps", "Add widget")
        options.addAll(ids.map { "Remove widget: " + (widgetManager.getAppWidgetInfo(it)?.loadLabel(packageManager) ?: it.toString()) })
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Edit space " + (index + 3)).setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> pickPageApps(index)
                    1 -> { widgetPage = index; pickWidget() }
                    else -> {
                        val id = ids[which - 2]
                        val remaining = pageWidgetIds(index).toMutableSet(); remaining.remove(id.toString())
                        prefs.edit().putStringSet("page_widgets_" + index, remaining).apply()
                        widgetHost.deleteAppWidgetId(id); showExtraPage(index)
                    }
                }
            }.setNegativeButton("Close", null).show()
    }

    private var systemPanelGesture = false

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (activeTab == "home" && ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
            systemPanelGesture = ev.rawX <= dp(42)
        }
        if (activeTab == "home" && systemPanelGesture) {
            val handled = super.dispatchTouchEvent(ev)
            if (ev.actionMasked == android.view.MotionEvent.ACTION_UP ||
                ev.actionMasked == android.view.MotionEvent.ACTION_CANCEL) systemPanelGesture = false
            return handled
        }
        if (activeTab == "home" && homeEditing) return super.dispatchTouchEvent(ev)
        if (activeTab == "home" && !onOrbit) space?.swipe(ev)
        if (activeTab == "home") {
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { swipeX = ev.rawX; swipeY = ev.rawY; onOrbit = false }
                android.view.MotionEvent.ACTION_UP -> {
                    val dx = ev.rawX - swipeX; val dy = ev.rawY - swipeY
                    if (homePage == 0 && !onOrbit && swipeY < dp(48) && dy > dp(90) && kotlin.math.abs(dx) < dy * .7f) {
                        val cancel = android.view.MotionEvent.obtain(ev)
                        cancel.action = android.view.MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel); cancel.recycle()
                        Shade.show(this); return true
                    }
                    if (!onOrbit && kotlin.math.abs(dx) > dp(75) && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.5f) {
                        val next = (homePage + if (dx < 0) 1 else -1).coerceIn(-2, 2)
                        if (next != homePage) {
                            val cancel = android.view.MotionEvent.obtain(ev)
                            cancel.action = android.view.MotionEvent.ACTION_CANCEL
                            super.dispatchTouchEvent(cancel); cancel.recycle()
                            showExtraPage(next); return true
                        }
                    }
                    if (homePage == 0 && !onOrbit && dy < -dp(70) && kotlin.math.abs(dx) < -dy * .65f) {
                        val cancel = android.view.MotionEvent.obtain(ev)
                        cancel.action = android.view.MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel); cancel.recycle()
                        showApps(); return true
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private var onOrbit = false
    private var swipeX = 0f
    private var space: Space3D? = null
    private var swipeY = 0f

    private fun launchableApps() = packageManager.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL
    ).filter { it.activityInfo.packageName != packageName }
        .distinctBy { it.activityInfo.packageName }
        .sortedBy { it.loadLabel(packageManager).toString().lowercase() }

    private fun orbitApps(): List<android.content.pm.ResolveInfo> {
        val all = launchableApps()
        val saved = prefs.getString("orbit_apps", null) ?: return all.take(6)
        val packages = saved.split(",")
        return all.filter { it.activityInfo.packageName in packages }.take(8)
    }

    private fun dockPackages(): List<android.content.pm.ResolveInfo> {
        val all = launchableApps()
        val saved = prefs.getString("dock_apps", null) ?: return all.take(3)
        return saved.split(",").filter { it.isNotBlank() }.mapNotNull { pkg -> all.firstOrNull { it.activityInfo.packageName == pkg } }
    }
    private fun pickDockApps() {
        val all = launchableApps()
        val selected = dockPackages().map { it.activityInfo.packageName }.toMutableList()
        val checked = BooleanArray(all.size) { all[it].activityInfo.packageName in selected }
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Home shortcuts (up to 4)")
            .setMultiChoiceItems(all.map { it.loadLabel(packageManager).toString() }.toTypedArray(), checked) { dialog, index, on ->
                val pkg = all[index].activityInfo.packageName
                if (on && selected.size >= 4) {
                    (dialog as android.app.AlertDialog).listView.setItemChecked(index, false)
                    Toast.makeText(this, "Choose up to 4 shortcuts", Toast.LENGTH_SHORT).show()
                } else if (on) { if (pkg !in selected) selected.add(pkg) } else selected.remove(pkg)
            }
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ -> prefs.edit().putString("dock_apps", selected.joinToString(",")).apply() }.show()
    }

    private fun pickOrbitApps() {
        val all = launchableApps()
        val saved = orbitApps().map { it.activityInfo.packageName }
        val checked = BooleanArray(all.size) { all[it].activityInfo.packageName in saved }
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Ring apps (up to 8)")
            .setMultiChoiceItems(all.map { it.loadLabel(packageManager).toString() }.toTypedArray(), checked) { d, i, on ->
                checked[i] = on
                if (checked.count { it } > 8) {
                    checked[i] = false
                    (d as android.app.AlertDialog).listView.setItemChecked(i, false)
                }
            }
            .setPositiveButton("Save") { _, _ ->
                prefs.edit().putString("orbit_apps", all.indices.filter { checked[it] }
                    .joinToString(",") { all[it].activityInfo.packageName }).apply()
            }
            .setNegativeButton("Cancel", null).show()
    }

    private inner class OrbitView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val flame = android.graphics.Path()
        private val apps = orbitApps()
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val icons = apps.map { info ->
            val bitmap = Bitmap.createBitmap(dp(56), dp(56), Bitmap.Config.ARGB_8888)
            val drawable = customIcon(info)
            drawable.setBounds(0, 0, bitmap.width, bitmap.height)
            drawable.draw(Canvas(bitmap))
            bitmap
        }
        private val points = mutableListOf<Pair<Float, Float>>()
        private val idle = 0.15f
        private var angle = 0f
        private var speed = idle
        private var lastFrame = 0L
        private var dragging = false
        private var moved = false
        private var downX = 0f
        private var downY = 0f
        private var lastTouch = 0f
        private var lastTime = 0L

        private fun rx() = (width * (prefs.getInt("orbit_width", 40) / 100f)).coerceAtLeast(1f)
        private fun iconRadius() = minOf(dp(prefs.getInt("orbit_size", 25)).toFloat(), width * .10f, height * .13f)
        private fun ry() = minOf(height * .34f, (height / 2 - iconRadius() * 1.7f - dp(4)).coerceAtLeast(1f))

        private fun drawFlame(c: Canvas, x: Float, y: Float, r: Float, index: Int) {
            val t = android.os.SystemClock.uptimeMillis() % 100000 / 1000f * 3f + index * 1.7f
            flame.reset()
            for (i in 0..60) {
                val a = i / 60f * 6.2832f
                val wave = 1.08f + .07f * kotlin.math.sin(3 * a + t) + .05f * kotlin.math.sin(5 * a - t * 1.4f)
                val up = maxOf(0f, -kotlin.math.sin(a))
                val tip = up * up * up * up * up * up
                val px = x + kotlin.math.cos(a) * r * wave + kotlin.math.sin(t * 1.3f) * r * .3f * tip
                val py = y + kotlin.math.sin(a) * r * wave - r * .5f * tip
                if (i == 0) flame.moveTo(px, py) else flame.lineTo(px, py)
            }
            flame.close()
            paint.strokeJoin = Paint.Join.ROUND
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(215, 8, 48, 54); c.drawPath(flame, paint)
            paint.style = Paint.Style.STROKE
            paint.color = Color.argb(35, 0, 255, 240); paint.strokeWidth = r * .42f; c.drawPath(flame, paint)
            paint.color = Color.argb(80, 0, 255, 240); paint.strokeWidth = r * .24f; c.drawPath(flame, paint)
            paint.color = Color.rgb(3, 14, 18); paint.strokeWidth = r * .14f; c.drawPath(flame, paint)
            paint.color = Color.rgb(60, 245, 235); paint.strokeWidth = r * .05f; c.drawPath(flame, paint)
        }
        private fun touchAngle(x: Float, y: Float) =
            kotlin.math.atan2((y - height / 2f) / ry(), (x - width / 2f) / rx())

        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 0 || h <= 0) return
            val now = android.os.SystemClock.uptimeMillis()
            val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1000f).coerceAtMost(.05f)
            lastFrame = now
            if (!dragging) {
                angle += speed * dt
                val rest = if (speed < 0) -idle else idle
                speed = rest + (speed - rest) * kotlin.math.exp(-1.2f * dt)
            }
            val cx = w / 2; val cy = h / 2
            if (prefs.getBoolean("grid_visible", true)) {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 1f
                paint.color = Color.argb(55, 105, 100, 220)
                for (i in -8..8) c.drawLine(cx + i * w / 12f, h * .70f, cx + i * w / 5f, h, paint)
                for (i in 0..7) { val y = h * (.70f + i * .30f / 7f); c.drawLine(0f, y, w, y, paint) }
            }
            val radius = iconRadius(); val rx = rx(); val ry = ry()
            paint.style = Paint.Style.STROKE; paint.strokeWidth = dp(1).toFloat()
            paint.color = Polish.accent; paint.alpha = 100
            c.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, paint)
            c.drawOval(cx - rx * .66f, cy - ry * .66f, cx + rx * .66f, cy + ry * .66f, paint)
            points.clear()
            apps.indices.forEach { i ->
                val a = angle - (Math.PI / 2).toFloat() + i * (2 * Math.PI).toFloat() / apps.size
                val x = cx + rx * kotlin.math.cos(a)
                val y = cy + ry * kotlin.math.sin(a)
                points.add(x to y)
                drawFlame(c, x, y, radius, i)
                val size = minOf(radius * 1.65f, dp(appSize(apps[i])).toFloat()).toInt()
                c.drawBitmap(icons[i], null, android.graphics.RectF(x - size / 2f, y - size / 2f, x + size / 2f, y + size / 2f), iconPaint)
            }
            postInvalidateOnAnimation()
        }

        override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    if (width <= 0 || height <= 0) return false
                    val d = kotlin.math.hypot((e.x - width / 2f) / rx(), (e.y - height / 2f) / ry())
                    if (d < .45f || d > 1.5f) return false
                    onOrbit = true; dragging = true; moved = false; speed = 0f
                    downX = e.x; downY = e.y
                    lastTouch = touchAngle(e.x, e.y); lastTime = e.eventTime
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.hypot(e.x - downX, e.y - downY) > dp(8)) moved = true
                    val a = touchAngle(e.x, e.y)
                    var delta = a - lastTouch
                    if (delta > Math.PI) delta -= (2 * Math.PI).toFloat()
                    if (delta < -Math.PI) delta += (2 * Math.PI).toFloat()
                    val seconds = (e.eventTime - lastTime).coerceAtLeast(1L) / 1000f
                    angle += delta
                    speed = speed * .4f + (delta / seconds) * .6f
                    lastTouch = a; lastTime = e.eventTime
                }
                android.view.MotionEvent.ACTION_UP -> {
                    dragging = false
                    if (e.eventTime - lastTime > 100) speed = idle
                    speed = speed.coerceIn(-12f, 12f)
                    if (!moved && e.eventTime - e.downTime >= 500) {
                        speed = idle
                        val i = points.indexOfFirst { kotlin.math.hypot(it.first - e.x, it.second - e.y) < iconRadius() + dp(6) }
                        if (i >= 0) editApp(apps[i]) { showHome() } else showLauncherMenu()
                    } else if (!moved) {
                        speed = idle
                        val i = points.indexOfFirst { kotlin.math.hypot(it.first - e.x, it.second - e.y) < iconRadius() + dp(6) }
                        if (i >= 0) packageManager.getLaunchIntentForPackage(apps[i].activityInfo.packageName)?.let { startActivity(it) }
                        performClick()
                    }
                }
                android.view.MotionEvent.ACTION_CANCEL -> { dragging = false; speed = idle }
            }
            return true
        }
        override fun performClick(): Boolean { super.performClick(); return true }
    }

    // IGRIS System side panel: reuses the original OrbitView and app appearance settings.
    private fun installSystemPanel(stage: FrameLayout) {
        val scrim = View(this).apply {
            setBackgroundColor(Color.argb(105, 0, 0, 0))
            alpha = 0f
            visibility = View.GONE
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(16), dp(12), dp(14))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(22, 29, 40), Color.rgb(7, 13, 24))
            ).apply {
                cornerRadius = dp(26).toFloat()
                setStroke(dp(1), Color.argb(105, 92, 222, 232))
            }
            elevation = dp(18).toFloat()
            visibility = View.GONE
        }
        val panelWidth = dp(292)
        val panelParams = FrameLayout.LayoutParams(panelWidth, -1, Gravity.START).apply {
            leftMargin = dp(7); topMargin = dp(12); bottomMargin = dp(12)
        }
        panel.translationX = -panelWidth.toFloat()

        var resetDrawer: () -> Unit = {}
        fun closePanel() {
            resetDrawer()
            panel.animate().translationX(-panelWidth.toFloat()).setDuration(190).withEndAction {
                panel.visibility = View.GONE
                scrim.visibility = View.GONE
                scrim.alpha = 0f
            }.start()
        }
        fun openPanel() {
            panel.visibility = View.VISIBLE
            scrim.visibility = View.VISIBLE
            scrim.animate().alpha(1f).setDuration(180).start()
            panel.animate().translationX(0f).setDuration(230).start()
        }
        scrim.setOnClickListener { closePanel() }

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "IGRIS SYSTEM"
            textSize = 15f
            letterSpacing = .12f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, dp(42), 1f))
        header.addView(TextView(this).apply {
            text = "×"; textSize = 26f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setOnClickListener { closePanel() }
        }, LinearLayout.LayoutParams(dp(38), dp(42)))
        panel.addView(header)

        val body = FrameLayout(this)
        panel.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))

        lateinit var drawerAction: () -> Unit
        var drawerOverlay: FrameLayout? = null
        fun showRing() {
            drawerOverlay?.let { body.removeView(it) }
            drawerOverlay = null
            if (body.childCount > 0) return
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            val drawerArrow = TextView(this).apply {
                text = "›"; textSize = 34f; gravity = Gravity.CENTER
                setTextColor(CYAN)
                contentDescription = "Open app drawer"
                background = rounded(Color.argb(55, 92, 222, 232), 18)
                setOnClickListener { drawerAction() }
            }
            row.addView(drawerArrow, LinearLayout.LayoutParams(dp(38), dp(54)))
            val orbit = OrbitView(this)
            row.addView(orbit, LinearLayout.LayoutParams(0, dp(280), 1f))
            body.addView(row, FrameLayout.LayoutParams(-1, dp(300), Gravity.CENTER))
            val hint = TextView(this).apply {
                text = "Drag to rotate  •  Tap an icon to open"
                textSize = 10f; gravity = Gravity.CENTER
                setTextColor(MUTED)
            }
            body.addView(hint, FrameLayout.LayoutParams(-1, dp(28), Gravity.BOTTOM))
        }

        fun showDrawer() {
            if (drawerOverlay != null) return
            val frame = FrameLayout(this).apply {
                isClickable = true
                background = rounded(Color.rgb(12, 20, 32), 20)
                elevation = dp(10).toFloat()
            }
            drawerOverlay = frame
            body.addView(frame, FrameLayout.LayoutParams(-1, -1).apply {
                topMargin = dp(8); bottomMargin = dp(8)
                leftMargin = dp(4); rightMargin = dp(4)
            })
            val content = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            frame.addView(content, FrameLayout.LayoutParams(-1, -1))

            val rail = TextView(this).apply {
                text = ('A'..'Z').joinToString("\n")
                textSize = 9f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(135, 172, 195))
                includeFontPadding = false
                setLineSpacing(dp(1).toFloat(), 1f)
                contentDescription = "Alphabet app index"
            }
            val scroll = ScrollView(this).apply {
                isFillViewport = true
                overScrollMode = View.OVER_SCROLL_NEVER
            }
            val groups = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            scroll.addView(groups)
            content.addView(rail, LinearLayout.LayoutParams(dp(23), -1))
            content.addView(scroll, LinearLayout.LayoutParams(0, -1, 1f))

            val apps = launchableApps().sortedBy { appLabel(it).lowercase(Locale.ROOT) }
            val sections = mutableMapOf<Char, View>()
            val byLetter = apps.groupBy { appLabel(it).firstOrNull()?.uppercaseChar() ?: '#' }
            ('A'..'Z').forEach { letter ->
                val matching = byLetter[letter].orEmpty()
                if (matching.isEmpty()) return@forEach
                val grid = GridLayout(this).apply { columnCount = 3; useDefaultMargins = false }
                matching.forEach { info ->
                    val pkg = info.activityInfo.packageName
                    val icon = ImageView(this).apply {
                        setImageDrawable(customIcon(info))
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        contentDescription = appLabel(info)
                        setPadding(dp(11), dp(10), dp(11), dp(10))
                        background = rounded(Color.argb(28, 255, 255, 255), 16)
                        setOnClickListener {
                            packageManager.getLaunchIntentForPackage(pkg)?.let { launch ->
                                try { startActivity(launch) } catch (_: Exception) { toast("Unable to open app") }
                            }
                        }
                        setOnLongClickListener {
                            editApp(info) { showDrawer() }
                            true
                        }
                    }
                    grid.addView(icon, GridLayout.LayoutParams().apply {
                        width = 0; height = dp(66)
                        columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                        setMargins(dp(3), dp(3), dp(3), dp(3))
                    })
                }
                sections[letter] = grid
                groups.addView(grid, LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = dp(5); bottomMargin = dp(5)
                })
            }

            val activeNames = TextView(this).apply {
                textSize = 11f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                maxLines = 3
                setPadding(dp(9), dp(8), dp(9), dp(8))
                background = rounded(Color.rgb(12, 28, 42), 14)
                visibility = View.GONE
                elevation = dp(8).toFloat()
            }
            frame.addView(activeNames, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply {
                leftMargin = dp(28); rightMargin = dp(3); topMargin = dp(4)
            })

            fun jumpTo(y: Float, show: Boolean) {
                val index = (y / rail.height.coerceAtLeast(1) * 26).toInt().coerceIn(0, 25)
                val letter = ('A'..'Z').elementAt(index)
                val target = sections[letter]
                if (target != null) scroll.smoothScrollTo(0, target.top)
                val names = byLetter[letter].orEmpty().map { appLabel(it) }
                if (show) {
                    activeNames.text = if (names.isEmpty()) letter.toString() else
                        letter.toString() + "  •  " + names.joinToString("  ·  ")
                    activeNames.visibility = View.VISIBLE
                } else activeNames.visibility = View.GONE
            }
            rail.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN,
                    android.view.MotionEvent.ACTION_MOVE -> { jumpTo(event.y, true); true }
                    android.view.MotionEvent.ACTION_UP,
                    android.view.MotionEvent.ACTION_CANCEL -> { jumpTo(event.y, false); true }
                    else -> true
                }
            }
            val back = TextView(this).apply {
                text = "‹  CLOSE DRAWER"
                textSize = 12f; setTextColor(CYAN)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(5), dp(7), dp(5), dp(7))
                setOnClickListener { showRing() }
            }
            frame.addView(back, FrameLayout.LayoutParams(-1, dp(34), Gravity.BOTTOM))
            scroll.setPadding(0, 0, 0, dp(40))
            scroll.clipToPadding = false
        }

        drawerAction = { showDrawer() }
        resetDrawer = { showRing() }
        showRing()
        stage.addView(scrim, FrameLayout.LayoutParams(-1, -1))
        stage.addView(panel, panelParams)
        val edge = FrameLayout(this).apply {
            contentDescription = "IGRIS System panel. Tap or swipe right to open."
            isClickable = true
            addView(View(this@MainActivity).apply {
                background = rounded(Color.rgb(82, 221, 236), 8)
                elevation = dp(8).toFloat()
            }, FrameLayout.LayoutParams(dp(4), dp(76), Gravity.CENTER_VERTICAL or Gravity.START).apply {
                leftMargin = dp(5)
            })
            var downX = 0f
            var downY = 0f
            var moved = false
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX; downY = event.rawY; moved = false; true
                    }
                    android.view.MotionEvent.ACTION_MOVE -> {
                        if (event.rawX - downX > dp(12)) moved = true
                        true
                    }
                    android.view.MotionEvent.ACTION_UP -> {
                        if (event.rawX - downX > dp(18) || !moved) openPanel()
                        true
                    }
                    android.view.MotionEvent.ACTION_CANCEL -> true
                    else -> true
                }
            }
            if (Build.VERSION.SDK_INT >= 29) {
                post {
                    val top = ((height - dp(200)) / 2).coerceAtLeast(0)
                    systemGestureExclusionRects = listOf(Rect(0, top, dp(28), (top + dp(200)).coerceAtMost(height)))
                }
            }
        }
        stage.addView(edge, FrameLayout.LayoutParams(dp(34), -1, Gravity.START))
    }

    private fun showWebWorkspace() {
        activeTab = "assistant"
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        val stage = FrameLayout(this).apply { setBackgroundColor(Color.rgb(5, 9, 18)) }
        val web = android.webkit.WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.databaseEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.setBackgroundColor(Color.rgb(5, 9, 18))
        web.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun getDefaultVideoPoster(): Bitmap =
                Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }
        web.settings.useWideViewPort = true
        web.settings.loadWithOverviewMode = false
        web.webViewClient = object : android.webkit.WebViewClient() {
            override fun shouldOverrideUrlLoading(view: android.webkit.WebView, request: android.webkit.WebResourceRequest): Boolean {
                val u = request.url
                if (u.scheme == "file" && u.path?.startsWith("/android_asset/") == true) return false
                if (u.scheme == "https" || u.scheme == "http") {
                    try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (_: Exception) {}
                }
                return true
            }
        }
        web.addJavascriptInterface(object {
            @android.webkit.JavascriptInterface
            fun startVoice() {
                runOnUiThread {
                    listenOnce { result ->
                        val quoted = JSONObject.quote(result)
                        web.evaluateJavascript("window.igrisVoiceResult && window.igrisVoiceResult(" + quoted + ")", null)
                    }
                }
            }
            @android.webkit.JavascriptInterface
            fun getSavedKey(provider: String): String {
                if (provider !in setOf("key", "groqKey", "ttsKey")) return ""
                return decrypt(prefs.getString("web_key_" + provider, null)).orEmpty()
            }
            @android.webkit.JavascriptInterface
            fun saveKey(provider: String, value: String) {
                if (provider !in setOf("key", "groqKey", "ttsKey")) return
                try { prefs.edit().putString("web_key_" + provider, encrypt(value)).apply() } catch (_: Exception) {}
            }
            @android.webkit.JavascriptInterface
            fun speak(text: String) {
                runOnUiThread { if (ttsReady) { tts?.setSpeechRate(0.94f); tts?.setPitch(1.0f); tts?.speak(text.take(4000), TextToSpeech.QUEUE_FLUSH, null, "igris") } }
            }
            @android.webkit.JavascriptInterface
            fun stopNativeSpeech() { runOnUiThread { tts?.stop() } }
            @android.webkit.JavascriptInterface
            fun openDefaultHomeSettings(): Boolean {
                return try {
                    runOnUiThread { openDefaultHomeSettingsScreen() }
                    true
                } catch (_: Exception) { false }
            }
            @android.webkit.JavascriptInterface
            fun getPermissionStatus(): String {
                fun granted(p: String) = ContextCompat.checkSelfPermission(this@MainActivity, p) == PackageManager.PERMISSION_GRANTED
                return JSONObject().put("microphone", granted(Manifest.permission.RECORD_AUDIO))
                    .put("location", granted(Manifest.permission.ACCESS_FINE_LOCATION))
                    .put("notifications", if (Build.VERSION.SDK_INT >= 33) granted(Manifest.permission.POST_NOTIFICATIONS) else true).put("media", hasMusicAccess())
                    .put("accessibility", NeelmAccessibilityService.isEnabled(this@MainActivity)).toString()
            }
            @android.webkit.JavascriptInterface
            fun requestPermission(kind: String) {
                runOnUiThread {
                    val permission = when (kind.lowercase()) {
                        "microphone", "mic" -> "microphone"
                        "location" -> "location"
                        "media", "music" -> "music"
                        "notifications" -> "notifications"
                        "accessibility" -> "accessibility"
                        else -> return@runOnUiThread
                    }
                    val explanation = when (permission) {
                        "microphone" -> "Lets IGRIS hear your voice when you start voice input."
                        "location" -> "Lets IGRIS use your location for location-based requests."
                        "music" -> "Android notification access can expose notification contents, not just music controls. Enable it only if you want IGRIS to access this information."
                        "notifications" -> "Lets IGRIS show its own notifications."
                        else -> "Accessibility access can let IGRIS observe and interact with other apps. Enable it only if you want device controls."
                    }
                    val settingsNotice = if (permission == "music" || permission == "accessibility")
                        "\n\nYou can review or turn this access off in Android Settings." else ""
                    android.app.AlertDialog.Builder(this@MainActivity)
                        .setTitle("IGRIS • " + permission.replaceFirstChar { it.uppercase() })
                        .setMessage(explanation + settingsNotice + "\n\nContinue to Android's permission controls?")
                        .setNegativeButton("Not now", null)
                        .setPositiveButton("Continue") { _, _ ->
                            when (permission) {
                                "microphone" -> requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 804)
                                "location" -> requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 805)
                                "music" -> requestMusicAccess()
                                "notifications" -> if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 806)
                                "accessibility" -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            }
                        }.show()
                }
            }
            @android.webkit.JavascriptInterface
            fun hasMusicAccess(): Boolean {
                val manager = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
                return if (Build.VERSION.SDK_INT >= 27) manager.isNotificationListenerAccessGranted(ComponentName(this@MainActivity, MusicNotificationListener::class.java)) else false
            }
            @android.webkit.JavascriptInterface
            fun requestMusicAccess() {
                runOnUiThread { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            }
            @android.webkit.JavascriptInterface
            fun openBitChord(): Boolean {
                val intent = packageManager.getLaunchIntentForPackage("com.bitchord.app")
                    ?: packageManager.getLaunchIntentForPackage("com.bitchord")
                    ?: packageManager.getLaunchIntentForPackage("com.bitchord.music")
                    ?: packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                        .firstOrNull { it.loadLabel(packageManager).toString().equals("BitChord", true) }
                        ?.let { packageManager.getLaunchIntentForPackage(it.activityInfo.packageName) }
                if (intent == null) return false
                runOnUiThread { startActivity(intent) }
                return true
            }
            private fun session(): android.media.session.MediaController? {
                if (!hasMusicAccess()) return null
                return try {
                    val mgr = getSystemService(MEDIA_SESSION_SERVICE) as android.media.session.MediaSessionManager
                    mgr.getActiveSessions(ComponentName(this@MainActivity, MusicNotificationListener::class.java))
                        .firstOrNull { it.packageName.contains("bitchord", true) }
                } catch (_: Exception) { null }
            }
            @android.webkit.JavascriptInterface
            fun musicAction(action: String): Boolean {
                val c = session() ?: return false
                return try {
                    when (action.lowercase()) {
                        "play" -> c.transportControls.play()
                        "pause", "stop" -> c.transportControls.pause()
                        "shuffle", "repeat" -> return false
                        "like" -> { val old = c.metadata?.getRating(android.media.MediaMetadata.METADATA_KEY_USER_RATING)?.hasHeart() ?: false; c.transportControls.setRating(android.media.Rating.newHeartRating(!old)) }
                        "next" -> c.transportControls.skipToNext()
                        "previous", "prev" -> c.transportControls.skipToPrevious()
                        else -> return false
                    }
                    true
                } catch (_: Exception) { false }
            }
            @android.webkit.JavascriptInterface
            fun playQueueItem(queueId: Long): Boolean {
                val c = session() ?: return false
                return try { c.transportControls.skipToQueueItem(queueId); true } catch (_: Exception) { false }
            }
            @android.webkit.JavascriptInterface
            fun seekMusic(seconds: Double): Boolean {
                val c = session() ?: return false
                return try { c.transportControls.seekTo((seconds.coerceAtLeast(0.0) * 1000).toLong()); true } catch (_: Exception) { false }
            }
            @android.webkit.JavascriptInterface
            fun setMusicVolume(fraction: Double) {
                runOnUiThread {
                    val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, (fraction.coerceIn(0.0, 1.0) * max).roundToInt(), 0)
                }
            }
            @android.webkit.JavascriptInterface
            fun getMusicState(): String {
                val c = session()
                val m = c?.metadata
                val state = c?.playbackState
                return JSONObject().put("connected", c != null).put("access", hasMusicAccess())
                    .put("queue", JSONArray().apply {
                        c?.queue?.forEach { item ->
                            val desc = item.description
                            val art = try {
                                val bmp = desc.iconBitmap ?: desc.iconUri?.let { uri ->
                                    contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }
                                }
                                if (bmp == null) "" else {
                                    val scaled = Bitmap.createScaledBitmap(bmp, 96, 96, true)
                                    val bytes = java.io.ByteArrayOutputStream()
                                    scaled.compress(Bitmap.CompressFormat.PNG, 85, bytes)
                                    "data:image/png;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
                                }
                            } catch (_: Exception) { "" }
                            put(JSONObject().put("id", item.queueId).put("title", desc.title?.toString().orEmpty())
                                .put("artist", desc.subtitle?.toString().orEmpty()).put("artwork", art))
                        }
                    })
                    .put("artwork", try {
                        val bmp = m?.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART)
                            ?: m?.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART)
                        if (bmp == null) "" else {
                            val small = Bitmap.createScaledBitmap(bmp, 128, 128, true)
                            val bytes = java.io.ByteArrayOutputStream()
                            small.compress(Bitmap.CompressFormat.PNG, 90, bytes)
                            "data:image/png;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
                        }
                    } catch (_: Exception) { "" })
                    .put("volume", audio.getStreamVolume(AudioManager.STREAM_MUSIC).toDouble() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1))
                    .put("liked", m?.getRating(android.media.MediaMetadata.METADATA_KEY_USER_RATING)?.hasHeart() ?: false)
                    .put("activeQueueItemId", c?.playbackState?.activeQueueItemId ?: -1L)
                    .put("title", m?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) ?: "")
                    .put("artist", m?.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST) ?: "")
                    .put("playing", state?.state == android.media.session.PlaybackState.STATE_PLAYING)
                    .put("position", (state?.position ?: 0L) / 1000.0)
                    .put("duration", (m?.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION) ?: 0L) / 1000.0)
                    .toString()
            }
            @android.webkit.JavascriptInterface
            fun openNamedApp(name: String): Boolean {
                val normalized = name.trim().lowercase(Locale.ROOT)
                val pkg = when (normalized) {
                    "whatsapp business", "whatsappbusiness", "business whatsapp" -> "com.whatsapp.w4b"
                    "whatsapp" -> "com.whatsapp"
                    "bitchord" -> return openBitChord()
                    else -> return false
                }
                val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return false
                runOnUiThread {
                    try { startActivity(intent) } catch (_: android.content.ActivityNotFoundException) {
                        toast("App not installed")
                    }
                }
                return true
            }
            @android.webkit.JavascriptInterface
            fun openBusinessChat(phone: String): Boolean {
                val digits = phone.filter { it.isDigit() }
                if (digits.length !in 8..15) return false
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits")).apply {
                    setPackage("com.whatsapp.w4b")
                }
                return try {
                    runOnUiThread { startActivity(intent) }
                    true
                } catch (_: Exception) { false }
            }
            @android.webkit.JavascriptInterface
            fun openAppFromUrl(url: String): Boolean {
                if (!url.startsWith("https://")) return false
                return try { runOnUiThread { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }; true } catch (_: Exception) { false }
            }
        }, "AndroidAssistant")
        stage.addView(web, FrameLayout.LayoutParams(-1, -1))
        // The workspace is the main interface; expose only device-specific settings here.
        val settings = TextView(this).apply {
            text = "⚙"; textSize = 20f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = rounded(Color.argb(165, 15, 24, 40), 24)
            contentDescription = "Device settings"
            setOnClickListener { openDeviceSettings() }
        }
        stage.addView(settings, FrameLayout.LayoutParams(dp(42), dp(42), Gravity.TOP or Gravity.END).apply {
            topMargin = dp(12); rightMargin = dp(12)
        })
        val entry = if (!introShown) IntroVideoView(this) else null
        introShown = true
        if (entry != null) stage.addView(entry, FrameLayout.LayoutParams(-1, -1))
        installSystemPanel(stage)
        setContentView(stage)
        web.settings.allowFileAccess = true
        web.loadUrl("file:///android_asset/index.html")
        entry?.startEntry()
        greetOnce()
    }

    private fun openDefaultHomeSettingsScreen() {
        val candidates = listOf(
            Intent(Settings.ACTION_HOME_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidates) {
            try {
                startActivity(intent)
                return
            } catch (_: android.content.ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        Toast.makeText(this, "Android Home-app settings are unavailable on this device.", Toast.LENGTH_LONG).show()
    }

    private fun openDeviceSettings() {
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        buildShell()
        showSettings()
    }

    private fun exitWorkspace() {
        openDeviceSettings()
    }

    @Deprecated("Legacy back navigation")
    override fun onBackPressed() {
        if (activeTab != "assistant") { showWebWorkspace(); return }
        super.onBackPressed()
    }


    private fun appLabel(info: android.content.pm.ResolveInfo): String =
        prefs.getString("label_" + info.activityInfo.packageName, null) ?: info.loadLabel(packageManager).toString()
    private fun appSize(info: android.content.pm.ResolveInfo): Int =
        prefs.getInt("size_" + info.activityInfo.packageName, prefs.getInt("app_icon_size", 42)).coerceIn(28, 96)
    private fun customIcon(info: android.content.pm.ResolveInfo): android.graphics.drawable.Drawable {
        val pkg = prefs.getString("icon_" + info.activityInfo.packageName, null)
        val uri = prefs.getString("icon_uri_" + info.activityInfo.packageName, null)
        return try {
            if (uri != null) {
                val drawable = contentResolver.openInputStream(Uri.parse(uri))?.use { android.graphics.drawable.Drawable.createFromStream(it, null) }
                drawable ?: info.loadIcon(packageManager)
            } else if (pkg == null) info.loadIcon(packageManager) else packageManager.getApplicationIcon(pkg)
        }
        catch (_: Exception) { info.loadIcon(packageManager) }
    }
    private fun editApp(info: android.content.pm.ResolveInfo, refresh: () -> Unit) {
        val pkg = info.activityInfo.packageName
        android.app.AlertDialog.Builder(this).setTitle(appLabel(info))
            .setItems(arrayOf("Rename", "Resize", "Change logo", "Upload icon", "Reset appearance", "Uninstall app")) { _, which ->
            when (which) {
                0 -> {
                    val input = field("App name", appLabel(info))
                    android.app.AlertDialog.Builder(this).setTitle("App name").setView(input)
                        .setPositiveButton("Save") { _, _ ->
                            val name = input.text.toString().trim()
                            if (name.isNotEmpty()) prefs.edit().putString("label_" + pkg, name).apply()
                            refresh()
                        }.setNegativeButton("Cancel", null).show()
                }
                1 -> {
                    val slider = SeekBar(this).apply { max = 68; progress = appSize(info) - 28 }
                    android.app.AlertDialog.Builder(this).setTitle("Icon size").setView(slider)
                        .setPositiveButton("Save") { _, _ ->
                            prefs.edit().putInt("size_" + pkg, slider.progress + 28).apply(); refresh()
                        }.setNegativeButton("Cancel", null).show()
                }
                2 -> {
                    val apps = launchableApps()
                    android.app.AlertDialog.Builder(this).setTitle("Choose a logo from installed apps")
                        .setItems(apps.map { it.loadLabel(packageManager).toString() }.toTypedArray()) { _, i ->
                            prefs.edit().putString("icon_" + pkg, apps[i].activityInfo.packageName).remove("icon_uri_" + pkg).apply(); refresh()
                        }.setNegativeButton("Cancel", null).show()
                }
                3 -> {
                    iconTarget = pkg; iconRefresh = refresh
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), REQ_ICON)
                }
                4 -> { prefs.edit().remove("label_" + pkg).remove("size_" + pkg).remove("icon_" + pkg).remove("icon_uri_" + pkg).apply(); refresh() }
            }
        }.show()
    }
    private fun showCoolShyt() {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(8)) }
        val dialog = android.app.Dialog(this)
        panel.addView(label("Wallpapers", 18, Color.WHITE))
        panel.addView(actionButton("Choose wallpaper from gallery") {
            dialog.dismiss()
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_WALLPAPER)
        })
        panel.addView(label("System sounds", 18, Color.WHITE))
        listOf("Ringtone" to 1, "Notification" to 2, "Alarm" to 4).forEach { (name, type) ->
            panel.addView(actionButton("Choose " + name) {
                dialog.dismiss()
                val intent = Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, type)
                    .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, name)
                    .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                startActivityForResult(intent, 410 + type)
            })
        }
        dialog.setContentView(ScrollView(this).apply { addView(panel) }); dialog.show()
    }

    private fun showLauncherMenu() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            Glass.card(this, radius = 24, pad = 18)
            background = rounded(Color.rgb(16, 30, 38), 24)
        }
        panel.addView(label("Launcher", 22, Color.WHITE).apply {
            setPadding(0, 0, 0, dp(12))
        })
        val dialog = android.app.Dialog(this)
        listOf("Settings" to { showSettings() }, "Add widgets" to { pickWidget() }, "Edit launcher" to { if (homePage == 0) editHomeCanvas() else editExtraPage(homePage) }, "Customize settings" to { showCustomize() }, "All apps" to { showApps() }, "Manage widgets" to { if (homePage == 0) editHomeWidgets() else editExtraPage(homePage) }).forEach { (title, action) ->
            panel.addView(actionButton(title) { dialog.dismiss(); action() })
        }
        dialog.setContentView(panel)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * .86f).toInt(), -2)
    }

    private inner class IntroVideoView(context: Context) : FrameLayout(context) {
        private val texture = android.view.TextureView(context)
        private var player: android.media.MediaPlayer? = null
        private var released = false

        init {
            setBackgroundColor(Color.BLACK)
            alpha = 1f
            addView(texture, FrameLayout.LayoutParams(-1, -1))
            texture.surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {
                    playIntro(surface)
                }
                override fun onSurfaceTextureSizeChanged(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {
                    player?.videoWidth?.takeIf { it > 0 }?.let { fitVideo(it, player?.videoHeight ?: 0) }
                }
                override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture): Boolean {
                    releasePlayer()
                    return true
                }
                override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) {}
            }
        }

        fun startEntry() {
            if (texture.isAvailable) texture.surfaceTexture?.let { playIntro(it) }
        }

        private fun playIntro(surfaceTexture: android.graphics.SurfaceTexture) {
            if (player != null || released) return
            try {
                val media = android.media.MediaPlayer()
                player = media
                val chosenVideo = prefs.getString("intro_video_uri", null)
                if (!chosenVideo.isNullOrBlank()) {
                    media.setDataSource(this@MainActivity, Uri.parse(chosenVideo))
                } else {
                    val descriptor = assets.openFd("igris_intro.mp4")
                    media.setDataSource(descriptor.fileDescriptor, descriptor.startOffset, descriptor.length)
                    descriptor.close()
                }
                media.setSurface(android.view.Surface(surfaceTexture))
                media.setOnVideoSizeChangedListener { _, width, height -> fitVideo(width, height) }
                media.setOnPreparedListener {
                    it.setVolume(0.4f, 0.4f)
                    it.start()
                }
                media.setOnCompletionListener { fadeAway() }
                media.setOnErrorListener { _, _, _ -> fadeAway(); true }
                media.prepareAsync()
            } catch (_: Exception) {
                fadeAway()
            }
        }

        private fun fitVideo(videoWidth: Int, videoHeight: Int) {
            if (videoWidth <= 0 || videoHeight <= 0 || width <= 0 || height <= 0) return
            val scale = maxOf(width.toFloat() / videoWidth, height.toFloat() / videoHeight)
            val dx = (width - videoWidth * scale) / 2f
            val dy = (height - videoHeight * scale) / 2f
            val sx = videoWidth * scale / width
            val sy = videoHeight * scale / height
            val matrix = Matrix().apply { setScale(sx, sy, width / 2f, height / 2f) }
            texture.setTransform(matrix)
        }

        private fun fadeAway() {
            if (released) return
            animate().cancel()
            animate().alpha(0f).setDuration(700L).withEndAction {
                (parent as? android.view.ViewGroup)?.removeView(this)
                releasePlayer()
            }.start()
        }

        private fun releasePlayer() {
            if (released) return
            released = true
            try { player?.stop() } catch (_: Exception) {}
            try { player?.release() } catch (_: Exception) {}
            player = null
        }

        override fun onDetachedFromWindow() {
            animate().cancel()
            releasePlayer()
            super.onDetachedFromWindow()
        }
    }

    private inner class ParticleEntryView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val random = java.util.Random(41)
        private val particles = List(140) { Triple(random.nextFloat(), random.nextFloat(), random.nextFloat()) }
        private var started = 0L
        fun startEntry() {
            started = android.os.SystemClock.uptimeMillis()
            isClickable = true
            postInvalidateOnAnimation()
        }
        override fun onDraw(canvas: Canvas) {
            val t = ((android.os.SystemClock.uptimeMillis() - started) / 850f).coerceIn(0f, 1f)
            val ease = 1f - (1f - t) * (1f - t) * (1f - t)
            canvas.drawColor(Color.argb((255 * (1f - t)).toInt(), 5, 9, 18))
            val cx = width * .5f; val cy = height * .58f
            particles.forEachIndexed { i, p ->
                val x = p.first * width; val y = p.second * height
                val px = x + (cx - x) * ease; val py = y + (cy - y) * ease
                paint.color = if (i % 3 == 0) Color.rgb(153, 113, 255) else CYAN
                paint.alpha = (220 * (1f - t)).toInt()
                paint.strokeWidth = dp(1).toFloat()
                canvas.drawLine(px, py, px + (x - px) * .13f, py + (y - py) * .13f, paint)
                canvas.drawCircle(px, py, dp(1) * (1f + p.third * 1.5f), paint)
            }
            if (t < 1f) postInvalidateOnAnimation() else { isClickable = false; (parent as? android.view.ViewGroup)?.removeView(this) }
        }
    }

    private fun showAssistant() {
        space?.visibility = View.INVISIBLE
        activeTab = "assistant"; page.removeAllViews()
        page.addView(header("IGRIS", "IN SERVICE • AI ASSISTANT"))
        page.addView(HeartCoreView(this), LinearLayout.LayoutParams(-1, dp(130)))
        page.addView(label(assistantStatus, 10, CYAN))
        val messages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (history.isEmpty()) addMessage(messages, "assistant", "IGRIS in service. How can I help?")
        history.forEach { addMessage(messages, it.first, it.second) }
        val scroll = ScrollView(this).apply { addView(messages); isFillViewport = true }
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val input = EditText(this).apply {
            hint = "Message your assistant…"; setHintTextColor(MUTED); setTextColor(Color.WHITE); textSize = 15f
            maxLines = 3; Glass.card(this, radius = 18, pad = 12)
        }
        row.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(textButton("🎙", 20) { listenOnce { sendPrompt(it) } })
        row.addView(textButton("➤") {
            val text = input.text.toString().trim()
            if (text.isNotEmpty()) { input.setText(""); sendPrompt(text) }
        })
        page.addView(row); page.addView(textButton("Open web workspace", 14) { showWebWorkspace() }); page.addView(navBar())
        input.setOnEditorActionListener { _, _, _ ->
            val text = input.text.toString().trim()
            if (text.isNotEmpty()) { input.setText(""); sendPrompt(text) }; true
        }
    }

    private fun addMessage(parent: LinearLayout, who: String, message: String) {
        parent.addView(TextView(this).apply {
            text = (if (who == "user") "YOU" else displayName().uppercase()) + "\n" + message
            textSize = 14f; setTextColor(Color.WHITE); setPadding(dp(14), dp(10), dp(14), dp(10))
            background = rounded(if (who == "user") Color.rgb(22, 54, 75) else Color.rgb(19, 29, 46), 16)
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) })
    }

    private fun sendPrompt(prompt: String) {
        history.add("user" to prompt)
        val localResult = runLocalAction(prompt)
        if (localResult != null) {
            history.add("assistant" to localResult)
            assistantStatus = "READY"
            if (activeTab == "assistant") showAssistant()
            if (prefs.getBoolean("voice_replies", true) && ttsReady) tts?.speak(localResult, TextToSpeech.QUEUE_FLUSH, null, "assistant_action")
            return
        }
        assistantStatus = "THINKING"
        if (activeTab == "assistant") showAssistant()
        val key = decrypt(prefs.getString("api_key", null))
        val provider = prefs.getString("provider", "Groq") ?: "Groq"
        if (key.isNullOrBlank()) {
            history.add("assistant" to "Connect your API key in Settings → AI connection, then ask me again.")
            assistantStatus = "READY"; if (activeTab == "assistant") showAssistant(); return
        }
        Thread {
            val answer = try {
                if (provider == "Gemini") askGemini(key) else askGroq(key)
            } catch (e: Exception) {
                "I couldn't reach the AI service: " + (e.message ?: "connection error") + ". Check your connection and API settings."
            }
            runOnUiThread {
                history.add("assistant" to answer); assistantStatus = "SPEAKING"
                if (activeTab == "assistant") showAssistant()
                if (prefs.getBoolean("voice_replies", true) && ttsReady) tts?.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "assistant_reply")
                assistantStatus = "READY"
            }
        }.start()
    }

    private fun runLocalAction(raw: String): String? {
        val command = raw.trim()
        val lower = command.lowercase(Locale.ROOT)
        val tvCommands = mapOf(
            "turn on" to ("switch" to "on"), "turn off" to ("switch" to "off"),
            "volume up" to ("audioVolume" to "volumeUp"), "volume down" to ("audioVolume" to "volumeDown"),
            "mute" to ("audioMute" to "mute"), "unmute" to ("audioMute" to "unmute"),
            "next channel" to ("tvChannel" to "channelUp"), "previous channel" to ("tvChannel" to "channelDown"),
            "pause" to ("mediaPlayback" to "pause"), "play" to ("mediaPlayback" to "play")
        )
        val tvPhrase = lower.removePrefix("please ").replace(Regex("^(?:the )?(?:samsung )?tv "), "")
        val tvAction = when {
            tvPhrase == "turn on the tv" || tvPhrase == "turn on tv" -> tvCommands["turn on"]
            tvPhrase == "turn off the tv" || tvPhrase == "turn off tv" -> tvCommands["turn off"]
            lower.contains("tv") || lower.contains("samsung") -> tvCommands[tvPhrase.removeSuffix(" the tv").removeSuffix(" tv")]
            else -> null
        }
        if (tvAction != null) {
            sendSamsungCommand(tvAction.first, tvAction.second)
            return "Sending the TV command."
        }
        if (lower.contains("default launcher") || lower.contains("default home") ||
            lower.contains("home app settings") || lower.contains("launcher settings") ||
            lower.contains("change default launcher") || lower.contains("default home app")) {
            openDefaultHomeSettingsScreen()
            return "Opening Android's default Home app settings. Choose IGRIS there to make it your default launcher."
        }
        if (lower in listOf("show apps", "open app drawer", "all apps")) {
            showApps()
            return "Opening your app drawer."
        }
        if (lower in listOf("go home", "home screen", "show home")) {
            showHome()
            return "Back to your home screen."
        }
        if (lower in listOf("volume up", "increase volume")) {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
            VolumeBar.show(this)
            return "Media volume increased."
        }
        if (lower in listOf("volume down", "decrease volume")) {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
            VolumeBar.show(this)
            return "Media volume decreased."
        }
        if (lower == "stop listening") {
            stopService(Intent(this, WakeService::class.java))
            return "Background listening stopped."
        }
        if (lower in listOf("what time is it", "tell me the time")) {
            return "It's " + java.text.SimpleDateFormat("h:mm a", Locale.getDefault()).format(java.util.Date()) + "."
        }
        val openMatch = Regex("^(?:please )?(?:open|launch|start) (.+)$", RegexOption.IGNORE_CASE).find(command)
        if (openMatch != null) {
            val target = openMatch.groupValues[1].substringBefore(" and ").trim()
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val matches = packageManager.queryIntentActivities(launcher, PackageManager.MATCH_ALL)
            val match = matches.firstOrNull { it.loadLabel(packageManager).toString().equals(target, true) }
                ?: matches.firstOrNull { it.loadLabel(packageManager).toString().contains(target, true) }
            if (match != null) {
                val launch = packageManager.getLaunchIntentForPackage(match.activityInfo.packageName)
                if (launch != null) {
                    startActivity(launch)
                    return "Opening " + match.loadLabel(packageManager).toString() + "."
                }
            }
            return "I couldn't find an installed app named " + target + "."
        }
        return null
    }

    private fun sendSamsungCommand(capability: String, command: String) {
        val id = prefs.getString("st_device", "").orEmpty().trim()
        val token = decrypt(prefs.getString("st_token", null))
        if (id.isBlank() || token.isNullOrBlank()) {
            reportTvResult("Set up Samsung SmartThings in Settings, Remote PC & TV first.")
            return
        }
        Thread {
            val result = try {
                val encoded = Uri.encode(id)
                val body = JSONObject().put("commands", JSONArray().put(JSONObject()
                    .put("component", "main").put("capability", capability).put("command", command)))
                val response = postJson("https://api.smartthings.com/v1/devices/" + encoded + "/commands", token, body)
                if (response.has("error")) "SmartThings rejected the command."
                else "SmartThings accepted the TV command. Check the TV for the result."
            } catch (_: Exception) {
                "Couldn't send the TV command. Check the connection, token and supported TV controls."
            }
            runOnUiThread { reportTvResult(result) }
        }.start()
    }

    private fun reportTvResult(message: String) {
        history.add("assistant" to message)
        if (activeTab == "assistant") showAssistant()
        if (prefs.getBoolean("voice_replies", true) && ttsReady)
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "tv_result")
    }

    private fun askGroq(key: String): String {
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content",
            "You are a helpful personal Android assistant. Be clear, honest and concise. The user's preferred name is " + displayName() + ". Never claim an action was performed unless confirmed."))
        history.takeLast(16).forEach { (who, text) ->
            messages.put(JSONObject().put("role", if (who == "user") "user" else "assistant").put("content", text))
        }
        val body = JSONObject().put("model", prefs.getString("model", "llama-3.3-70b-versatile"))
            .put("messages", messages).put("temperature", 0.7)
        val response = postJson("https://api.groq.com/openai/v1/chat/completions", key, body)
        return response.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
    }

    private fun askGemini(key: String): String {
        val contents = JSONArray()
        history.takeLast(16).forEach { (who, text) ->
            contents.put(JSONObject().put("role", if (who == "user") "user" else "model")
                .put("parts", JSONArray().put(JSONObject().put("text", text))))
        }
        val body = JSONObject().put("contents", contents).put("systemInstruction",
            JSONObject().put("parts", JSONArray().put(JSONObject().put("text",
                "You are a helpful personal Android assistant. The user's preferred name is " + displayName() + ". Be clear and honest."))))
        val model = prefs.getString("gemini_model", "gemini-2.0-flash") ?: "gemini-2.0-flash"
        val response = postJson("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + key, null, body)
        return response.getJSONArray("candidates").getJSONObject(0).getJSONObject("content")
            .getJSONArray("parts").getJSONObject(0).getString("text")
    }

    private fun postJson(endpoint: String, key: String?, body: JSONObject): JSONObject {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"; connection.connectTimeout = 20000; connection.readTimeout = 30000
        connection.doOutput = true; connection.setRequestProperty("Content-Type", "application/json")
        if (key != null) connection.setRequestProperty("Authorization", "Bearer " + key)
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val response = stream.bufferedReader().use { it.readText() }; connection.disconnect()
        if (code !in 200..299) throw IllegalStateException("AI service HTTP " + code + ": " + response.take(180))
        return JSONObject(response)
    }

    private fun showApps(filter: String = "") {
        activeTab = "apps"; page.removeAllViews()
        page.addView(header("All apps", "SEARCH AND OPEN INSTALLED APPS"))
        val search = EditText(this).apply {
            hint = "Search apps"; setHintTextColor(MUTED); setTextColor(Color.WHITE)
            Glass.card(this, radius = 16, pad = 12); setText(filter)
        }
        page.addView(search)
        val scroll = ScrollView(this); val grid = GridLayout(this).apply {
            columnCount = prefs.getInt("drawer_columns", 4).coerceIn(3, 6)
        }; scroll.addView(grid)
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        fun populate(query: String) {
            grid.removeAllViews()
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                .filter { it.activityInfo.packageName != packageName }.distinctBy { it.activityInfo.packageName }
                .filter { it.loadLabel(packageManager).toString().contains(query, true) }
                .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
            apps.forEach { info ->
                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(3), dp(11), dp(3), dp(11))
                    setOnClickListener { packageManager.getLaunchIntentForPackage(info.activityInfo.packageName)?.let { startActivity(it) } }
                }
                item.setOnLongClickListener { editApp(info) { showApps(search.text.toString()) }; true }
                val iconSize = appSize(info)
                item.addView(glassIcon(customIcon(info)),
                    LinearLayout.LayoutParams(dp(iconSize + 12), dp(iconSize + 12)))
                item.addView(TextView(this).apply {
                    text = appLabel(info); textSize = 11f; gravity = Gravity.CENTER; maxLines = 2; setTextColor(Color.WHITE)
                })
                grid.addView(item, GridLayout.LayoutParams().apply { width = 0; height = -2; columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f) })
            }
        }
        populate(filter)
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { populate(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        page.addView(navBar())
    }

    private fun showSettings() {
        space?.visibility = View.INVISIBLE
        activeTab = "settings"; page.removeAllViews()
        page.addView(header("Device settings", "VOICE • PERMISSIONS • CONNECTION"))
        val scroll = ScrollView(this); val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val menu = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        content.addView(actionButton("Menu ▾") {
            menu.visibility = if (menu.visibility == View.GONE) View.VISIBLE else View.GONE
        })
        content.addView(menu)
        fun menuItem(title: String, subtitle: String = "", action: () -> Unit) {
            menu.addView(actionButton(if (subtitle.isEmpty()) title else "$title  •  $subtitle") { action() })
        }
        fun info(title: String, message: String) {
            android.app.AlertDialog.Builder(this).setTitle(title).setMessage(message)
                .setPositiveButton("OK", null).show()
        }
        menuItem("cool shyt") { showCoolShyt() }
        menuItem("Chat") { showAssistant() }
        menuItem("Memory") { info("Memory", "Chat history is available in Chat. Long-term memory is not configured yet.") }
        menuItem("Skills") { info("Skills", "Ask the assistant to help with a task in Chat.") }
        menuItem("Ideas", "Things you can ask") {
            info("Ideas", "Try asking for writing help, explanations, or ideas.")
        }
        menuItem("Artifacts", "Pages, documents, code") {
            info("Artifacts", "Dedicated artifact editing is not available in this build.")
        }
        menuItem("Activities", "Read, steps & gestures") {
            info("Activities", "Activity history is not available in this build.")
        }
        menuItem("Tasks") { info("Tasks", "Task scheduling is not available in this build.") }
        menuItem("Remote PC & TV") {
            val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(12)) }
            panel.addView(sectionTitle("PC"))
            panel.addView(label("No PC paired • Windows companion required", 14, MUTED))
            panel.addView(sectionTitle("SAMSUNG SMART TV • SMARTTHINGS"))
            panel.addView(label("Requires a compatible TV registered in SmartThings. Use a token with device read and execute permissions.", 14, MUTED))
            val device = field("SmartThings device ID", prefs.getString("st_device", "") ?: "")
            val token = field("SmartThings access token", "").apply {
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            panel.addView(device); panel.addView(token)
            panel.addView(actionButton("Save Samsung connection") {
                val id = device.text.toString().trim()
                val key = token.text.toString().trim()
                if (id.isBlank()) {
                    Toast.makeText(this, "Enter the SmartThings device ID.", Toast.LENGTH_SHORT).show()
                } else {
                    val edit = prefs.edit().putString("st_device", id)
                    if (key.isNotBlank()) edit.putString("st_token", encrypt(key))
                    edit.apply()
                    token.setText("")
                    Toast.makeText(this, "Connection settings saved.", Toast.LENGTH_SHORT).show()
                }
            })
            panel.addView(actionButton("Forget Samsung connection") {
                prefs.edit().remove("st_device").remove("st_token").apply()
                device.setText(""); token.setText("")
            })
            panel.addView(sectionTitle("ANDROID TV"))
            panel.addView(label("No TV connected", 14, MUTED))
            val ip = field("TV IP address", prefs.getString("tv_address", "") ?: "")
            panel.addView(ip)
            panel.addView(actionButton("Save TV address") {
                prefs.edit().putString("tv_address", ip.text.toString().trim()).apply()
                Toast.makeText(this, "Address saved; pairing is not implemented yet.", Toast.LENGTH_SHORT).show()
            })
            panel.addView(sectionTitle("GOOGLE CAST"))
            panel.addView(label("Cast discovery and playback controls are not connected yet.", 14, MUTED))
            android.app.AlertDialog.Builder(this).setTitle("Remote PC & TV")
                .setView(ScrollView(this).apply { addView(panel) }).setPositiveButton("Close", null).show()
        }
        menuItem("Phone controls") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + packageName)))
        }
        menuItem("Appearance") { showCustomize() }
        menuItem("Settings") { menu.visibility = View.GONE }
        menuItem("Docs", "How to use JARVIS") {
            info("How to use JARVIS", "Tap the heart on Home to chat. Open Customize to change your launcher and wallpaper.")
        }
        menuItem("Edit top bar") {
            info("Top bar", "Top bar editing is not available in this build.")
        }
        menu.addView(Switch(this).apply {
            text = "Spoken replies • Replies play aloud"; setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean("voice_replies", true)
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean("voice_replies", checked).apply() }
        })
        content.addView(sectionTitle("YOUR IDENTITY"))
        val name = field("What should I call you?", prefs.getString("name", "Mikey") ?: "")
        content.addView(name)
        val address = Spinner(this).apply {
            adapter = darkAdapter(listOf("Use my name", "Call me Sir", "Sir + my name"))
            setSelection(prefs.getInt("address_mode", 0).coerceIn(0, 2))
        }; content.addView(address)
        content.addView(sectionTitle("ASSISTANT"))
        val assistantName = field("Assistant name", prefs.getString("assistant_name", "⚚ IGRIS") ?: "⚚ IGRIS")
        content.addView(assistantName)
        val greetingVoice = Switch(this).apply { text = "Speak time-based greeting"; setTextColor(Color.WHITE); isChecked = prefs.getBoolean("greeting_voice", true) }
        content.addView(greetingVoice)
        content.addView(sectionTitle("AI CONNECTION"))
        val provider = Spinner(this).apply {
            adapter = darkAdapter(listOf("Groq", "Gemini"))
            setSelection(if (prefs.getString("provider", "Groq") == "Gemini") 1 else 0)
        }; content.addView(provider)
        val key = field("API key (encrypted on this device)", ""); key.inputType = 129; content.addView(key)
        val groq = field("Groq model", prefs.getString("model", "llama-3.3-70b-versatile") ?: ""); content.addView(groq)
        val gemini = field("Gemini model", prefs.getString("gemini_model", "gemini-2.0-flash") ?: ""); content.addView(gemini)
        content.addView(sectionTitle("VOICE"))
        val voice = Switch(this).apply { text = "Speak assistant replies"; setTextColor(Color.WHITE); isChecked = prefs.getBoolean("voice_replies", true) }
        content.addView(voice)
        content.addView(actionButton("Choose intro video") {
            val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("video/mp4")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            startActivityForResult(pick, REQ_INTRO_VIDEO)
        })
        content.addView(actionButton("Remove custom intro video") {
            prefs.edit().remove("intro_video_uri").apply()
            Toast.makeText(this, "Custom intro video removed.", Toast.LENGTH_SHORT).show()
        })
        content.addView(actionButton("App permissions") { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + packageName))) })
        content.addView(actionButton("Save settings") {
            val encrypted = if (key.text.toString().isNotBlank()) encrypt(key.text.toString().trim()) else prefs.getString("api_key", "") ?: ""
            prefs.edit().putString("name", name.text.toString().trim().ifBlank { "Mikey" })
                .putString("assistant_name", assistantName.text.toString().trim().ifBlank { "⚚ IGRIS" }).putBoolean("greeting_voice", greetingVoice.isChecked)
                .putInt("address_mode", address.selectedItemPosition).putString("provider", provider.selectedItem.toString())
                .putString("api_key", encrypted).putString("model", groq.text.toString().trim().ifBlank { "llama-3.3-70b-versatile" })
                .putString("gemini_model", gemini.text.toString().trim().ifBlank { "gemini-2.0-flash" })
                .putBoolean("voice_replies", voice.isChecked).apply()
            Toast.makeText(this, "Settings saved on this device.", Toast.LENGTH_SHORT).show()
        })
        content.addView(label("API keys are encrypted using Android Keystore. Never share your key or commit it to GitHub.", 11, MUTED))
        CyanSettings.apply(content)
        scroll.addView(content); page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f)); page.addView(actionButton("Back to IGRIS") { showWebWorkspace() })
    }

    private fun showCustomize() {
        space?.visibility = View.INVISIBLE
        activeTab = "customize"; page.removeAllViews()
        page.addView(header("Customize", "MAKE THE HOME SCREEN YOURS"))
        val scroll = ScrollView(this); val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(sectionTitle("ORBIT HOME"))
        val gridToggle = Switch(this).apply {
            text = "Perspective grid"; setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean("grid_visible", true)
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean("grid_visible", checked).apply() }
        }
        content.addView(gridToggle)
        fun sliderSetting(title: String, key: String, min: Int, max: Int, default: Int) {
            val value = label("", 12, MUTED).apply { setPadding(0, dp(12), 0, dp(2)) }
            fun update(n: Int) { value.text = title + "  •  " + n }
            val initial = prefs.getInt(key, default).coerceIn(min, max)
            update(initial)
            content.addView(value)
            content.addView(SeekBar(this).apply {
                this.max = max - min
                progress = initial - min
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                        if (fromUser) update(p + min)
                    }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) {
                        prefs.edit().putInt(key, s.progress + min).apply()
                    }
                })
            })
        }
        sliderSetting("Clock size", "clock_size", 32, 128, 96)
        content.addView(actionButton("Clock font") {
            val fonts = arrayOf("Thin", "Light", "Regular", "Medium", "Bold", "Monospace", "Serif")
            val families = arrayOf("sans-serif-thin", "sans-serif-light", "sans-serif", "sans-serif-medium", "sans-serif-black", "monospace", "serif")
            android.app.AlertDialog.Builder(this).setTitle("Clock font").setItems(fonts) { _, i ->
                prefs.edit().putString("clock_font", families[i]).apply()
            }.setNegativeButton("Cancel", null).show()
        })
        val ringStart = content.childCount
        sliderSetting("Orbit icon size", "orbit_size", 16, 36, 25)
        sliderSetting("Orbit width", "orbit_width", 25, 43, 40)
        val ring = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        while (content.childCount > ringStart) {
            val v = content.getChildAt(ringStart); content.removeViewAt(ringStart); ring.addView(v)
        }
        ring.addView(actionButton("Choose ring apps") { pickOrbitApps() })
        content.addView(actionButton("Ring settings ▾") {
            ring.visibility = if (ring.visibility == View.GONE) View.VISIBLE else View.GONE
        })
        content.addView(ring)
        content.addView(sectionTitle("HOME EXPERIENCE"))
        content.addView(Switch(this).apply {
            text = "Show shortcut dock"; setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean("dock_visible", true)
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean("dock_visible", checked).apply() }
        })
        content.addView(actionButton("Choose dock apps") { pickDockApps() })
        content.addView(Switch(this).apply {
            text = "Show app drawer in dock"; setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean("dock_drawer", true)
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean("dock_drawer", checked).apply() }
        })
        sliderSetting("AI core height", "heart_height", 64, 160, 96)
        sliderSetting("Wallpaper dimming", "wallpaper_dim", 0, 220, 160)
        content.addView(label("App drawer columns", 12, MUTED))
        val columns = Spinner(this).apply {
            adapter = darkAdapter(listOf("3", "4", "5", "6"))
            setSelection((prefs.getInt("drawer_columns", 4) - 3).coerceIn(0, 3))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, position: Int, id: Long) {
                    prefs.edit().putInt("drawer_columns", position + 3).apply()
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        content.addView(columns)
        sliderSetting("App icon size", "app_icon_size", 32, 72, 42)
        content.addView(label("Changes save automatically. Return home to preview.", 11, MUTED))
        content.addView(actionButton("Choose wallpaper") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_WALLPAPER)
        })
        content.addView(actionButton("Add Android widget") { pickWidget() })
        content.addView(actionButton("Open app drawer") { showApps() })
        content.addView(sectionTitle("VOLUME BAR"))
        sliderSetting("Volume bar thickness", "volume_width", 28, 72, 44)
        fun choice(key: String, names: List<String>) {
            content.addView(Spinner(this).apply {
                adapter = darkAdapter(names)
                setSelection(prefs.getInt(key, 0).coerceIn(0, names.lastIndex))
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(p: AdapterView<*>?, v: View?, position: Int, id: Long) {
                        prefs.edit().putInt(key, position).apply()
                    }
                    override fun onNothingSelected(p: AdapterView<*>?) {}
                }
            })
        }
        choice("volume_color", listOf("Teal", "Purple", "Pink", "White"))
        choice("volume_side", listOf("Right side", "Left side"))
        content.addView(actionButton("Preview glass volume bar") { VolumeBar.show(this) })
        content.addView(sectionTitle("SYSTEM CONTROLS"))
        content.addView(actionButton("Display and lock-screen settings") { startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS)) })
        content.addView(actionButton("Set as default home app") { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) })
        content.addView(label("Android's secure lock screen cannot be replaced by a third-party launcher. System settings remain under your control.", 11, MUTED))
        scroll.addView(content); page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f)); page.addView(navBar())
    }

    private fun showVolumeControl() {
        val seek = SeekBar(this).apply {
            max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC); progress = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) { if (user) audio.setStreamVolume(AudioManager.STREAM_MUSIC, p, 0) }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(12)) }
        box.addView(label("MEDIA VOLUME", 12, CYAN)); box.addView(seek)
        android.app.AlertDialog.Builder(this).setTitle("Volume").setView(box).setPositiveButton("Done", null).show()
    }

    private fun navBar(): View {
        return textButton("⚙  Settings", 14) { showSettings() }.apply {
            contentDescription = "Open settings"
        }
    }

    private fun editHomeWidgets() {
        val ids = prefs.getStringSet("widget_ids", emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }
        val options = mutableListOf("Add widget", "Choose shortcut dock apps")
        options.addAll(ids.map { "Remove widget: " + (widgetManager.getAppWidgetInfo(it)?.loadLabel(packageManager) ?: it.toString()) })
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Edit main home")
            .setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> { homePage = 0; pickWidget() }
                    1 -> pickDockApps()
                    else -> {
                        val id = ids[which - 2]
                        val remaining = prefs.getStringSet("widget_ids", emptySet()).orEmpty().toMutableSet()
                        remaining.remove(id.toString())
                        prefs.edit().putStringSet("widget_ids", remaining).apply()
                        widgetHost.deleteAppWidgetId(id); showHome()
                    }
                }
            }.setNegativeButton("Close", null).show()
    }

    private fun pickWidget() {
        widgetPage = homePage
        pendingWidgetId = widgetHost.allocateAppWidgetId()
        startActivityForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_PICK)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId), REQ_PICK_WIDGET)
    }
    private fun restoreWidgets(container: FrameLayout) {
        prefs.getStringSet("widget_ids", emptySet()).orEmpty().forEach { raw ->
            val id = raw.toIntOrNull() ?: return@forEach
            widgetManager.getAppWidgetInfo(id)?.let { addWidgetView(container, id, it) }
        }
    }
    private fun addWidgetView(container: FrameLayout, id: Int, info: android.appwidget.AppWidgetProviderInfo) {
        val view = widgetHost.createView(this, id, info); view.setAppWidget(id, info)
        val key = "widget_" + id
        val width = prefs.getInt(key + "_w", 300).coerceIn(80, 600)
        val height = prefs.getInt(key + "_h", (info.minHeight / resources.displayMetrics.density).toInt().coerceAtLeast(80)).coerceIn(64, 600)
        val index = container.childCount
        val x = prefs.getInt(key + "_x", 0)
        val y = prefs.getInt(key + "_y", index * (height + 8))
        val wrapper = FrameLayout(this)
        wrapper.addView(view, FrameLayout.LayoutParams(-1, -1))
        val lp = FrameLayout.LayoutParams(dp(width), dp(height)).apply { leftMargin = dp(x); topMargin = dp(y) }
        container.addView(wrapper, lp)
        container.minimumHeight = maxOf(container.minimumHeight, dp(y + height + 8))
        installMoveResize(wrapper, key, width, height, container) {
            val ids = if (homePage == 0) prefs.getStringSet("widget_ids", emptySet()).orEmpty() else pageWidgetIds(homePage)
            if (id.toString() in ids) editHomeOrPageWidget(id)
        }
    }

    private fun editHomeOrPageWidget(id: Int) {
        val index = homePage
        android.app.AlertDialog.Builder(this).setTitle("Widget")
            .setItems(arrayOf("Remove widget")) { _, _ ->
                val key = if (index == 0) "widget_ids" else "page_widgets_" + index
                val ids = prefs.getStringSet(key, emptySet()).orEmpty().toMutableSet()
                ids.remove(id.toString()); prefs.edit().putStringSet(key, ids).apply()
                widgetHost.deleteAppWidgetId(id); showExtraPage(index)
            }.setNegativeButton("Close", null).show()
    }

    private fun installMoveResize(item: View, key: String, initialW: Int, initialH: Int, container: FrameLayout, onEdit: () -> Unit) {
        // A separate handle leaves the widget's own controls usable.
        val wrapper = item as FrameLayout
        val handle = TextView(this).apply {
            text = "⠿"; gravity = Gravity.CENTER; textSize = 16f; setTextColor(CYAN)
            background = rounded(Color.argb(190, 16, 30, 48), 10)
            contentDescription = "Move or resize"
        }
        wrapper.addView(handle, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.END or Gravity.TOP))
        handle.setOnClickListener { onEdit() }
        handle.setOnTouchListener(object : View.OnTouchListener {
            var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
            override fun onTouch(v: View, e: android.view.MotionEvent): Boolean {
                val lp = wrapper.layoutParams as FrameLayout.LayoutParams
                when (e.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        downX = e.rawX; downY = e.rawY; startX = lp.leftMargin; startY = lp.topMargin; moved = false
                        v.parent.requestDisallowInterceptTouchEvent(true); return true
                    }
                    android.view.MotionEvent.ACTION_MOVE -> {
                        val dx = e.rawX - downX; val dy = e.rawY - downY
                        if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > dp(5)) moved = true
                        if (moved) {
                            lp.leftMargin = (startX + dx).toInt().coerceIn(0, (container.width - lp.width).coerceAtLeast(0))
                            lp.topMargin = (startY + dy).toInt().coerceAtLeast(0); wrapper.layoutParams = lp
                            container.minimumHeight = maxOf(container.minimumHeight, lp.topMargin + lp.height + dp(8))
                        }; return true
                    }
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                        v.parent.requestDisallowInterceptTouchEvent(false)
                        if (moved) prefs.edit().putInt(key + "_x", (lp.leftMargin / resources.displayMetrics.density).toInt())
                            .putInt(key + "_y", (lp.topMargin / resources.displayMetrics.density).toInt()).apply()
                        else if (e.actionMasked == android.view.MotionEvent.ACTION_UP) resizeItem(key, initialW, initialH, wrapper, container, onEdit)
                        return true
                    }
                }; return false
            }
        })
    }

    private fun resizeItem(key: String, w: Int, h: Int, item: FrameLayout, container: FrameLayout, onEdit: () -> Unit) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), 0) }
        val width = SeekBar(this).apply { max = 520; progress = w.coerceIn(80, 600) - 80 }
        val height = SeekBar(this).apply { max = 536; progress = h.coerceIn(64, 600) - 64 }
        box.addView(label("Width", 14, CYAN)); box.addView(width)
        box.addView(label("Height", 14, CYAN)); box.addView(height)
        android.app.AlertDialog.Builder(this).setTitle("Size and position").setView(box)
            .setNeutralButton("More") { _, _ -> onEdit() }
            .setNegativeButton("Cancel", null).setPositiveButton("Apply") { _, _ ->
                val nw = width.progress + 80; val nh = height.progress + 64
                prefs.edit().putInt(key + "_w", nw).putInt(key + "_h", nh).apply()
                val lp = item.layoutParams as FrameLayout.LayoutParams
                lp.width = dp(nw).coerceAtMost(container.width.coerceAtLeast(dp(80))); lp.height = dp(nh); item.layoutParams = lp
                container.minimumHeight = maxOf(container.minimumHeight, lp.topMargin + lp.height + dp(8))
            }.show()
    }
    private fun attachWidget(id: Int, info: android.appwidget.AppWidgetProviderInfo) {
        if (widgetPage != 0) {
            val key = "page_widgets_" + widgetPage
            val ids = prefs.getStringSet(key, emptySet()).orEmpty().toMutableSet()
            ids.add(id.toString()); prefs.edit().putStringSet(key, ids).apply()
            pendingWidgetId = -1; showExtraPage(widgetPage); return
        }
        val ids = prefs.getStringSet("widget_ids", emptySet()).orEmpty().toMutableSet(); ids.add(id.toString())
        prefs.edit().putStringSet("widget_ids", ids).apply()
        pendingWidgetId = -1
        showHome()
    }
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK) {
            if ((requestCode == REQ_PICK_WIDGET || requestCode == REQ_CONFIG_WIDGET) && pendingWidgetId >= 0) {
                widgetHost.deleteAppWidgetId(pendingWidgetId)
                pendingWidgetId = -1
            }
            return
        }
        if (requestCode == REQ_INTRO_VIDEO) {
            val uri = data?.data ?: return
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            prefs.edit().putString("intro_video_uri", uri.toString()).apply()
            Toast.makeText(this, "Intro video saved. Previewing it now.", Toast.LENGTH_SHORT).show()
            showWebWorkspace()
            return
        }
        if (requestCode == REQ_ICON) {
            val uri = data?.data ?: return
            val pkg = iconTarget ?: return
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            prefs.edit().putString("icon_uri_" + pkg, uri.toString()).apply()
            iconRefresh?.invoke(); iconTarget = null; iconRefresh = null
            return
        }
        if (requestCode in listOf(411, 412, 414)) {
            val uri = data?.getParcelableExtra<Uri>(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            try {
                if (Settings.System.canWrite(this)) {
                    android.media.RingtoneManager.setActualDefaultRingtoneUri(this, requestCode - 410, uri)
                    toast("Sound applied.")
                } else {
                    toast("Allow modify system settings to apply sounds, then choose again.")
                    startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + packageName)))
                }
            } catch (_: Exception) { toast("Could not apply sound.") }
            return
        }
        when (requestCode) {
            REQ_PICK_WIDGET -> {
                val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId) ?: pendingWidgetId
                if (id < 0) return
                pendingWidgetId = id
                val info = widgetManager.getAppWidgetInfo(id) ?: return
                if (info.configure != null) startActivityForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                    .setComponent(info.configure).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id), REQ_CONFIG_WIDGET)
                else attachWidget(id, info)
            }
            REQ_CONFIG_WIDGET -> {
                val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId) ?: pendingWidgetId
                widgetManager.getAppWidgetInfo(id)?.let { attachWidget(id, it) }
            }
            REQ_WALLPAPER -> {
                val uri = data?.data ?: return
                try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
                prefs.edit().putString("wallpaper_uri", uri.toString()).apply()
                buildShell()
                showHome()
                Toast.makeText(this, "Wallpaper applied to the launcher.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private var pendingVoice: ((String) -> Unit)? = null
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC) {
            val callback = pendingVoice; pendingVoice = null
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED && callback != null) listenOnce(callback)
            else toast("Microphone permission is required for voice commands.")
        }
    }
    private fun listenOnce(onResult: (String) -> Unit) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { toast("Speech recognition unavailable."); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingVoice = onResult
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC); return
        }
        speech?.destroy()
        speech = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { assistantStatus = "LISTENING" }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { assistantStatus = "THINKING" }
                override fun onError(error: Int) { assistantStatus = "READY"; toast("Didn't catch that. Try again.") }
                override fun onResults(results: Bundle?) {
                    assistantStatus = "READY"
                    results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { onResult(it) }
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN"))
        }
    }

    private fun encrypt(value: String): String {
        if (value.isBlank()) return ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }
    private fun decrypt(value: String?): String? = try {
        if (value.isNullOrBlank()) null else {
            val bytes = Base64.decode(value, Base64.NO_WRAP); val iv = bytes.copyOfRange(0, 12)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
        }
    } catch (_: Exception) { null }
    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "assistant_api_key_v1"
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    private fun field(hintText: String, value: String) = EditText(this).apply {
        hint = hintText; setHintTextColor(MUTED); setTextColor(Color.WHITE); textSize = 14f; setText(value)
        background = rounded(Color.rgb(20, 31, 49), 14); setPadding(dp(13), dp(10), dp(13), dp(10))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) }
    }
    private fun sectionTitle(text: String) = label(text, 11, CYAN).apply { setPadding(0, dp(16), 0, dp(8)) }
    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(15), dp(14), dp(15), dp(14))
        background = rounded(Color.argb(225, 15, 27, 44), 20)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(13) }
    }
    private fun label(text: String, size: Int, color: Int) = TextView(this).apply { this.text = text; textSize = size.toFloat(); setTextColor(color) }
    private fun textButton(text: String, size: Int = 18, action: () -> Unit) = TextView(this).apply {
        this.text = text; textSize = size.toFloat(); gravity = Gravity.CENTER; setTextColor(CYAN)
        setPadding(dp(10), dp(8), dp(10), dp(8)); setOnClickListener { action() }
    }
    private fun actionButton(text: String, action: () -> Unit) = TextView(this).apply {
        this.text = text; textSize = 14f; setTextColor(Color.WHITE); setPadding(dp(14), dp(13), dp(14), dp(13))
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.rgb(17, 29, 48), Color.rgb(24, 42, 62))).apply { cornerRadius = dp(18).toFloat(); setStroke(dp(1), Color.argb(75, 110, 196, 220)) }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
        setOnClickListener { action() }
    }
    private fun glassIcon(icon: android.graphics.drawable.Drawable): ImageView = ImageView(this).apply {
        setImageDrawable(icon)
        scaleType = ImageView.ScaleType.FIT_CENTER
        Glass.card(this, radius = 16, pad = 7)
        Polish.roundIcon(this)
    }

    private fun darkAdapter(items: List<String>) =
        object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, items) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View =
                super.getView(position, convertView, parent).also {
                    (it as TextView).setTextColor(Color.WHITE)
                }
            override fun getDropDownView(position: Int, convertView: View?, parent: android.view.ViewGroup): View =
                super.getDropDownView(position, convertView, parent).also {
                    (it as TextView).setTextColor(Color.WHITE)
                    it.setBackgroundColor(Color.rgb(20, 28, 45))
                }
        }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat(); setStroke(dp(1), Color.argb(55, 120, 190, 220))
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun displayName(): String {
        val name = prefs.getString("name", "Mikey") ?: "Mikey"
        return when (prefs.getInt("address_mode", 0)) { 1 -> "Sir"; 2 -> "Sir " + name; else -> name }
    }

    override fun onStart() { super.onStart(); try { widgetHost.startListening() } catch (_: Exception) {} }
    override fun onStop() { Shade.dismiss(); VolumeBar.dismiss(); try { widgetHost.stopListening() } catch (_: Exception) {}; super.onStop() }
    override fun onDestroy() {
        try { unregisterReceiver(voiceEvents) } catch (_: Exception) {}
        speech?.destroy(); tts?.stop(); tts?.shutdown(); super.onDestroy()
    }
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
            VolumeBar.show(this)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
    // A projected, rotating light core; the entire surface opens the AI workspace.
    /** A lightweight projected sphere; front and back points are depth shaded. */
    private inner class HeartCoreView(context: Context) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private val points = ArrayList<FloatArray>()
        private var phase = 0f
        private var last = 0L
        init {
            for (lat in -7..7) {
                val phi = lat * Math.PI / 16
                for (lon in 0 until 32) {
                    val theta = lon * Math.PI / 16
                    points.add(floatArrayOf((kotlin.math.cos(phi)*kotlin.math.cos(theta)).toFloat(),
                        kotlin.math.sin(phi).toFloat(), (kotlin.math.cos(phi)*kotlin.math.sin(theta)).toFloat()))
                }
            }
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val now = android.os.SystemClock.uptimeMillis()
            val dt = if (last == 0L) 0f else ((now-last)/1000f).coerceAtMost(.05f)
            last = now; phase = (phase + dt * .65f) % (Math.PI*2).toFloat()
            val x = width*.5f; val y = height*.5f
            val r = minOf(height*.32f, width*.14f)
            if (r <= 0f) return
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(x,y,r*1.85f, intArrayOf(0x7746CFFF,0x333F70FF,0x00000000),floatArrayOf(0f,.52f,1f),Shader.TileMode.CLAMP)
            canvas.drawCircle(x,y,r*1.85f,p)
            p.shader = RadialGradient(x-r*.35f,y-r*.4f,r*1.6f,intArrayOf(0xFF9AF4FF.toInt(),0xFF23678F.toInt(),0xFF101C3C.toInt(),0xFF050A18.toInt()),floatArrayOf(0f,.32f,.75f,1f),Shader.TileMode.CLAMP)
            canvas.drawCircle(x,y,r,p); p.shader = null
            val ca = kotlin.math.cos(phase); val sa = kotlin.math.sin(phase)
            fun project(v: FloatArray): FloatArray {
                val xx = v[0]*ca + v[2]*sa
                val zz = -v[0]*sa + v[2]*ca
                val yy = v[1]*.96f - zz*.28f
                return floatArrayOf(x+xx*r,y+yy*r,v[1]*.28f+zz*.96f)
            }
            for (v in points) {
                val q = project(v)
                if (q[2] < 0f) continue
                p.color = Color.argb((75+170*q[2]).toInt().coerceIn(0,255),130,233,255)
                canvas.drawCircle(q[0],q[1],r*(.012f+.018f*q[2]),p)
            }
            p.style = Paint.Style.STROKE; p.strokeWidth = r*.018f
            p.color = 0x9979E9FF.toInt(); canvas.drawCircle(x,y,r,p)
            for (j in 0..1) {
                canvas.save(); canvas.rotate(if (j==0) -22f else 24f,x,y)
                val rx=r*(1.32f+j*.18f); val ry=r*(.27f+j*.08f)
                p.color=if(j==0) 0xAA80EAFF.toInt() else 0x777B91FF
                canvas.drawOval(x-rx,y-ry,x+rx,y+ry,p)
                val t=phase*1.7f+j*2f
                p.style=Paint.Style.FILL; p.color=0xFFC0F7FF.toInt()
                canvas.drawCircle(x+rx*kotlin.math.cos(t),y+ry*kotlin.math.sin(t),r*.05f,p)
                p.style=Paint.Style.STROKE; canvas.restore()
            }
            postInvalidateOnAnimation()
        }
    }

    private inner class LivingLightformView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
            maskFilter = android.graphics.BlurMaskFilter(dp(8).toFloat(), android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        private val path = Path()
        private var phase = 0f
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas); val w = width.toFloat(); val h = height.toFloat()
            for (ribbon in 0..4) {
                path.reset()
                for (step in 0..80) {
                    val x = w * (.12f + step / 80f * .76f)
                    val t = step / 80f * (Math.PI.toFloat() * 2f)
                    val wave = kotlin.math.sin((t + phase + ribbon * 1.18f).toDouble()).toFloat() * (h * (.12f + ribbon * .012f))
                    val bend = kotlin.math.cos((t * .55f + ribbon * 1.18f).toDouble()).toFloat() * h * .10f
                    val y = h * .5f + wave + bend
                    if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                val color = intArrayOf(CYAN, Color.rgb(104,129,255), Color.rgb(54,218,204), Color.rgb(170,111,255), Color.rgb(95,175,255))[ribbon]
                paint.color = color; paint.alpha = 185; paint.strokeWidth = dp(2).toFloat()
                glow.color = color; glow.alpha = 90; glow.strokeWidth = dp(7).toFloat()
                canvas.drawPath(path, glow); canvas.drawPath(path, paint)
            }
            phase += .035f; postInvalidateDelayed(32)
        }
    }

    companion object {
        private const val APP_WIDGET_HOST_ID = 0x41535354
        private const val REQ_PICK_WIDGET = 401
        private const val REQ_CONFIG_WIDGET = 402
        private const val REQ_WALLPAPER = 403
        private const val REQ_MIC = 404
        private const val REQ_ICON = 405
        private const val REQ_INTRO_VIDEO = 406
        private const val ACTION_WAKE = "com.assistingmikey.assistant.WAKE"
        private const val ACTION_COMMAND = "com.assistingmikey.assistant.COMMAND"
        private val CYAN = Color.rgb(92, 222, 232)
        private val MUTED = Color.rgb(135, 156, 180)
    }
}
