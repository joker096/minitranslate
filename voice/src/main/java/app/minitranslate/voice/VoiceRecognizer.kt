package app.minitranslate.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

/**
 * Распознавание речи с микрофона офлайн. Блокирующий цикл: вызывать из фонового потока.
 * Разрешение RECORD_AUDIO проверяет вызывающая сторона.
 */
object VoiceRecognizer {
    const val SAMPLE_RATE = 16_000

    /**
     * Читает микрофон, пока [isStopped] не вернёт true. [onText] получает текст по мере распознавания
     * (уже зафиксированные фразы + текущая частичная гипотеза). Возвращает итоговый текст.
     */
    @SuppressLint("MissingPermission")
    fun recognize(
        model: Model,
        isStopped: () -> Boolean,
        onText: (String) -> Unit,
        onReady: () -> Unit = {},
    ): String {
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        require(minBuffer > 0) { "Микрофон недоступен на этом устройстве" }
        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuffer * 2,
        )
        val recognizer = Recognizer(model, SAMPLE_RATE.toFloat())
        val committed = StringBuilder()
        try {
            check(record.state == AudioRecord.STATE_INITIALIZED) { "Не удалось открыть микрофон" }
            record.startRecording()
            onReady()
            val buffer = ByteArray(minBuffer)
            while (!isStopped()) {
                val n = record.read(buffer, 0, buffer.size)
                if (n < 0) break
                if (n == 0) continue
                if (recognizer.acceptWaveForm(buffer, n)) {
                    appendText(committed, textOf(recognizer.result, "text"))
                    onText(committed.toString())
                } else {
                    val partial = textOf(recognizer.partialResult, "partial")
                    onText(join(committed.toString(), partial))
                }
            }
            appendText(committed, textOf(recognizer.finalResult, "text"))
            return committed.toString()
        } finally {
            runCatching { record.stop() }
            record.release()
            recognizer.close()
        }
    }

    private fun join(a: String, b: String) = when {
        a.isEmpty() -> b
        b.isEmpty() -> a
        else -> "$a $b"
    }

    private fun appendText(sb: StringBuilder, text: String) {
        if (text.isEmpty()) return
        if (sb.isNotEmpty()) sb.append(' ')
        sb.append(text)
    }

    /** Поле JSON из ответа Vosk; при ошибке разбора возвращает пустую строку. */
    internal fun textOf(json: String?, key: String): String =
        runCatching { JSONObject(json ?: "").optString(key).trim() }.getOrDefault("")
}
