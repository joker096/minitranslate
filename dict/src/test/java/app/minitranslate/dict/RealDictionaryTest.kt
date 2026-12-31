package app.minitranslate.dict

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Проверка на настоящем словаре (не входит в репозиторий, объём ~200 МБ).
 * Запуск: MT_DICT_DIR=/путь/к/каталогу/с/.ifo gradlew :dict:test. Без переменной тест пропускается.
 */
class RealDictionaryTest {
    @Test
    fun realWiktionaryLookups() {
        val path = System.getenv("MT_DICT_DIR")
        assumeTrue("MT_DICT_DIR не задан", !path.isNullOrBlank())
        val started = System.nanoTime()
        StarDict.open(File(path!!)).use { d ->
            val opened = (System.nanoTime() - started) / 1_000_000
            println("открыт за $opened мс, записей: ${d.info.wordCount}")
            val run = d.lookup("run")
            assertTrue("run: нет толкований", run.isNotEmpty())
            assertTrue("регистр не учитывается", d.lookup("RUN") == run)
            assertTrue("неизвестное слово", d.lookup("qqqxzzvv").isEmpty())
            println("run: " + run.first().take(300).replace("\n", " | "))
        }
    }
}
