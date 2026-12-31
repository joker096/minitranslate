package app.minitranslate.dict

import java.io.Closeable
import java.io.File

/**
 * Офлайн-словарь StarDict. Открывается из каталога, в котором лежат `.ifo`, `.idx` и `.dict.dz` (или `.dict`).
 * Поиск точный, без учёта регистра ASCII. Результат — простой текст.
 */
class StarDict private constructor(
    val info: StarDictInfo,
    private val index: StarDictIndex,
    private val body: DictBody,
) : Closeable {

    /** Толкования слова. Пустой список, если слова нет. */
    fun lookup(word: String, limit: Int = MAX_DEFINITIONS): List<String> {
        val key = word.trim().toByteArray(Charsets.UTF_8).also { bytes ->
            for (i in bytes.indices) bytes[i] = StarDictIndex.lowerAscii(bytes[i]).toByte()
        }
        if (key.isEmpty()) return emptyList()
        return index.find(key, limit).map { entry ->
            // Размер из повреждённого .idx не должен превратиться в чтение сотен мегабайт в память.
            val raw = body.read(entry.offset, minOf(entry.size, MAX_ENTRY_BYTES)).toString(Charsets.UTF_8)
            val text = if (info.sameTypeSequence == "h") HtmlText.plain(raw) else raw.trim()
            text.take(MAX_DEFINITION_CHARS)
        }
    }

    override fun close() {
        index.close()
        body.close()
    }

    companion object {
        const val MAX_DEFINITIONS = 10
        const val MAX_DEFINITION_CHARS = 4000
        const val MAX_ENTRY_BYTES = 1 shl 20

        /** Открывает словарь из каталога. Бросает исключение, если файлы не найдены или повреждены. */
        fun open(dir: File): StarDict {
            val ifo = dir.listFiles { f -> f.name.endsWith(".ifo") }?.singleOrNull()
                ?: throw IllegalStateException("В каталоге нет одного .ifo: ${dir.name}")
            val base = ifo.name.removeSuffix(".ifo")
            val info = StarDictInfo.parse(ifo.readText(Charsets.UTF_8))
            val idx = File(dir, "$base.idx")
            require(idx.isFile) { "Нет $base.idx" }
            val dz = File(dir, "$base.dict.dz")
            val plain = File(dir, "$base.dict")
            val body: DictBody = when {
                dz.isFile -> DictZipBody(dz)
                plain.isFile -> PlainDictBody(plain)
                else -> throw IllegalStateException("Нет $base.dict.dz или $base.dict")
            }
            val index = StarDictIndex(idx, info.offsetBits / 8)
            return StarDict(info, index, body)
        }
    }
}
