package app.minitranslate.lid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * Сверка с официальным fastText: `lid_expected.tsv` сгенерирован `tools/make_lid_vectors.py`.
 * Запуск из каталога модуля (Gradle делает это по умолчанию): `./gradlew :lid:testDebugUnitTest`.
 */
class FastTextLidTest {
    private val model by lazy { FastTextLid.load(File("src/main/assets/lid.176.ftz").readBytes()) }

    @Test
    fun matchesOfficialFastTextOutput() {
        val lines = javaClass.classLoader!!.getResourceAsStream("lid_expected.tsv")!!
            .bufferedReader(Charsets.UTF_8)
            .readLines()
            .filter { it.isNotBlank() }
        assertTrue("нет тестовых строк", lines.isNotEmpty())

        for (line in lines) {
            val cells = line.split("\t")
            val text = cells[0]
            val expected = cells.drop(1).map { it.substringBefore(':') to it.substringAfter(':').toDouble() }
            val got = model.predict(text, k = expected.size)

            assertEquals("самый вероятный язык для '$text'", expected.first().first, got.first().code)
            expected.forEachIndexed { i, (_, p) ->
                assertTrue(
                    "вероятность #$i для '$text': ${got[i].prob} vs $p",
                    abs(got[i].prob - p) < 1e-4,
                )
            }
        }
    }

    @Test
    fun emptyTextHasNoLanguage() {
        assertEquals(null, model.detectTop("   "))
    }
}
