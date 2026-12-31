package app.minitranslate.dict

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.io.IOException
import java.security.MessageDigest

class StarDictTest {
    private lateinit var dir: File

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("stardict").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    /** Пишет словарь: [entries] — пары слово → статья. Порядок в .idx: без учёта регистра ASCII. */
    private fun writeDict(
        entries: List<Pair<String, String>>,
        dictzip: Boolean,
        offsetBits: Int = 32,
        type: String = "m",
        chunkSize: Int = 58315,
    ) {
        val sorted = entries.sortedWith { a, b -> StarDictIndex.compareAsciiLower(a.first.toByteArray(), b.first.toByteArray()) }
        val body = ByteArrayOutputStream()
        val idx = ByteArrayOutputStream()
        for ((word, text) in sorted) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            val offset = body.size().toLong()
            body.write(bytes)
            idx.write(word.toByteArray(Charsets.UTF_8))
            idx.write(0)
            idx.write(if (offsetBits == 64) ByteBuffer.allocate(8).putLong(offset).array() else ByteBuffer.allocate(4).putInt(offset.toInt()).array())
            idx.write(ByteBuffer.allocate(4).putInt(bytes.size).array())
        }
        File(dir, "t.idx").writeBytes(idx.toByteArray())
        File(dir, "t.ifo").writeText(
            "StarDict's dict ifo file\nversion=3.0.0\nbookname=Test\nwordcount=${sorted.size}\n" +
                "sametypesequence=$type\n" + (if (offsetBits == 64) "idxoffsetbits=64\n" else ""),
        )
        if (dictzip) {
            File(dir, "t.dict.dz").writeBytes(gzipDictzip(body.toByteArray(), chunkSize))
        } else {
            File(dir, "t.dict").writeBytes(body.toByteArray())
        }
    }

    /** dictzip: gzip с полем RA, блоки независимы. */
    private fun gzipDictzip(data: ByteArray, chunk: Int): ByteArray {
        val blocks = data.toList().chunked(chunk).map { it.toByteArray() }
        val compressed = blocks.map { block ->
            val d = Deflater(Deflater.BEST_COMPRESSION, true)
            d.setInput(block)
            d.finish()
            val out = ByteArray(block.size * 2 + 64)
            val n = d.deflate(out)
            d.end()
            out.copyOf(n)
        }
        val ra = ByteArrayOutputStream()
        ra.write(byteArrayOf(0x52, 0x41)) // 'R','A'
        val subLen = 6 + 2 * compressed.size
        ra.write(le16(subLen))
        ra.write(le16(1)) // версия
        ra.write(le16(chunk))
        ra.write(le16(compressed.size))
        compressed.forEach { ra.write(le16(it.size)) }
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x1f, 0x8b.toByte(), 8, 0x04, 0, 0, 0, 0, 0, 255.toByte()))
        out.write(le16(ra.size()))
        out.write(ra.toByteArray())
        compressed.forEach { out.write(it) }
        out.write(ByteArray(4)) // CRC (не проверяется)
        out.write(ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(data.size).array())
        return out.toByteArray()
    }

    private fun le16(v: Int) = byteArrayOf((v and 0xff).toByte(), ((v shr 8) and 0xff).toByte())

    @Test
    fun plainDictExactAndCaseInsensitiveLookup() {
        writeDict(listOf("Apple" to "a fruit", "banana" to "a long fruit"), dictzip = false)
        StarDict.open(dir).use { d ->
            assertEquals(listOf("a fruit"), d.lookup("apple"))
            assertEquals(listOf("a fruit"), d.lookup("APPLE"))
            assertEquals(listOf("a long fruit"), d.lookup("  Banana "))
            assertTrue(d.lookup("cherry").isEmpty())
            assertTrue(d.lookup("   ").isEmpty())
        }
    }

    @Test
    fun duplicateKeysReturnAllDefinitions() {
        writeDict(listOf("run" to "to move fast", "Run" to "a race", "walk" to "to go slowly"), dictzip = false)
        StarDict.open(dir).use { d ->
            assertEquals(listOf("to move fast", "a race"), d.lookup("run"))
        }
    }

    @Test
    fun dictzipMultiChunkLookupsAcrossBlocks() {
        val entries = (1..300).map { i -> "word%03d".format(i) to "definition %d ".format(i).repeat(i % 7 + 1) }
        writeDict(entries, dictzip = true, chunkSize = 64)
        StarDict.open(dir).use { d ->
            for ((word, text) in entries) assertEquals("for $word", listOf(text.trim()), d.lookup(word).map { it.trim() })
        }
    }

    @Test
    fun sampledIndexFindsEveryWordAndNothingBetween() {
        val words = (1..1000).map { "w%04d".format(it * 2) }
        writeDict(words.map { it to "x$it" }, dictzip = false)
        StarDict.open(dir).use { d ->
            for (w in words) assertEquals("for $w", listOf("x$w"), d.lookup(w))
            assertTrue(d.lookup("w0001").isEmpty())
            assertTrue(d.lookup("zzzz").isEmpty())
            assertTrue(d.lookup("0").isEmpty())
        }
    }

    @Test
    fun sixtyFourBitOffsets() {
        writeDict(listOf("alpha" to "first", "beta" to "second"), dictzip = true, offsetBits = 64)
        StarDict.open(dir).use { d ->
            assertEquals(listOf("second"), d.lookup("beta"))
        }
    }

    @Test
    fun htmlArticleBecomesPlainText() {
        val html = "<ol><li>to <b>run</b> &amp; jump</li><li>a&nbsp;race &#39;fast&#39;</li></ol><script>x()</script>"
        writeDict(listOf("run" to html), dictzip = true, type = "h")
        StarDict.open(dir).use { d ->
            val text = d.lookup("run").single()
            assertEquals("• to run & jump\n• a race 'fast'", text)
        }
    }

    @Test
    fun rejectsWrongIfoMagic() {
        File(dir, "x.ifo").writeText("not a dict\n")
        try {
            StarDictInfo.parse(File(dir, "x.ifo").readText())
            fail("ожидалась ошибка")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("StarDict"))
        }
    }

    @Test
    fun missingBodyIsReported() {
        writeDict(listOf("a" to "b"), dictzip = false)
        File(dir, "t.dict").delete()
        try {
            StarDict.open(dir)
            fail("ожидалась ошибка")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains(".dict"))
        }
    }

    private fun zipOf(files: Map<String, ByteArray>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            for ((name, bytes) in files) {
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun archiveOfDict(): ByteArray {
        val files = dir.listFiles()!!.filter { it.name.startsWith("t.") }.associate { "wiktionary-en/" + it.name to it.readBytes() }
        return zipOf(files + ("wiktionary-en/README.txt" to "readme".toByteArray()))
    }

    @Test
    fun installerExtractsVerifiesAndOpens() {
        writeDict(listOf("Hello" to "greeting", "bye" to "farewell"), dictzip = true)
        val archive = archiveOfDict()
        val root = Files.createTempDirectory("dicts").toFile()
        try {
            val pkg = DictPackage("test-en", "Test", "CC0", "https://example.invalid/t.zip", sha256(archive), archive.size.toLong())
            val installed = DictInstaller.install(pkg, root, openStream = { ByteArrayInputStream(archive) })
            assertTrue(File(installed, "t.dict.dz").isFile)
            assertTrue(!File(installed, "README.txt").exists())
            StarDict.open(installed).use { assertEquals(listOf("greeting"), it.lookup("hello")) }
            assertTrue(!File(root, "test-en.part").exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun installerRejectsWrongChecksumAndKeepsNothing() {
        writeDict(listOf("a" to "b"), dictzip = false)
        val archive = archiveOfDict()
        val root = Files.createTempDirectory("dicts").toFile()
        try {
            val pkg = DictPackage("bad", "Bad", "CC0", "https://example.invalid/t.zip", "0".repeat(64), archive.size.toLong())
            try {
                DictInstaller.install(pkg, root, openStream = { ByteArrayInputStream(archive) })
                fail("ожидалась ошибка контрольной суммы")
            } catch (e: IOException) {
                assertTrue(e.message!!.contains("Контрольная"))
            }
            assertTrue(!File(root, "bad").exists())
            assertTrue(!File(root, "bad.part").exists())
        } finally {
            root.deleteRecursively()
        }
    }
}
