package com.assistingmikey.assistant

import android.app.*
import android.content.Intent
import android.os.*
import android.speech.*
import android.content.pm.PackageManager
import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter

class WakeService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var armed = false
    private var running = false
    private val reset = Runnable { armed = false }
    private val restart = Runnable { startRecognition() }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") { stopSelf(); return START_NOT_STICKY }
        if (running) return START_NOT_STICKY
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopSelf(); return START_NOT_STICKY
        }
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel("neelm_listen", "Neelm listening", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 1, Intent(this, WakeService::class.java).setAction("STOP"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "neelm_listen") else Notification.Builder(this)
        val notification = builder.setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Neelm is listening")
            .setContentText("Say Neelm to activate. Tap Stop to end listening.")
            .setContentIntent(open).setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stop).build()
        startForeground(42, notification)
        running = true
        startRecognition()
        return START_NOT_STICKY
    }
    private fun startRecognition() {
        if (!running) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { stopSelf(); return }
        try {
            recognizer?.destroy()
            val r = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer = r
            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onError(error: Int) { schedule() }
                override fun onResults(results: Bundle?) {
                    val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val phrase = words?.firstOrNull()?.trim().orEmpty()
                    val wake = Regex("\\b(neelm|neelam|neel)\\b", RegexOption.IGNORE_CASE).find(phrase)
                    if (wake != null) {
                        sendBroadcast(Intent("com.assistingmikey.assistant.WAKE").setPackage(packageName))
                        armed = true
                        handler.removeCallbacks(reset)
                        handler.postDelayed(reset, 10000)
                        val rest = phrase.substring(wake.range.last + 1).trim(' ', ',', '.', '?', '!')
                        if (rest.isNotEmpty()) command(rest)
                    } else if (armed && phrase.isNotEmpty()) command(phrase)
                    schedule()
                }
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            r.startListening(intent)
        } catch (_: Exception) { schedule() }
    }
    private fun command(text: String) {
        armed = false
        handler.removeCallbacks(reset)
        sendBroadcast(Intent("com.assistingmikey.assistant.COMMAND").setPackage(packageName).putExtra("text", text))
    }
    private fun schedule() {
        if (running) { handler.removeCallbacks(restart); handler.postDelayed(restart, 700) }
    }
    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        stopForeground(true)
        super.onDestroy()
    }
}
