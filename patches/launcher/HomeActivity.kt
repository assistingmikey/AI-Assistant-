package com.jarvis.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.SweepGradient
import android.view.View
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Native Android HOME surface, separate from Tauri's existing assistant activity. */
class HomeActivity : Activity() {
  private val handler = Handler(Looper.getMainLooper())
  private lateinit var root: LinearLayout
  private lateinit var content: LinearLayout
  private lateinit var clock: TextView
  private lateinit var date: TextView
  private lateinit var search: EditText
  private lateinit var speechOverlay: TextView
  private lateinit var lightform: LivingLightformView
  private var apps: List<LaunchableApp> = emptyList()

  private data class LaunchableApp(val label: String, val packageName: String)
  private enum class AssistantState { IDLE, LISTENING, THINKING, SPEAKING }

  private val clockTick = object : Runnable {
    override fun run() {
      if (!isFinishing) {
        clock.text = SimpleDateFormat("h:mm", Locale.getDefault()).format(Date())
        date.text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date())
        handler.postDelayed(this, 30_000)
      }
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    window.statusBarColor = Color.TRANSPARENT
    window.navigationBarColor = Color.rgb(9, 12, 20)
    window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
      android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
    apps = loadApps()
    buildHome()
    handleAssistantIntent(intent)
    handler.post(clockTick)
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleAssistantIntent(intent)
  }

  private fun handleAssistantIntent(intent: Intent?) {
    val state = intent?.getStringExtra("assistant_state") ?: return
    val message = intent.getStringExtra("assistant_text").orEmpty()
    setAssistantState(state, message)
  }

  private fun setAssistantState(rawState: String, message: String = "") {
    val state = when (rawState.lowercase(Locale.ROOT)) {
      "listening" -> AssistantState.LISTENING
      "thinking" -> AssistantState.THINKING
      "speaking" -> AssistantState.SPEAKING
      else -> AssistantState.IDLE
    }
    lightform.state = state
    speechOverlay.text = message
    speechOverlay.visibility = if (state == AssistantState.SPEAKING && message.isNotBlank()) View.VISIBLE else View.GONE
    lightform.invalidate()
  }

  override fun onDestroy() {
    handler.removeCallbacks(clockTick)
    super.onDestroy()
  }

  private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

  private fun text(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
    TextView(this).apply {
      text = value
      textSize = size
      setTextColor(color)
      if (bold) typeface = Typeface.create("sans-serif", Typeface.BOLD)
      gravity = Gravity.CENTER
    }

  private fun panel(radius: Int = 24): GradientDrawable =
    GradientDrawable(
      GradientDrawable.Orientation.TL_BR,
      intArrayOf(Color.rgb(27, 34, 49), Color.rgb(15, 20, 31))
    ).apply {
      cornerRadius = dp(radius).toFloat()
      setStroke(dp(1), Color.argb(48, 210, 225, 255))
    }

  private fun buildHome() {
    root = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(22), dp(52), dp(22), dp(18))
      background = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.rgb(8, 12, 21), Color.rgb(17, 25, 40), Color.rgb(8, 12, 21))
      )
    }

    val header = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER
      setPadding(0, dp(24), 0, dp(22))
    }
    clock = text("9:41", 58f, Color.WHITE, true)
    date = text("", 14f, Color.rgb(170, 184, 205))
    header.addView(clock, matchWrap())
    header.addView(date, matchWrap())
    root.addView(header, matchWrap())

    val assistant = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER
      setPadding(dp(12), dp(8), dp(12), dp(14))
      background = panel(30)
      isClickable = true
      isFocusable = true
      contentDescription = "Activate assistant"
      setOnClickListener { openAssistant() }
    }
    lightform = LivingLightformView(this)
    assistant.addView(lightform, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(118)))
    speechOverlay = text("", 18f, Color.WHITE, true).apply { visibility = View.GONE; maxLines = 3; setPadding(dp(12), dp(4), dp(12), dp(8)) }
    assistant.addView(speechOverlay, matchWrap())
    assistant.addView(text("TAP TO AWAKEN", 11f, Color.rgb(193, 211, 239), true), matchWrap())
    root.addView(assistant, LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, dp(184)
    ).apply { bottomMargin = dp(18) })

    content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val contentScroll = ScrollView(this).apply {
      isFillViewport = true
      addView(content)
    }
    root.addView(contentScroll, LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
    ))
    showHomeContent()
    applyWallpaper()

    val drawerButton = TextView(this).apply {
      text = "All apps  ·  ${apps.size}"
      textSize = 15f
      setTextColor(Color.WHITE)
      gravity = Gravity.CENTER
      background = panel(22)
      setPadding(dp(16), dp(15), dp(16), dp(15))
      setOnClickListener { showDrawer() }
    }
    root.addView(drawerButton, matchWrap())
    val customize = text("CUSTOMIZE  ·  LAYOUT  ·  WALLPAPER", 11f, Color.rgb(180, 201, 231), true)
    customize.setPadding(0, dp(12), 0, dp(2))
    customize.setOnClickListener { showCustomization() }
    root.addView(customize, matchWrap())
    setContentView(root)
  }

  private fun showCustomization() {
    content.removeAllViews()
    val prefs = getSharedPreferences("launcher_custom", MODE_PRIVATE)
    val title = text("Make it yours", 23f, Color.WHITE, true)
    title.gravity = Gravity.START or Gravity.CENTER_VERTICAL
    content.addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)))
    val subtitle = text("Your home screen, your rules.", 12f, Color.rgb(157, 175, 202))
    subtitle.gravity = Gravity.START or Gravity.CENTER_VERTICAL
    content.addView(subtitle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(28)))

    fun option(label: String, value: String, action: () -> Unit) {
      val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = panel(18)
        setPadding(dp(14), 0, dp(14), 0)
        isClickable = true
        setOnClickListener { action() }
      }
      row.addView(text(label, 14f, Color.WHITE).apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL },
        LinearLayout.LayoutParams(0, dp(54), 1f))
      row.addView(text(value, 13f, Color.rgb(143, 205, 255), true), LinearLayout.LayoutParams(dp(104), dp(54)))
      content.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)).apply { bottomMargin = dp(9) })
    }

    option("App grid columns", prefs.getInt("columns", 4).toString()) {
      val current = prefs.getInt("columns", 4)
      prefs.edit().putInt("columns", if (current >= 6) 3 else current + 1).apply()
      showCustomization()
    }
    option("App icon size", "${prefs.getInt("icon_size", 42)} dp") {
      val current = prefs.getInt("icon_size", 42)
      prefs.edit().putInt("icon_size", if (current >= 63) 35 else current + 7).apply()
      showCustomization()
    }
    option("Favourites row", if (prefs.getBoolean("show_favourites", true)) "Visible" else "Hidden") {
      prefs.edit().putBoolean("show_favourites", !prefs.getBoolean("show_favourites", true)).apply()
      showCustomization()
    }
    option("Choose wallpaper", "Browse") {
      val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "image/*"
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
      }
      startActivityForResult(picker, 701)
    }
    option("Reset appearance", "Reset") {
      prefs.edit().clear().apply()
      root.background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.rgb(8, 12, 21), Color.rgb(17, 25, 40), Color.rgb(8, 12, 21)))
      showCustomization()
    }
    val back = text("←  Back to home", 14f, Color.rgb(185, 205, 235), true)
    back.setOnClickListener { showHomeContent() }
    content.addView(back, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
  }

  override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
    super.onActivityResult(requestCode, resultCode, data)
    if (requestCode == 701 && resultCode == RESULT_OK) {
      val uri = data?.data ?: return
      try {
        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        getSharedPreferences("launcher_custom", MODE_PRIVATE).edit().putString("wallpaper_uri", uri.toString()).apply()
        applyWallpaper()
      } catch (_: Exception) {
        Toast.makeText(this, "Wallpaper couldn't be applied", Toast.LENGTH_SHORT).show()
      }
    }
  }

  private fun applyWallpaper() {
    val saved = getSharedPreferences("launcher_custom", MODE_PRIVATE).getString("wallpaper_uri", null) ?: return
    try {
      val stream = contentResolver.openInputStream(android.net.Uri.parse(saved)) ?: return
      val bitmap = android.graphics.BitmapFactory.decodeStream(stream)
      stream.close()
      if (bitmap != null) root.background = android.graphics.drawable.BitmapDrawable(resources, bitmap).apply {
        gravity = Gravity.FILL
      }
    } catch (_: Exception) { }
  }

  private fun showHomeContent() {
    content.removeAllViews()
    val showFavourites = getSharedPreferences("launcher_custom", MODE_PRIVATE).getBoolean("show_favourites", true)
    if (showFavourites) {
      val label = text("FAVOURITES", 11f, Color.rgb(142, 160, 188), true)
      label.gravity = Gravity.START or Gravity.CENTER_VERTICAL
      content.addView(label, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34)))
    }
    val favourites = apps.filter {
      it.packageName in listOf(
        "com.android.chrome", "com.google.android.youtube",
        "com.whatsapp", "com.instagram.android",
        "com.google.android.apps.maps", "com.android.settings"
      )
    }.take(8)
    if (showFavourites) addAppGrid(favourites.ifEmpty { apps.take(8) })
  }

  private fun showDrawer() {
    content.removeAllViews()
    val title = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
    }
    val heading = text("Applications", 22f, Color.WHITE, true)
    heading.gravity = Gravity.START or Gravity.CENTER_VERTICAL
    title.addView(heading, LinearLayout.LayoutParams(0, dp(48), 1f))
    val close = text("Done", 14f, Color.rgb(185, 205, 235), true)
    close.setOnClickListener { showHomeContent() }
    title.addView(close, LinearLayout.LayoutParams(dp(64), dp(48)))
    content.addView(title)

    search = EditText(this).apply {
      hint = "Search apps"
      setSingleLine(true)
      textSize = 15f
      setTextColor(Color.WHITE)
      setHintTextColor(Color.rgb(145, 158, 180))
      setPadding(dp(16), 0, dp(16), 0)
      background = panel(18)
    }
    content.addView(search, LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
    ).apply { topMargin = dp(10); bottomMargin = dp(12) })

    val scroll = ScrollView(this)
    val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    scroll.addView(grid)
    content.addView(scroll, LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
    ))
    fun render(query: String) {
      grid.removeAllViews()
      addAppGrid(apps.filter { it.label.contains(query, ignoreCase = true) }, grid)
    }
    render("")
    search.addTextChangedListener(object : TextWatcher {
      override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
      override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
        render(s?.toString().orEmpty())
      }
      override fun afterTextChanged(s: Editable?) {}
    })
  }

  private fun addAppGrid(items: List<LaunchableApp>, target: LinearLayout = content) {
    items.forEachIndexed { index, app ->
      val columns = getSharedPreferences("launcher_custom", MODE_PRIVATE).getInt("columns", 4).coerceIn(3, 6)
      val iconSize = getSharedPreferences("launcher_custom", MODE_PRIVATE).getInt("icon_size", 42).coerceIn(32, 70)
      if (index % columns == 0) {
        target.addView(LinearLayout(this).apply {
          orientation = LinearLayout.HORIZONTAL
          tag = "launcher-row"
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(maxOf(96, iconSize + 45))))
      }
      val row = target.getChildAt(target.childCount - 1) as LinearLayout
      val cell = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(3), dp(6), dp(3), dp(6))
        setOnClickListener { launchApp(app.packageName) }
      }
      val appIcon = ImageView(this).apply {
        try {
          setImageDrawable(packageManager.getApplicationIcon(app.packageName))
        } catch (_: Exception) {
          setImageDrawable(null)
        }
        scaleType = ImageView.ScaleType.FIT_CENTER
      }
      cell.addView(appIcon, LinearLayout.LayoutParams(dp(iconSize), dp(iconSize)).apply {
        bottomMargin = dp(5)
      })
      cell.addView(text(app.label, 10f, Color.rgb(226, 233, 245)).apply {
        maxLines = 2
      }, matchWrap())
      row.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
    }
  }

  private fun loadApps(): List<LaunchableApp> {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    @Suppress("DEPRECATION")
    return packageManager.queryIntentActivities(intent, 0)
      .mapNotNull { info ->
        val appPackage = info.activityInfo?.packageName ?: return@mapNotNull null
        if (appPackage == applicationContext.packageName) return@mapNotNull null
        LaunchableApp(info.loadLabel(packageManager).toString(), appPackage)
      }
      .distinctBy { it.packageName }
      .sortedBy { it.label.lowercase(Locale.getDefault()) }
  }

  private fun launchApp(packageName: String) {
    val launch = packageManager.getLaunchIntentForPackage(packageName)
    if (launch == null) {
      Toast.makeText(this, "App unavailable", Toast.LENGTH_SHORT).show()
      return
    }
    startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }

  private fun openAssistant() {
    val intent = packageManager.getLaunchIntentForPackage(applicationContext.packageName)
    if (intent == null) {
      Toast.makeText(this, "Assistant unavailable", Toast.LENGTH_SHORT).show()
      return
    }
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    intent.putExtra("from_home_launcher", true)
    startActivity(intent)
  }

  /**
   * An original animated lightform: folded, flowing ribbons rather than a generic orb.
   * The animation is intentionally self-contained until live voice-state events are wired in.
   */
  private inner class LivingLightformView(context: android.content.Context) : View(context) {
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ribbon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bounds = RectF()
    private var phase = 0f
    var state: AssistantState = AssistantState.IDLE

    init {
      importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
      super.onDraw(canvas)
      val cx = width / 2f
      val cy = height / 2f
      val scale = (height.coerceAtMost(width) * 0.37f)
      phase += 0.018f
      val breathe = when (state) {
        AssistantState.IDLE -> 1f + kotlin.math.sin(phase.toDouble()).toFloat() * 0.035f
        AssistantState.LISTENING -> 1f + kotlin.math.sin((phase * 2.8f).toDouble()).toFloat() * 0.075f
        AssistantState.THINKING -> 1f + kotlin.math.sin((phase * 1.5f).toDouble()).toFloat() * 0.045f
        AssistantState.SPEAKING -> 1f + kotlin.math.sin((phase * 4.2f).toDouble()).toFloat() * 0.095f
      }

      // A soft pool of light behind the form.
      glow.shader = android.graphics.RadialGradient(
        cx, cy, scale * 1.28f,
        intArrayOf(Color.argb(55, 55, 178, 255), Color.argb(18, 133, 91, 255), Color.TRANSPARENT),
        null, android.graphics.Shader.TileMode.CLAMP
      )
      canvas.drawCircle(cx, cy, scale * 1.28f, glow)
      glow.shader = null

      // Four interwoven, asymmetrical ribbons create a shifting folded-light silhouette.
      for (i in 0..3) {
        val rotation = phase * (if (i % 2 == 0) 15f else -11f) + i * 90f
        canvas.save()
        canvas.rotate(rotation, cx, cy)
        val w = scale * breathe * (0.88f + i * 0.045f)
        val h = scale * (0.54f + (i % 2) * 0.12f)
        val path = Path().apply {
          moveTo(cx - w, cy + h * 0.12f)
          cubicTo(cx - w * 0.92f, cy - h * 1.05f, cx + w * 0.18f, cy - h * 1.12f, cx + w * 0.82f, cy - h * 0.2f)
          cubicTo(cx + w * 1.18f, cy + h * 0.48f, cx + w * 0.12f, cy + h * 1.12f, cx - w * 0.52f, cy + h * 0.54f)
          cubicTo(cx - w * 0.98f, cy + h * 0.16f, cx - w * 0.2f, cy - h * 0.34f, cx + w * 0.48f, cy - h * 0.22f)
        }
        ribbon.strokeWidth = dp(if (i == 0) 2 else 1).toFloat() + (i * 0.22f)
        ribbon.alpha = (if (state == AssistantState.SPEAKING) 205 else if (state == AssistantState.LISTENING) 190 else 150) + i * 12
        ribbon.shader = SweepGradient(
          cx, cy,
          intArrayOf(
            Color.rgb(105, 226, 255),
            Color.rgb(116, 139, 255),
            Color.rgb(210, 143, 255),
            Color.rgb(105, 226, 255)
          ), null
        )
        canvas.drawPath(path, ribbon)
        canvas.restore()
      }
      ribbon.shader = null

      // Tiny light fragments orbit the ribbons, keeping the centre visually open.
      val fragmentCount = if (state == AssistantState.THINKING) 11 else 7
      for (i in 0 until fragmentCount) {
        val angle = phase * (if (state == AssistantState.THINKING) 0.9f else 0.45f + i * 0.035f) + i * (Math.PI.toFloat() * 2f / fragmentCount)
        val radius = scale * (0.82f + 0.08f * kotlin.math.sin((phase * 1.7f + i).toDouble()).toFloat())
        val x = cx + kotlin.math.cos(angle.toDouble()).toFloat() * radius
        val y = cy + kotlin.math.sin(angle.toDouble()).toFloat() * radius * 0.52f
        fill.color = if (state == AssistantState.LISTENING) Color.rgb(111, 245, 220) else if (state == AssistantState.SPEAKING) Color.rgb(226, 190, 255) else if (i % 2 == 0) Color.rgb(128, 224, 255) else Color.rgb(191, 157, 255)
        fill.alpha = 170
        canvas.drawCircle(x, y, dp(if (i % 3 == 0) 2 else 1).toFloat(), fill)
      }
      if (isShown) postInvalidateDelayed(32)
    }
  }

  private fun matchWrap() = LinearLayout.LayoutParams(
    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
  )
}
