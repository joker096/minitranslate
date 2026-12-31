package app.minitranslate.dict

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** Словарь из каталога загрузок: адрес, контрольная сумма SHA-256 архива и описание. */
data class DictPackage(
    val id: String,
    val title: String,
    val license: String,
    val url: String,
    val sha256: String,
    /** Размер архива, байт (для проверки места и прогресса). */
    val archiveBytes: Long,
)

object DictCatalog {
    /** Wiktionary English (толкования на английском). Релиз tinyrack-net/dictionary v2026.12.21.18. */
    val wiktionaryEn = DictPackage(
        id = "wiktionary-en",
        title = "Wiktionary: английский",
        license = "CC BY-SA 4.0 / GFDL",
        url = "https://github.com/tinyrack-net/dictionary/releases/download/v2026.12.21.18/wiktionary-en-stardict.zip",
        sha256 = "195cd8f82ec3ff32994ee8f47946056e02619eae339aeb122e9d6c5bf791abdd",
        archiveBytes = 198_255_605L,
    )

    val all: List<DictPackage> = listOf(wiktionaryEn)
}

/**
 * Установка словаря: поток архива → распаковка нужных файлов → проверка SHA-256 по всему потоку.
 * Архив на диск не сохраняется, поэтому места нужно примерно как на распакованный словарь.
 * При несовпадении контрольной суммы все файлы удаляются.
 */
object DictInstaller {
    /** Файлы, которые нужны для работы словаря. Остальное в архиве (README, syn) пропускается. */
    private val wanted = listOf(".ifo", ".idx", ".dict.dz", ".dict")
    private const val MAX_EXTRACTED_BYTES = 600L * 1024 * 1024

    fun install(
        pkg: DictPackage,
        root: File,
        openStream: (String) -> InputStream = ::openHttps,
        shouldStop: () -> Boolean = { false },
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> },
    ): File {
        val tmp = File(root, "${pkg.id}.part").apply { deleteRecursively(); mkdirs() }
        val target = File(root, pkg.id)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var extracted = 0L
            openStream(pkg.url).use { network ->
                val counted = CountingInputStream(network) { onProgress(it, pkg.archiveBytes) }
                val digested = DigestInputStream(counted, digest)
                ZipInputStream(digested).use { zip ->
                    while (true) {
                        if (shouldStop()) throw IOException("Установка отменена")
                        val entry = zip.nextEntry ?: break
                        if (entry.isDirectory) continue
                        val name = File(entry.name).name
                        if (wanted.none { name.endsWith(it) }) continue
                        val out = File(tmp, name)
                        out.outputStream().use { fos ->
                            val buf = ByteArray(1 shl 16)
                            while (true) {
                                val n = zip.read(buf)
                                if (n < 0) break
                                extracted += n
                                if (extracted > MAX_EXTRACTED_BYTES) throw IOException("Архив распаковывается слишком большим")
                                fos.write(buf, 0, n)
                            }
                        }
                    }
                    // Дочитываем хвост архива, чтобы контрольная сумма покрывала весь файл.
                    val rest = ByteArray(1 shl 16)
                    while (digested.read(rest) >= 0) {
                        if (shouldStop()) throw IOException("Установка отменена")
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actual.equals(pkg.sha256, ignoreCase = true)) throw IOException("Контрольная сумма не совпала")

            // Проверяем, что словарь открывается, до замены рабочей копии.
            StarDict.open(tmp).close()

            target.deleteRecursively()
            if (!tmp.renameTo(target)) throw IOException("Не удалось переместить словарь")
            return target
        } catch (e: Exception) {
            tmp.deleteRecursively()
            throw e
        }
    }

    fun remove(pkg: DictPackage, root: File) {
        File(root, pkg.id).deleteRecursively()
        File(root, "${pkg.id}.part").deleteRecursively()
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
