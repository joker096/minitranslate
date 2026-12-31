package app.minitranslate.ocr

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/**
 * Языковые пакеты OCR: установка по запросу, проверка SHA-256, удаление.
 * [installed] — коды Tesseract (`rus`, `eng`, …) установленных пакетов.
 */
class OcrPackStore(context: Context) {
    private val tessdata = File(ocrRoot(context), "tessdata").apply { mkdirs() }

    private val _installed = MutableStateFlow(scan())
    val installed: StateFlow<Set<String>> = _installed.asStateFlow()

    /** Ход загрузки: код Tesseract → доля 0..1. */
    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progress: StateFlow<Map<String, Float>> = _progress.asStateFlow()

    private fun scan(): Set<String> =
        // Размер сверяем на старте (дёшево). Полный SHA-256 проверяется при установке.
        OcrCatalog.languages.filter { File(tessdata, it.fileName).let { f -> f.isFile && f.length() == it.sizeBytes } }
            .map { it.tessCode }
            .toSet()

    /** Скачивает пакет, проверяет SHA-256 и только потом переименовывает файл. Ошибка не оставляет частичного файла. */
    suspend fun install(lang: OcrLanguage) = withContext(Dispatchers.IO) {
        if (lang.tessCode in _installed.value) return@withContext
        val target = File(tessdata, lang.fileName)
        val part = File(tessdata, lang.fileName + ".part")
        _progress.value += (lang.tessCode to 0f)
        var connection: HttpsURLConnection? = null
        try {
            connection = (URL(lang.url).openConnection() as HttpsURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                requestMethod = "GET"
            }
            if (connection.responseCode != HttpsURLConnection.HTTP_OK) {
                throw IOException("сервер вернул HTTP ${connection.responseCode}")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            connection.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        done += n
                        _progress.value += (lang.tessCode to (done.toFloat() / lang.sizeBytes).coerceIn(0f, 1f))
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (hash != lang.sha256) throw IOException("контрольная сумма не совпала, пакет отброшен")
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) throw IOException("не удалось сохранить пакет")
        } catch (e: Exception) {
            part.delete()
            throw e
        } finally {
            connection?.disconnect()
            _progress.value -= lang.tessCode
            _installed.value = scan()
        }
    }

    suspend fun remove(lang: OcrLanguage) = withContext(Dispatchers.IO) {
        File(tessdata, lang.fileName).delete()
        _installed.value = scan()
    }
}
