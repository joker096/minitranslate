package app.minitranslate.dict

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.Inflater

/** Произвольный доступ к телу словаря (`.dict` или `.dict.dz`). */
interface DictBody : Closeable {
    fun read(offset: Long, length: Int): ByteArray
}

/** Несжатый `.dict`. */
class PlainDictBody(file: File) : DictBody {
    private val raf = RandomAccessFile(file, "r")

    @Synchronized
    override fun read(offset: Long, length: Int): ByteArray {
        val out = ByteArray(length)
        raf.seek(offset)
        raf.readFully(out)
        return out
    }

    @Synchronized
    override fun close() = raf.close()
}

/**
 * `.dict.dz` (dictzip): gzip-файл из независимых deflate-блоков фиксированного размера.
 * Смещения блоков лежат в поле `RA` заголовка gzip. Декодируется только нужный блок, один блок кэшируется.
 */
class DictZipBody(file: File) : DictBody {
    private val raf = RandomAccessFile(file, "r")
    private val chunkLength: Int
    private val chunkOffset: LongArray
    private val chunkSize: IntArray
    private val uncompressedSize: Long
    private var cachedIndex = -1
    private var cached = ByteArray(0)

    init {
        val head = ByteArray(10)
        raf.readFully(head)
        require(head[0] == 0x1f.toByte() && head[1] == 0x8b.toByte() && head[2] == 8.toByte()) { "Не gzip/dictzip" }
        val flags = head[3].toInt()
        require(flags and 0x04 != 0) { "В dictzip нет поля RA" }
        val xlen = readU16LE()
        val extra = ByteArray(xlen)
        raf.readFully(extra)

        var foundLength = -1
        var foundSizes = IntArray(0)
        var p = 0
        while (p + 4 <= xlen) {
            val id1 = extra[p].toInt().toChar()
            val id2 = extra[p + 1].toInt().toChar()
            val len = u16(extra, p + 2)
            if (id1 == 'R' && id2 == 'A') {
                val version = u16(extra, p + 4)
                require(version == 1) { "Неподдерживаемая версия dictzip: $version" }
                val chunkLen = u16(extra, p + 6)
                val count = u16(extra, p + 8)
                val sizes = IntArray(count) { u16(extra, p + 10 + 2 * it) }
                foundLength = chunkLen
                foundSizes = sizes
            }
            p += 4 + len
        }
        require(foundLength > 0 && foundSizes.isNotEmpty()) { "В dictzip нет блоков RA" }
        chunkLength = foundLength
        chunkSize = foundSizes
        val sizes = foundSizes

        if (flags and 0x08 != 0) skipZeroTerminated()
        if (flags and 0x10 != 0) skipZeroTerminated()
        if (flags and 0x02 != 0) raf.skipBytes(2)

        val dataStart = raf.filePointer
        chunkOffset = LongArray(sizes.size)
        var acc = dataStart
        for (i in sizes.indices) {
            chunkOffset[i] = acc
            acc += sizes[i]
        }
        raf.seek(raf.length() - 4)
        uncompressedSize = readU32LE()
    }

    private fun readU16LE(): Int {
        val b = ByteArray(2)
        raf.readFully(b)
        return u16(b, 0)
    }

    private fun readU32LE(): Long {
        val b = ByteArray(4)
        raf.readFully(b)
        return (b[0].toLong() and 0xff) or ((b[1].toLong() and 0xff) shl 8) or
            ((b[2].toLong() and 0xff) shl 16) or ((b[3].toLong() and 0xff) shl 24)
    }

    private fun skipZeroTerminated() {
        while (raf.read() > 0) Unit
    }

    @Synchronized
    override fun read(offset: Long, length: Int): ByteArray {
        val out = ByteArray(length)
        var done = 0
        var pos = offset
        while (done < length) {
            val index = (pos / chunkLength).toInt()
            val chunk = chunk(index)
            val inChunk = (pos % chunkLength).toInt()
            val n = minOf(length - done, chunk.size - inChunk)
            require(n > 0) { "Чтение за пределами словаря" }
            System.arraycopy(chunk, inChunk, out, done, n)
            done += n
            pos += n
        }
        return out
    }

    private fun chunk(index: Int): ByteArray {
        require(index in chunkSize.indices) { "Блок вне словаря" }
        if (index == cachedIndex) return cached
        val compressed = ByteArray(chunkSize[index])
        raf.seek(chunkOffset[index])
        raf.readFully(compressed)
        val expected = minOf(chunkLength.toLong(), uncompressedSize - index.toLong() * chunkLength).toInt()
        val result = ByteArray(expected)
        val inflater = Inflater(true)
        try {
            // Для raw-deflate у zlib нужен один дополнительный байт на входе.
            inflater.setInput(compressed + byteArrayOf(0))
            var n = 0
            while (n < expected && !inflater.finished()) {
                val r = inflater.inflate(result, n, expected - n)
                if (r == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                n += r
            }
            require(n == expected) { "Повреждённый блок dictzip $index" }
        } finally {
            inflater.end()
        }
        cachedIndex = index
        cached = result
        return result
    }

    @Synchronized
    override fun close() = raf.close()

    /** Размер распакованного тела (для проверок). */
    val size: Long get() = uncompressedSize
}

private fun u16(b: ByteArray, at: Int): Int = (b[at].toInt() and 0xff) or ((b[at + 1].toInt() and 0xff) shl 8)
