package app.minitranslate.dict

/** Разбор файла `.ifo` формата StarDict. */
class StarDictInfo private constructor(
    val bookName: String,
    val wordCount: Long,
    /** Тип всех статей: `h` — HTML, `m` — простой текст. */
    val sameTypeSequence: String,
    /** Размер смещения в `.idx`: 32 или 64 бита. */
    val offsetBits: Int,
) {
    companion object {
        private const val MAGIC = "StarDict's dict ifo file"

        fun parse(text: String): StarDictInfo {
            val lines = text.lines()
            require(lines.firstOrNull()?.trim() == MAGIC) { "Файл не похож на StarDict .ifo" }
            val values = HashMap<String, String>()
            for (line in lines.drop(1)) {
                val eq = line.indexOf('=')
                if (eq > 0) values[line.substring(0, eq).trim()] = line.substring(eq + 1).trim()
            }
            val bits = values["idxoffsetbits"]?.toIntOrNull() ?: 32
            require(bits == 32 || bits == 64) { "Неподдерживаемый idxoffsetbits=$bits" }
            val types = values["sametypesequence"].orEmpty()
            require(types.isNotEmpty()) { "Словарь без общего типа статей не поддерживается" }
            return StarDictInfo(
                bookName = values["bookname"].orEmpty(),
                wordCount = values["wordcount"]?.toLongOrNull() ?: 0L,
                sameTypeSequence = types.take(1),
                offsetBits = bits,
            )
        }
    }
}
