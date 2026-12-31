package app.minitranslate.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Распознавание текста Tesseract 5. Всё выполняется на устройстве.
 * Экземпляр Tesseract кэшируется: загрузка языковых моделей занимает заметное время.
 */
object OcrEngine {
    /** Длинная сторона после уменьшения: достаточно для текста в фото, больше — только замедляет. */
    private const val MAX_SIDE = 2000

    private val lock = Mutex()
    private var api: TessBaseAPI? = null
    private var loadedKey: String? = null

    /** [langs] — установленные пакеты, не пустой список. Несколько языков объединяются через «+». */
    suspend fun recognize(context: Context, uri: Uri, langs: List<OcrLanguage>): String {
        val bitmap = withContext(Dispatchers.IO) { decode(context, uri) }
        try {
            return recognizeBitmap(context, bitmap, langs)
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Распознавание готового изображения (например, кадра с камеры). Bitmap не освобождается:
     * его владелец решает сам. Несколько вызовов выполняются по очереди: Tesseract не потокобезопасен.
     */
    suspend fun recognizeBitmap(context: Context, bitmap: Bitmap, langs: List<OcrLanguage>): String {
        require(langs.isNotEmpty()) { "не выбраны языки распознавания" }
        val root = ocrRoot(context)
        return lock.withLock {
            withContext(Dispatchers.IO) {
                val tess = ensureLoaded(root, langs.joinToString("+") { it.tessCode })
                tess.setImage(bitmap)
                tess.getUTF8Text().orEmpty().trim()
            }
        }
    }

    /** Освобождает нативную память. Вызывать, когда OCR больше не нужен. */
    suspend fun release() = lock.withLock {
        api?.recycle()
        api = null
        loadedKey = null
    }

    private fun ensureLoaded(root: File, key: String): TessBaseAPI {
        val current = api
        if (current != null && loadedKey == key) return current
        current?.recycle()
        api = null
        loadedKey = null
        val fresh = TessBaseAPI()
        if (!fresh.init(root.absolutePath, key)) {
            fresh.recycle()
            throw IllegalStateException("не удалось загрузить языковые данные: $key")
        }
        api = fresh
        loadedKey = key
        return fresh
    }

    /** Декодирование сразу в уменьшенном размере: полное фото не попадает в память. */
    private fun decode(context: Context, uri: Uri): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(w, h))
            if (scale < 1f) {
                decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            }
        }
}
