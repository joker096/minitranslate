package app.minitranslate.engine

import android.content.Context
import io.github.yinvoker.foxlet.DownloadOptions
import io.github.yinvoker.foxlet.Foxlet
import io.github.yinvoker.foxlet.LanguagePair
import io.github.yinvoker.foxlet.ModelDescriptor
import io.github.yinvoker.foxlet.ModelRetention
import io.github.yinvoker.foxlet.ModelSource
import io.github.yinvoker.foxlet.NetworkOptions
import io.github.yinvoker.foxlet.TextFormat
import io.github.yinvoker.foxlet.Threading
import io.github.yinvoker.foxlet.VerificationMode
import io.github.yinvoker.foxlet.Workload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds

/** Строка списка пакетов: одно направление перевода. */
data class PackageRow(
    val descriptor: ModelDescriptor,
    val source: String,
    val target: String,
    val sizeBytes: Long,
    val installed: Boolean,
)

/** Нет прямого пакета и нет пары через английский. */
class MissingPackagesException(val source: String, val target: String) :
    Exception("Нет пакетов для $source → $target")

/**
 * Обёртка над Foxlet. SDK разрешает один активный клиент на процесс,
 * поэтому клиент создаётся один раз и используется всем приложением.
 */
object Engine {
    /** Английский — промежуточный язык для пар без прямого пакета. */
    const val PIVOT = "en"

    /** Ограничение входа: защищает память и время ответа (и от больших Intent-данных). */
    const val MAX_INPUT_CHARS = 5_000

    private val lock = Mutex()
    private var client: Foxlet? = null

    suspend fun client(context: Context): Foxlet = lock.withLock {
        client ?: Foxlet.create(context.applicationContext) {
            models {
                source = ModelSource.Mozilla
                networkOptions = NetworkOptions(readTimeout = 20.seconds)
                downloadOptions = DownloadOptions(maxRetries = 3, resume = true)
            }
            translation {
                threading = Threading.Auto(Workload.BATCH)
                // Модели выгружаются из памяти через минуту простоя.
                retention = ModelRetention.Idle(60.seconds)
            }
        }.also { client = it }
    }

    /** Все направления каталога. Проверки установленных пакетов идут параллельно. */
    suspend fun packages(context: Context): List<PackageRow> = withContext(Dispatchers.IO) {
        val foxlet = client(context)
        val descriptors = foxlet.models.listBundled()
        coroutineScope {
            descriptors.map { d ->
                async {
                    PackageRow(
                        descriptor = d,
                        source = d.pair.source,
                        target = d.pair.target,
                        sizeBytes = d.sizeBytes,
                        // Хеши проверяются при скачивании; при обновлении списка не пересчитываем их для всех 106 пар.
                        installed = foxlet.models.listInstalled(d.pair, VerificationMode.Skip).isNotEmpty(),
                    )
                }
            }.map { it.await() }
        }
    }

    /** Скачивание пакета. [onProgress] получает долю 0..1. */
    suspend fun install(context: Context, row: PackageRow, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val foxlet = client(context)
        foxlet.models.download(row.descriptor) { p ->
            if (p.totalBytes > 0) onProgress(p.downloadedBytes.toFloat() / p.totalBytes)
        }
    }

    suspend fun remove(context: Context, source: String, target: String) = withContext(Dispatchers.IO) {
        client(context).models.deleteAll(LanguagePair(source, target))
    }

    /**
     * Перевод: прямой пакет, либо два пакета через английский.
     * Абзацы (строки) передаются батчем: Foxlet обрабатывает их эффективнее, чем по одному.
     * Пустые строки сохраняются на своих местах.
     */
    suspend fun translate(context: Context, text: String, source: String, target: String): String {
        if (source == target) return text
        return withContext(Dispatchers.IO) {
            val foxlet = client(context)
            val lines = text.lines()
            val indices = lines.indices.filter { lines[it].isNotBlank() }
            if (indices.isEmpty()) return@withContext text
            val batch = indices.map { lines[it].trim() }

            val translated: List<String> = foxlet.models.findUsable(LanguagePair(source, target))?.let { direct ->
                foxlet.translator.translate(batch, direct, TextFormat.Plain)
            } ?: run {
                val first = if (source != PIVOT && target != PIVOT) foxlet.models.findUsable(LanguagePair(source, PIVOT)) else null
                val second = if (first != null) foxlet.models.findUsable(LanguagePair(PIVOT, target)) else null
                if (first == null || second == null) throw MissingPackagesException(source, target)
                foxlet.translator.translatePivot(batch, first, second, TextFormat.Plain)
            }

            val result = lines.toMutableList()
            indices.forEachIndexed { k, i -> result[i] = translated[k] }
            result.joinToString("\n")
        }
    }
}
