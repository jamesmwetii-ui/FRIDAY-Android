package com.jaym.friday.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.util.Locale

class FridayCoreService : Service(), TextToSpeech.OnInitListener {

    private var windowManager: WindowManager? = null
    private var hudView: TextView? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speechRecognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var currentVoice = "IRISH_DEFAULT"
    private var currentBanter = "WITTY"
    private var isListening = false
    private var isDestroyed = false

    override fun onCreate() {
        super.onCreate()
        createChannel()
        windowManager = getSystemService(WindowManager::class.java)
        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            applyVoicePreset(currentVoice)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        currentVoice = intent?.getStringExtra("voice") ?: currentVoice
        currentBanter = intent?.getStringExtra("banter") ?: currentBanter
        if (ttsReady) applyVoicePreset(currentVoice)

        val notification = buildNotification("Listening · $currentVoice / $currentBanter")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val hasMic = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            val fgsType = if (hasMic) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
            startForeground(NOTIFICATION_ID, notification, fgsType)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        showOrUpdateHud("FRIDAY · $currentBanter")
        startHandsFreeListening()
        return START_STICKY
    }

    override fun onDestroy() {
        isDestroyed = true
        mainHandler.removeCallbacksAndMessages(null)
        speechRecognizer?.destroy()
        speechRecognizer = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        removeHud()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startHandsFreeListening() {
        if (isDestroyed) return
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic || !SpeechRecognizer.isRecognitionAvailable(this)) {
            showOrUpdateHud("FRIDAY · MIC OFF")
            return
        }

        mainHandler.post {
            if (isDestroyed || isListening) return@post
            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            isListening = true
                        }

                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {
                            isListening = false
                        }

                        override fun onError(error: Int) {
                            isListening = false
                            scheduleRestart(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1200L else 600L)
                        }

                        override fun onResults(results: Bundle?) {
                            isListening = false
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val heard = matches?.firstOrNull()?.lowercase(Locale.US).orEmpty()
                            if (heard.contains("friday")) {
                                handleCommand(heard)
                            }
                            scheduleRestart(500L)
                        }

                        override fun onPartialResults(partialResults: Bundle?) {}
                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }

            try {
                speechRecognizer?.startListening(intent)
            } catch (_: Exception) {
                isListening = false
                scheduleRestart(1000L)
            }
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (isDestroyed) return
        mainHandler.postDelayed({ startHandsFreeListening() }, delayMs)
    }

    private fun handleCommand(heard: String) {
        val reply = when {
            heard.contains("time") -> {
                val cal = java.util.Calendar.getInstance()
                val hour = cal.get(java.util.Calendar.HOUR)
                val min = cal.get(java.util.Calendar.MINUTE)
                val amPm = if (cal.get(java.util.Calendar.AM_PM) == java.util.Calendar.AM) "AM" else "PM"
                "It's $hour:${min.toString().padStart(2, '0')} $amPm."
            }
            heard.contains("status") -> "All systems nominal, boss."
            else -> when (currentBanter) {
                "ROAST" -> "You called? Try making it interesting this time."
                "OFF" -> "Yes, listening."
                else -> "At your service, boss."
            }
        }
        showOrUpdateHud("FRIDAY · SPEAKING")
        speak(reply)
        mainHandler.postDelayed({ showOrUpdateHud("FRIDAY · $currentBanter") }, 2500L)
    }

    private fun applyVoicePreset(preset: String) {
        val engine = tts ?: return
        when (preset) {
            "IRISH_DEFAULT" -> {
                engine.language = Locale("en", "IE")
                engine.setPitch(1.0f)
                engine.setSpeechRate(1.0f)
            }
            "WARM_BRITISH" -> {
                engine.language = Locale.UK
                engine.setPitch(0.95f)
                engine.setSpeechRate(0.95f)
            }
            "CRISP_AMERICAN" -> {
                engine.language = Locale.US
                engine.setPitch(1.05f)
                engine.setSpeechRate(1.05f)
            }
            "CALM_ALTO" -> {
                engine.language = Locale.US
                engine.setPitch(0.85f)
                engine.setSpeechRate(0.92f)
            }
            "ENERGETIC" -> {
                engine.language = Locale.US
                engine.setPitch(1.12f)
                engine.setSpeechRate(1.1f)
            }
        }
    }

    private fun speak(text: String) {
        if (!ttsReady) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "friday_reply")
    }

    private fun showOrUpdateHud(label: String) {
        if (!Settings.canDrawOverlays(this)) return
        val wm = windowManager ?: return

        val existing = hudView
        if (existing != null) {
            existing.text = label
            existing.contentDescription = "$currentVoice / $currentBanter"
            return
        }

        val pill = TextView(this).apply {
            text = label
            contentDescription = "$currentVoice / $currentBanter"
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(28, 14, 28, 14)
            background = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(Color.parseColor("#CC141824"))
                setStroke(2, Color.parseColor("#667C4DFF"))
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 36
            y = 180
        }

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0

        pill.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - downX).toInt()
                    params.y = startY + (event.rawY - downY).toInt()
                    wm.updateViewLayout(v, params)
                    true
                }
                else -> false
            }
        }

        wm.addView(pill, params)
        hudView = pill
    }

    private fun removeHud() {
        hudView?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {
            }
        }
        hudView = null
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "FRIDAY Service",
                NotificationManager.IMPORTANCE_LOW
            )
            manager?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("FRIDAY")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "friday_core_channel"
        const val NOTIFICATION_ID = 1001
    }
}
