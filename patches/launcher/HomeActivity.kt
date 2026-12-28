package com.jarvis.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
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
  private var apps: List<LaunchableApp> = emptyList()

  private data class LaunchableApp(val label: String, val packageName: String)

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
    handler.post(clockTick)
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

    val assistant = TextView(this).apply {
      text = "⚚\n\nTalk to your assistant"
      textSize = 17f
      setTextColor(Color.WHITE)
      gravity = Gravity.CENTER
      setPadding(dp(16), dp(18), dp(16), dp(18))
      background = panel(28)
      setOnClickListener { openAssistant() }
    }
    root.addView(assistant, LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, dp(112)
    ).apply { bottomMargin = dp(18) })

    content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    root.addView(content, LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
    ))
    showHomeContent()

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
    setContentView(root)
  }

  private fun showHomeContent() {
    content.removeAllViews()
    val label = text("FAVOURITES", 11f, Color.rgb(142, 160, 188), true)
    label.gravity = Gravity.START or Gravity.CENTER_VERTICAL
    content.addView(label, LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, dp(34)
    ))
    val favourites = apps.filter {
      it.packageName in listOf(
        "com.android.chrome", "com.google.android.youtube",
        "com.whatsapp", "com.instagram.android",
        "com.google.android.apps.maps", "com.android.settings"
      )
    }.take(8)
    addAppGrid(favourites.ifEmpty { apps.take(8) })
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
      if (index % 4 == 0) {
        target.addView(LinearLayout(this).apply {
          orientation = LinearLayout.HORIZONTAL
          tag = "launcher-row"
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(96)))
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
      cell.addView(appIcon, LinearLayout.LayoutParams(dp(42), dp(42)).apply {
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

  private fun matchWrap() = LinearLayout.LayoutParams(
    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
  )
}
