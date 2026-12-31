package app.minitranslate.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class HistoryExportTest {
    private val utc = ZoneId.of("UTC")
    private val newer = HistoryItem(2, "en", "ru", "Hello", "Привет", favorite = true, time = 1_767_225_600_000L)
    private val older = HistoryItem(1, "de", "en", "Guten Tag", "Good day", favorite = false, time = 1_767_139_200_000L)

    @Test
    fun emptyHistoryGivesEmptyText() {
        assertEquals("", HistoryExport.render(emptyList(), utc))
    }

    @Test
    fun oldestFirstWithLabelsAndFavoriteMark() {
        val text = HistoryExport.render(listOf(newer, older), utc) { code -> "[$code]" }
        assertTrue(text.indexOf("Guten Tag") < text.indexOf("Hello"))
        assertTrue(text.contains("[de] → [en]"))
        assertTrue(text.contains("[en] → [ru]"))
        assertTrue(text.contains("★ избранное"))
        assertTrue(text.endsWith("\n"))
    }

    @Test
    fun timestampUsesGivenZone() {
        // 1767139200000 мс = 31.12.2025 00:00 UTC.
        val text = HistoryExport.render(listOf(older), utc)
        assertTrue(text.startsWith("31.12.2025 00:00\n"))
    }
}
