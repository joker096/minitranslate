package app.minitranslate.voice

import org.vosk.Model
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Языковые модели на диске: установка, удаление и загрузка в память.
 * Архив не сохраняется: поток ZIP распаковывается сразу, SHA-256 считается по всему потоку.
 */
class VoiceModelStore(private val root: File) {
    private val lock = Mutex()
    private var loaded: Model? = null
    private var loadedDir: String? = null

    fun isInstalled(model: VoiceModel): Boolean = File(File(root, model.dirName), "am").isDirectory

    fun installedLangs(): Set<String> = VoiceCatalog.models.filter { isInstalled(it) }.map { it.lang }.toSet()

    suspend fun remove(model: VoiceModel) = lock.withLock {
        if (loadedDir == model.dirName) closeLoaded()
        File(root, model.dirName).deleteRecursively()
        File(root, "${model.dirName}.part").deleteRecursively()
    }

    /** Модель в памяти. Загрузка занимает заметное время, поэтому результат кэшируется до смены языка. */
    suspend fun open(model: VoiceModel): Model = lock.withLock {
        val dir = File(root, model.dirName)
        check(isInstalled(model)) { "Модель ${model.title} не установлена" }
        if (loadedDir == model.dirName && loaded != null) return@withLock loaded!!
        closeLoaded()
        Model(dir.absolutePath).also {
            loaded = it
            loadedDir = model.dirName
        }
    }

    /** Освобождает нативную память модели. */
    suspend fun release() = lock.withLock { closeLoaded() }

    private fun closeLoaded() {
        loaded?.close()
        loaded = null
        loadedDir = null
    }

    /**
     * Скачивает и распаковывает модель. [openStream] — источник архива (по умолчанию HTTPS).
     * [shouldStop] прерывает установку. При несовпадении SHA-256 ничего не остаётся на диске.
     */
    fun install(
        model: VoiceModel,
        openStream: (String) -> InputStream = ::openHttps,
        shouldStop: () -> Boolean = { false },
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> },
    ) {
        root.mkdirs()
        val tmp = File(root, "${model.dirName}.part").apply { deleteRecursively(); mkdirs() }
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            openStream(model.url).use { network ->
                val counted = CountingInputStream(network) { onProgress(it, model.archiveBytes) }
                val digested = DigestInputStream(counted, digest)
                ZipInputStream(digested).use { zip ->
                    while (true) {
                        if (shouldStop()) throw IOException("Установка отменена")
                        val entry = zip.nextEntry ?: break
                        val rel = safeRelativePath(entry.name, model.dirName) ?: continue
                        val out = File(tmp, rel)
                        if (entry.isDirectory) {
                            out.mkdirs()
                            continue
                        }
                        out.parentFile?.mkdirs()
                        out.outputStream().use { fos -> zip.copyTo(fos, 1 shl 16) }
                    }
                    // Дочитываем хвост архива, чтобы контрольная сумма покрывала весь файл.
                    val rest = ByteArray(1 shl 16)
                    while (digested.read(rest) >= 0) {
                        if (shouldStop()) throw IOException("Установка отменена")
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actual.equals(model.sha256, ignoreCase = true)) throw IOException("Контрольная сумма не совпала")
            check(File(tmp, "am").isDirectory) { "В архиве нет модели" }

            File(root, model.dirName).deleteRecursively()
            if (!tmp.renameTo(File(root, model.dirName))) throw IOException("Не удалось переместить модель")
        } catch (e: Exception) {
            tmp.deleteRecursively()
            throw e
        }
    }

    companion object {
        /**
         * Путь внутри архива относительно каталога модели. Для записей вне каталога модели,
         * абсолютных путей и попыток выйти через `..` возвращает null: такие записи пропускаются.
         */
        fun safeRelativePath(entryName: String, dirName: String): String? {
            val name = entryName.replace('\\', '/')
            if (name.startsWith("/") || name.split('/').any { it == ".." }) return null
            val prefix = "$dirName/"
            if (!name.startsWith(prefix)) return null
            val rel = name.removePrefix(prefix).trimEnd('/')
            return rel.ifEmpty { null }
        }

        private fun openHttps(url: String): InputStream {
            require(url.startsWith("https://")) { "Только https" }
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.instanceFollowRedirects = true
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                conn.disconnect()
                throw IOException("Сервер ответил ${conn.responseCode}")
            }
            return conn.inputStream
        }
    }
}

private class CountingInputStream(
    private val inner: InputStream,
    private val onBytes: (Long) -> Unit,
) : InputStream() {
    private var count = 0L

    override fun read(): Int {
        val b = inner.read()
        if (b >= 0) onBytes(++count)
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val n = inner.read(b, off, len)
        if (n > 0) {
            count += n
            onBytes(count)
        }
        return n
    }

    override fun close() = inner.close()
}
