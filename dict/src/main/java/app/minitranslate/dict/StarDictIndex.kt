package app.minitranslate.dict

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.channels.Channels

/** Буферизованное чтение `.idx`: слово до нулевого байта и пропуск фиксированных полей. */
private class ChunkReader(private val input: InputStream) {
    private val buf = ByteArray(1 shl 16)
    private var pos = 0
    private var lim = 0

    private fun fill(): Boolean {
        val n = input.read(buf)
        lim = if (n < 0) 0 else n
        pos = 0
        return lim > 0
    }

    /** Следующее слово (без завершающего нуля) или null на конце файла. */
    fun readWordZ(): ByteArray? {
        var acc: ByteArrayOutputStream? = null
        while (true) {
            if (pos >= lim && !fill()) {
                if (acc == null) return null
                throw java.io.IOException("Обрыв .idx")
            }
            var i = pos
            while (i < lim && buf[i] != 0.toByte()) i++
            if (i < lim) {
                val tail = buf.copyOfRange(pos, i)
                pos = i + 1
                if (acc == null) return tail
                acc.write(tail)
                return acc.toByteArray()
            }
            if (acc == null) acc = ByteArrayOutputStream()
            acc.write(buf, pos, lim - pos)
            pos = lim
        }
    }

    fun skip(count: Int) {
        var left = count
        while (left > 0) {
            if (pos >= lim && !fill()) throw java.io.IOException("Обрыв .idx")
            val k = minOf(left, lim - pos)
            pos += k
            left -= k
        }
    }
}

/** Запись `.idx`: ключ и место статьи в теле словаря. */
class IndexEntry(val word: ByteArray, val offset: Long, val size: Int)

/**
 * Индекс `.idx` (отсортирован без учёта регистра ASCII). В памяти хранится только каждая
 * [STRIDE]-я запись; поиск — бинарный по этим выборкам, затем последовательное чтение блока с диска.
 */
class StarDictIndex(file: File, private val offsetBytes: Int) : Closeable {
    private val path = file
    private val sampleWords = ArrayList<ByteArray>()
    private val samplePositions = ArrayList<Long>()

    /** Число записей в `.idx`. */
    var entryCount: Int = 0
        private set

    init {
        require(offsetBytes == 4 || offsetBytes == 8)
        // Один проход по файлу блоками: посимвольное чтение через поток на 29 МБ заметно медленнее.
        FileInputStream(file).use { fis ->
            val reader = ChunkReader(fis)
            var position = 0L
            var n = 0
            while (true) {
                val word = reader.readWordZ() ?: break
                val start = position
                reader.skip(offsetBytes + 4)
                position += word.size + 1 + offsetBytes + 4
                if (n % STRIDE == 0) {
                    sampleWords.add(word)
                    samplePositions.add(start)
                }
                n++
            }
            entryCount = n
        }
    }

    /** Все записи с ключом, равным [key] без учёта регистра ASCII. [key] уже в нижнем регистре. */
    fun find(key: ByteArray, limit: Int): List<IndexEntry> {
        if (sampleWords.isEmpty()) return emptyList()
        // Первая выборка, которая >= key.
        var lo = 0
        var hi = sampleWords.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (compareAsciiLower(sampleWords[mid], key) < 0) lo = mid + 1 else hi = mid
        }
        // Все совпадения лежат не раньше блока перед найденной выборкой.
        val startBlock = maxOf(lo - 1, 0)
        val result = ArrayList<IndexEntry>()
        FileInputStream(path).use { fis ->
            fis.channel.position(samplePositions[startBlock])
            BufferedInputStream(Channels.newInputStream(fis.channel), 1 shl 14).use { input ->
                while (result.size < limit) {
                    val word = readWord(input) ?: break
                    val offset = readUnsigned(input, offsetBytes)
                    val size = readUnsigned(input, 4).toInt()
                    val cmp = compareAsciiLower(word, key)
                    if (cmp > 0) break
                    if (cmp == 0) result.add(IndexEntry(word, offset, size))
                }
            }
        }
        return result
    }

    override fun close() = Unit

    companion object {
        const val STRIDE = 64

        /** Сравнение байтов без учёта регистра ASCII; байты сравниваются как беззнаковые. */
        fun compareAsciiLower(a: ByteArray, b: ByteArray): Int {
            val n = minOf(a.size, b.size)
            for (i in 0 until n) {
                val x = lowerAscii(a[i])
                val y = lowerAscii(b[i])
                if (x != y) return x - y
            }
            return a.size - b.size
        }

        fun lowerAscii(byte: Byte): Int {
            val v = byte.toInt() and 0xff
            return if (v in 'A'.code..'Z'.code) v + 32 else v
        }

        private fun readWord(input: InputStream): ByteArray? {
            val out = ByteArrayOutputStream(32)
            while (true) {
                val b = input.read()
                if (b < 0) return if (out.size() == 0) null else throw java.io.IOException("Обрыв .idx")
                if (b == 0) break
                out.write(b)
            }
            return out.toByteArray()
        }

        private fun readUnsigned(input: InputStream, n: Int): Long {
            var v = 0L
            repeat(n) {
                val b = input.read()
                if (b < 0) throw java.io.IOException("Обрыв .idx")
                v = (v shl 8) or (b.toLong() and 0xff)
            }
            return v
        }

    }
}
