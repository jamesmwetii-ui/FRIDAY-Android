package com.jaym.friday.service

import android.Manifest
import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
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
import android.view.animation.LinearInterpolator
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.net.URLEncoder
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

class FridayCoreService : Service(), TextToSpeech.OnInitListener {

    private var windowManager: WindowManager? = null
    private var hudView: FridayHudView? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speechRecognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var currentVoice = "IRISH_DEFAULT"
    private var currentBanter = "WITTY"
    private var isListening = false
    private var isDestroyed = false
    private var commandWindowDeadlineMs = 0L

    private val appAliases = mapOf(
        "chrome" to "com.android.chrome",
        "youtube" to "com.google.android.youtube",
        "gmail" to "com.google.android.gm",
        "maps" to "com.google.android.apps.maps",
        "whatsapp" to "com.whatsapp",
        "instagram" to "com.instagram.android",
        "tiktok" to "com.zhiliaoapp.musically",
        "camera" to "com.android.camera",
        "files" to "com.android.documentsui"
    )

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

        showOrUpdateHud(HudState.IDLE)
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

    private fun isInCommandWindow(): Boolean = System.currentTimeMillis() < commandWindowDeadlineMs

    private fun openCommandWindow(greeting: String? = null) {
        commandWindowDeadlineMs = System.currentTimeMillis() + 30_000L
        showOrUpdateHud(HudState.ACTIVE)
        greeting?.let { speak(it) }
    }

    private fun startHandsFreeListening() {
        if (isDestroyed) return
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic || !SpeechRecognizer.isRecognitionAvailable(this)) {
            showOrUpdateHud(HudState.MIC_OFF)
            return
        }

        mainHandler.post {
            if (isDestroyed || isListening) return@post
            if (!isInCommandWindow()) {
                showOrUpdateHud(HudState.IDLE)
            }

            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            isListening = true
                        }

                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {
                            hudView?.setAudioLevel(rmsdB)
                        }
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {
                            isListening = false
                            hudView?.setAudioLevel(0f)
                        }

                        override fun onError(error: Int) {
                            isListening = false
                            hudView?.setAudioLevel(0f)
                            val delay = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1200L else 600L
                            scheduleRestart(delay)
                        }

                        override fun onResults(results: Bundle?) {
                            isListening = false
                            hudView?.setAudioLevel(0f)
                            val heard = results
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                                ?.trim()
                                .orEmpty()

                            if (heard.isNotEmpty()) {
                                routeUtterance(heard)
                            }
                            scheduleRestart(350L)
                        }

                        override fun onPartialResults(partialResults: Bundle?) {}
                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }
            }

            val recognizerIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }

            try {
                speechRecognizer?.startListening(recognizerIntent)
            } catch (_: Exception) {
                isListening = false
                scheduleRestart(1000L)
            }
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (isDestroyed) return
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({ startHandsFreeListening() }, delayMs)
    }

    private fun routeUtterance(raw: String) {
        val lower = raw.lowercase(Locale.US)
        val wokeNow = lower.contains("friday")

        if (wokeNow) {
            val afterWake = lower.substringAfter("friday").trim(' ', ',', '.', '?')
            if (afterWake.isEmpty()) {
                openCommandWindow(
                    when (currentBanter) {
                        "ROAST" -> "Yes, I'm awake. Make it quick."
                        "OFF" -> "Listening."
                        else -> "At your service, boss."
                    }
                )
                return
            }
            openCommandWindow()
            executeCommand(afterWake)
            return
        }

        if (isInCommandWindow()) {
            executeCommand(lower)
        }
    }

    private fun executeCommand(rawCmd: String) {
        val cmd = rawCmd
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (
            cmd.contains("unlock") ||
            cmd.contains("password") ||
            cmd.contains("passcode") ||
            cmd.contains("pin") ||
            cmd.contains("biometric")
        ) {
            speak("Negative. I won't unlock your device or handle passwords.")
            return
        }

        when {
            cmd.contains("stop listening") || cmd.contains("go to sleep") -> {
                commandWindowDeadlineMs = 0L
                showOrUpdateHud(HudState.IDLE)
                speak("Standing by.")
            }

            cmd.contains("hear") -> {
                speak(
                    when (currentBanter) {
                        "ROAST" -> "Loud and clear. Try not to mumble next time."
                        "OFF" -> "Yes, I can hear you."
                        else -> "Loud and clear, boss."
                    }
                )
            }

            cmd.contains("time") -> {
                val cal = Calendar.getInstance()
                val hour = cal.get(Calendar.HOUR).let { if (it == 0) 12 else it }
                val min = cal.get(Calendar.MINUTE).toString().padStart(2, '0')
                val amPm = if (cal.get(Calendar.AM_PM) == Calendar.AM) "AM" else "PM"
                speak("It's $hour:$min $amPm.")
            }

            cmd.contains("status") -> speak("All systems nominal, boss.")

            cmd == "settings" || cmd.startsWith("open settings") || cmd.startsWith("launch settings") -> {
                launchSystemIntent(Intent(Settings.ACTION_SETTINGS), "Opening settings.")
            }

            cmd.startsWith("open ") || cmd.startsWith("launch ") -> {
                val target = cmd.removePrefix("open ").removePrefix("launch ").trim()
                if (target.contains("setting")) {
                    launchSystemIntent(Intent(Settings.ACTION_SETTINGS), "Opening settings.")
                } else if (!launchAppByName(target)) {
                    speak("I couldn't find $target installed on this device.")
                }
            }

            cmd.startsWith("search ") || cmd.startsWith("look up ") || cmd.startsWith("google ") -> {
                val query = cmd
                    .removePrefix("search for ")
                    .removePrefix("search ")
                    .removePrefix("look up ")
                    .removePrefix("google ")
                    .trim()
                searchWeb(query.ifEmpty { cmd })
            }

            else -> {
                searchWeb(cmd)
            }
        }
    }

    private fun launchAppByName(spokenName: String): Boolean {
        val pm = packageManager

        appAliases.entries.firstOrNull { (name, _) ->
            spokenName == name || spokenName.contains(name)
        }?.let { (name, pkg) ->
            val aliasIntent = pm.getLaunchIntentForPackage(pkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (aliasIntent != null) {
                return try {
                    startActivity(aliasIntent)
                    speak("Opening $name.")
                    true
                } catch (_: Exception) {
                    false
                }
            }
        }

        val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launchIntent, 0)
        val match = apps.firstOrNull { info ->
            val label = info.loadLabel(pm)?.toString()?.lowercase(Locale.US).orEmpty()
            label == spokenName || label.contains(spokenName) || spokenName.contains(label)
        } ?: return false

        val intent = pm.getLaunchIntentForPackage(match.activityInfo.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return false

        return try {
            startActivity(intent)
            speak("Opening ${match.loadLabel(pm)}.")
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun launchSystemIntent(intent: Intent, spokenReply: String) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
            speak(spokenReply)
        } catch (_: Exception) {
            speak("Couldn't open that screen.")
        }
    }

    private fun searchWeb(query: String) {
        if (query.isBlank()) return
        val encoded = URLEncoder.encode(query, "UTF-8")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(intent)
            speak("Searching for $query.")
        } catch (_: Exception) {
            speak("Unable to open browser right now.")
        }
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
        showOrUpdateHud(HudState.SPEAKING)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "friday_reply")
        mainHandler.postDelayed({
            if (isInCommandWindow()) {
                showOrUpdateHud(HudState.ACTIVE)
            } else {
                showOrUpdateHud(HudState.IDLE)
            }
        }, 2500L)
    }

    private fun showOrUpdateHud(state: HudState) {
        if (!Settings.canDrawOverlays(this)) return
        val wm = windowManager ?: return

        val existing = hudView
        if (existing != null) {
            existing.setState(state)
            existing.contentDescription = "F.R.I.D.A.Y. $currentVoice / $currentBanter"
            return
        }

        val sizePx = (140 * resources.displayMetrics.density).toInt()
        val hud = FridayHudView(this).apply {
            setState(state)
            contentDescription = "F.R.I.D.A.Y. $currentVoice / $currentBanter"
        }

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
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

        hud.setOnTouchListener { v, event ->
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

        wm.addView(hud, params)
        hudView = hud
    }

    private fun removeHud() {
        hudView?.let { view ->
            view.stopAnimation()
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

    enum class HudState { IDLE, ACTIVE, SPEAKING, MIC_OFF }

    private class FridayHudView(context: Context) : View(context) {

        private var angle = 0f
        private var pulse = 0f
        private var audioBoost = 0f
        private var hudState = HudState.IDLE

        private val cyanBright = Color.parseColor("#55E6FF")
        private val cyanMid = Color.parseColor("#1AA3CC")
        private val cyanDim = Color.parseColor("#661A8FB3")
        private val amber = Color.parseColor("#FFC42E")
        private val redOff = Color.parseColor("#FF5252")

        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }

        private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#B004101A")
        }

        private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = cyanBright
        }

        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setShadowLayer(12f, 0f, 0f, cyanBright)
        }

        private val rect = RectF()

        private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 8000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                angle = it.animatedValue as Float
                pulse = (sin(Math.toRadians((angle * 4).toDouble())).toFloat() + 1f) * 0.5f
                invalidate()
            }
            start()
        }

        fun setState(state: HudState) {
            hudState = state
            animator.duration = when (state) {
                HudState.SPEAKING -> 2200L
                HudState.ACTIVE -> 3800L
                HudState.MIC_OFF -> 12000L
                HudState.IDLE -> 8000L
            }
            invalidate()
        }

        fun setAudioLevel(rmsDb: Float) {
            audioBoost = ((rmsDb.coerceIn(0f, 10f)) / 10f) * 6f
        }

        fun stopAnimation() {
            animator.cancel()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val maxR = minOf(cx, cy) - 10f
            val primaryColor = if (hudState == HudState.MIC_OFF) redOff else cyanBright
            val accentColor = when (hudState) {
                HudState.SPEAKING -> cyanBright
                HudState.ACTIVE -> amber
                HudState.MIC_OFF -> redOff
                HudState.IDLE -> amber
            }

            canvas.drawCircle(cx, cy, maxR * 0.62f, corePaint)

            val outerR = maxR * 0.94f + (audioBoost * 0.35f)
            rect.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
            ringPaint.color = primaryColor
            ringPaint.strokeWidth = 6f
            canvas.save()
            canvas.rotate(angle, cx, cy)
            canvas.drawArc(rect, 0f, 110f, false, ringPaint)
            canvas.drawArc(rect, 130f, 90f, false, ringPaint)
            canvas.drawArc(rect, 240f, 100f, false, ringPaint)
            canvas.restore()

            val bandR = maxR * 0.78f
            rect.set(cx - bandR, cy - bandR, cx + bandR, cy + bandR)
            ringPaint.color = cyanMid
            ringPaint.strokeWidth = 14f + (pulse * 3f)
            ringPaint.alpha = if (hudState == HudState.SPEAKING) 210 else 135
            canvas.save()
            canvas.rotate(-angle * 0.7f, cx, cy)
            canvas.drawArc(rect, 10f, 150f, false, ringPaint)
            canvas.drawArc(rect, 195f, 125f, false, ringPaint)
            canvas.restore()
            ringPaint.alpha = 255

            val amberR = maxR * 0.66f
            rect.set(cx - amberR, cy - amberR, cx + amberR, cy + amberR)
            ringPaint.color = accentColor
            ringPaint.strokeWidth = 5f
            canvas.save()
            canvas.rotate(angle * 1.4f, cx, cy)
            canvas.drawArc(rect, 150f, 75f, false, ringPaint)
            canvas.drawArc(rect, 315f, 25f, false, ringPaint)
            canvas.restore()

            tickPaint.color = primaryColor
            val tickInner = maxR * 0.82f
            val tickOuter = maxR * 0.90f
            canvas.save()
            canvas.rotate(-angle * 0.35f, cx, cy)
            for (i in 0 until 36) {
                val rad = Math.toRadians((i * 10).toDouble())
                val sx = cx + (cos(rad) * tickInner).toFloat()
                val sy = cy + (sin(rad) * tickInner).toFloat()
                val ex = cx + (cos(rad) * tickOuter).toFloat()
                val ey = cy + (sin(rad) * tickOuter).toFloat()
                tickPaint.alpha = if (i % 3 == 0) 230 else 110
                canvas.drawLine(sx, sy, ex, ey, tickPaint)
            }
            canvas.restore()

            ringPaint.color = cyanDim
            ringPaint.strokeWidth = 2.5f
            canvas.drawCircle(cx, cy, maxR * 0.56f, ringPaint)

            textPaint.setShadowLayer(12f, 0f, 0f, primaryColor)
            textPaint.textSize = maxR * 0.24f
            val textOffset = (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText("F.R.I.D.A.Y.", cx, cy - textOffset, textPaint)
        }
    }

    companion object {
        const val CHANNEL_ID = "friday_core_channel"
        const val NOTIFICATION_ID = 1001
    }
}
