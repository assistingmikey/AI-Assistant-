package com.assistingmikey.assistant

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.MotionEvent
import android.view.View
import android.widget.*

private val SHADE_CYAN = Color.parseColor("#22E6FF")
class ShadeService : NotificationListenerService() {
    override fun onListenerConnected() { live = this }
    override fun onListenerDisconnected() { live = null }
    companion object { var live: ShadeService? = null }
}
private fun View.slab(c: Canvas, p: Paint, r: RectF, radius: Float, on: Boolean) {
    val d = resources.displayMetrics.density
    p.style = Paint.Style.FILL; p.shader = null
    p.color = Color.rgb(34, 44, 56)
    c.drawRoundRect(RectF(r.left, r.top + 4*d, r.right, r.bottom + 4*d), radius, radius, p)
    p.shader = LinearGradient(r.left,r.top,r.right,r.bottom,
        if(on) Color.rgb(20,190,215) else Color.rgb(26,33,44),
        if(on) Color.rgb(6,80,100) else Color.rgb(9,12,19),Shader.TileMode.CLAMP)
    if(on) p.setShadowLayer(9*d,0f,0f,SHADE_CYAN)
    c.drawRoundRect(r,radius,radius,p)
    p.clearShadowLayer(); p.shader=null; p.style=Paint.Style.STROKE; p.strokeWidth=1.2f*d
    p.color=if(on) SHADE_CYAN else Color.argb(80,200,235,255)
    c.drawRoundRect(r,radius,radius,p)
}
private class Tile(context: Context, val name: String, var on: Boolean) : View(context) {
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private val d=resources.displayMetrics.density
    init { setLayerType(LAYER_TYPE_SOFTWARE,null); contentDescription=name }
    override fun onDraw(c: Canvas) {
        val size=minOf(width-20*d,72*d)
        val box=RectF((width-size)/2,10*d,(width+size)/2,10*d+size)
        slab(c,p,box,20*d,on)
        p.style=Paint.Style.FILL; p.textAlign=Paint.Align.CENTER; p.textSize=25*d; p.color=Color.WHITE
        val glyph=when(name) { "Wi-Fi" -> "◉"; "Data" -> "↕"; "Sound" -> "♪"; "Bluetooth" -> "ᛒ"; "Torch" -> "☼"; else -> "◎" }
        c.drawText(glyph,box.centerX(),box.centerY()-(p.ascent()+p.descent())/2,p)
        p.textSize=12*d; p.color=if(on) SHADE_CYAN else Color.rgb(190,200,212)
        c.drawText(name,width/2f,box.bottom+22*d,p)
    }
}
private class Brightness(context: Context,var level: Float,val change:(Float)->Unit): View(context) {
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private val d=resources.displayMetrics.density
    init { setLayerType(LAYER_TYPE_SOFTWARE,null); contentDescription="Brightness" }
    override fun onDraw(c:Canvas) {
        val r=RectF(4*d,8*d,width-4*d,height-12*d); slab(c,p,r,r.height()/2,false)
        val y=r.centerY(); val start=r.left+52*d; val end=r.right-28*d; val x=start+(end-start)*level
        p.style=Paint.Style.STROKE; p.strokeCap=Paint.Cap.ROUND; p.strokeWidth=2*d; p.color=Color.WHITE
        c.drawCircle(r.left+28*d,y,8*d,p)
        p.strokeWidth=5*d; p.color=Color.rgb(45,55,68); c.drawLine(start,y,end,y,p)
        p.color=SHADE_CYAN; p.setShadowLayer(8*d,0f,0f,SHADE_CYAN); c.drawLine(start,y,x,y,p)
        p.style=Paint.Style.FILL; c.drawCircle(x,y,11*d,p); p.clearShadowLayer()
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        parent.requestDisallowInterceptTouchEvent(true)
        level=((e.x-56*d)/(width-88*d)).coerceIn(0f,1f); change(level); invalidate()
        if(e.actionMasked==MotionEvent.ACTION_UP || e.actionMasked==MotionEvent.ACTION_CANCEL) parent.requestDisallowInterceptTouchEvent(false)
        return true
    }
}
object Shade {
    private var dialog:Dialog?=null
    private var torch=false
    fun dismiss() { try { dialog?.dismiss() } catch(_:Exception) {}; dialog=null }
    fun show(a:Activity) {
        if(dialog?.isShowing==true) return
        val d=a.resources.displayMetrics.density
        fun dp(v:Int)=(v*d).toInt()
        val cr=a.contentResolver
        fun open(action:String) {
            dismiss()
            try { a.startActivity(Intent(action)) } catch(_:Exception) { a.startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        val list=LinearLayout(a).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(16),dp(44),dp(16),dp(30)) }
        fun add(v:View,h:Int=-2) { list.addView(v,LinearLayout.LayoutParams(-1,h).apply { bottomMargin=dp(12) }) }
        fun text(s:CharSequence,size:Float=14f)=TextView(a).apply { text=s; textSize=size; setTextColor(Color.WHITE) }
        fun card(v:TextView)=v.apply {
            background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(Color.rgb(26,33,44),Color.rgb(9,12,19))).apply {
                cornerRadius=22*d; setStroke(dp(1),Color.argb(80,200,235,255))
            }
            setPadding(dp(18),dp(14),dp(18),dp(14))
        }
        fun tile(name:String,on:Boolean,run:(Tile)->Unit)=Tile(a,name,on).apply {
            setOnClickListener {
                animate().scaleX(.85f).scaleY(.85f).setDuration(80).withEndAction {
                    animate().scaleX(1f).scaleY(1f).setDuration(180).start(); run(this)
                }.start()
            }
        }
        fun row(vararg tiles:View) { add(LinearLayout(a).apply { tiles.forEach { addView(it,LinearLayout.LayoutParams(0,dp(114),1f)) } }) }
        add(TextClock(a).apply { format12Hour="h:mm"; format24Hour="HH:mm"; textSize=46f; setTextColor(Color.WHITE) })
        row(tile("Wi-Fi",Settings.Global.getInt(cr,"wifi_on",0)!=0) { open(Settings.ACTION_WIFI_SETTINGS) },
            tile("Data",false) { open(Settings.ACTION_DATA_ROAMING_SETTINGS) },
            tile("Sound",false) { open(Settings.ACTION_SOUND_SETTINGS) })
        row(tile("Bluetooth",Settings.Global.getInt(cr,"bluetooth_on",0)!=0) { open(Settings.ACTION_BLUETOOTH_SETTINGS) },
            tile("Torch",torch) { t ->
                try {
                    val cm=a.getSystemService(CameraManager::class.java)
                    val id=cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE)==true }
                    cm.setTorchMode(id,!torch); torch=!torch; t.on=torch; t.invalidate()
                } catch(_:Exception) {}
            },
            tile("Location",Settings.Secure.getInt(cr,"location_mode",0)!=0) { open(Settings.ACTION_LOCATION_SOURCE_SETTINGS) })
        val now=Settings.System.getInt(cr,Settings.System.SCREEN_BRIGHTNESS,120)/255f
        add(Brightness(a,now.coerceIn(0f,1f)) { level ->
            if(Settings.System.canWrite(a)) Settings.System.putInt(cr,Settings.System.SCREEN_BRIGHTNESS,(level*255).toInt().coerceAtLeast(5))
            else {
                dismiss()
                try { a.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:"+a.packageName))) } catch(_:Exception) {}
            }
        },dp(80))
        val prefs=a.getSharedPreferences("shade_options", Context.MODE_PRIVATE)
        val showNotifications=prefs.getBoolean("show_notifications",false)
        add(card(text(if(showNotifications) "Hide notification cards" else "Show notification cards")).apply {
            setOnClickListener {
                prefs.edit().putBoolean("show_notifications",!showNotifications).apply()
                dismiss()
                show(a)
            }
        })
        if(showNotifications) {
            val service=ShadeService.live
            if(service==null) add(card(text("Enable notification access in Settings")).apply {
                setOnClickListener { open(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
            })
            else {
                val items=try { service.activeNotifications.toList() } catch(_:Exception) { emptyList() }
                add(text(if(items.isEmpty()) "No notifications" else "Notifications",16f))
                items.sortedByDescending { it.postTime }.forEach { n ->
                    val extras=n.notification.extras
                    val title=extras.getCharSequence("android.title") ?: return@forEach
                    val body=extras.getCharSequence("android.text") ?: ""
                    add(card(text("$title\n$body")).apply { setOnClickListener { try { n.notification.contentIntent?.send(); dismiss() } catch(_:Exception) {} } })
                }
                if(items.isNotEmpty()) add(card(text("Clear all")).apply {
                    setTextColor(SHADE_CYAN); gravity=android.view.Gravity.CENTER
                    setOnClickListener { service.cancelAllNotifications(); dismiss() }
                })
            }
        }
        add(text("Close").apply { setTextColor(SHADE_CYAN); gravity=android.view.Gravity.CENTER; setPadding(0,dp(12),0,dp(12)); setOnClickListener { dismiss() } })
        dialog=Dialog(a,android.R.style.Theme_DeviceDefault_NoActionBar).apply {
            setContentView(ScrollView(a).apply { setBackgroundColor(Color.argb(242,4,7,14)); addView(list) })
            window?.setBackgroundDrawableResource(android.R.color.transparent)
            setOnDismissListener { dialog=null }
            show(); window?.setLayout(-1,-1)
        }
        for(i in 0 until list.childCount) {
            val v=list.getChildAt(i); v.alpha=0f; v.translationY=-dp(50).toFloat()
            v.animate().alpha(1f).translationY(0f).setStartDelay(i*45L).setDuration(360)
                .setInterpolator(android.view.animation.OvershootInterpolator()).start()
        }
    }
}
