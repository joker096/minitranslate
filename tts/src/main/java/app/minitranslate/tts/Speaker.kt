package app.minitranslate.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Озвучка системным движком TTS: своих голосов в APK нет. */
class Speaker(context: Context) {
    @Volatile
    private var ready = false
    private val tts = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
    }

    /** false, если движок не готов или на устройстве нет голоса для языка. */
    fun speak(text: String, languageTag: String): Boolean {
        if (!ready) return false
        val result = tts.setLanguage(Locale.forLanguageTag(languageTag))
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) return false
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "translation")
        return true
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }
}
