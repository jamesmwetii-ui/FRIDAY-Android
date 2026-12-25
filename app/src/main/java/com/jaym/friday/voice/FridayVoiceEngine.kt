package com.jaym.friday.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import com.jaym.friday.core.FridayVoice
import java.util.Locale

class FridayVoiceEngine(context: Context) : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var ready = false
    private var currentVoice = FridayVoice.IRISH_DEFAULT

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (ready) {
            applyVoice(currentVoice)
        }
    }

    fun applyVoice(voice: FridayVoice) {
        currentVoice = voice
        val engine = tts ?: return
        when (voice) {
            FridayVoice.IRISH_DEFAULT -> {
                engine.language = Locale("en", "IE")
                engine.setPitch(1.05f)
                engine.setSpeechRate(1.02f)
            }
            FridayVoice.WARM_BRITISH -> {
                engine.language = Locale.UK
                engine.setPitch(0.98f)
                engine.setSpeechRate(0.96f)
            }
            FridayVoice.CRISP_AMERICAN -> {
                engine.language = Locale.US
                engine.setPitch(1.02f)
                engine.setSpeechRate(1.06f)
            }
            FridayVoice.CALM_ALTO -> {
                engine.language = Locale.UK
                engine.setPitch(0.88f)
                engine.setSpeechRate(0.92f)
            }
            FridayVoice.ENERGETIC -> {
                engine.language = Locale.US
                engine.setPitch(1.14f)
                engine.setSpeechRate(1.14f)
            }
        }
    }

    fun speak(text: String) {
        if (!ready || text.isBlank()) return
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "friday_${System.currentTimeMillis()}")
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
    }
}
