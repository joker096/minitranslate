package app.minitranslate.lid

import android.content.Context

/** Ленивая загрузка модели определения языка из assets (lid.176.ftz, ~0,9 МБ). */
object LanguageDetector {
    @Volatile
    private var model: FastTextLid? = null

    private fun load(context: Context): FastTextLid =
        model ?: synchronized(this) {
            model ?: FastTextLid.load(
                context.applicationContext.assets.open("lid.176.ftz").use { it.readBytes() },
            ).also { model = it }
        }

    /** Прогрев в фоне при старте, чтобы первый перевод не ждал загрузки модели. Не вызывать на главном потоке. */
    fun warmUp(context: Context) {
        load(context)
    }

    /** Самый вероятный язык (код fastText) или null для пустого текста. Не вызывать на главном потоке. */
    fun detect(context: Context, text: String): LangScore? = load(context).detectTop(text)
}
