package app.minitranslate.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Текстовый экспорт истории. Файл НЕ зашифрован: приложение предупреждает об этом перед сохранением.
 * Чистая функция: тестируется на JVM.
 */
object HistoryExport {
    private val stamp = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
    private const val SEPARATOR = "\n\n----------------------------------------\n\n"

    /** От старых записей к новым. [label] превращает код языка в название (например, `ru` → «Русский»). */
    fun render(
        items: List<HistoryItem>,
        zone: ZoneId = ZoneId.systemDefault(),
        label: (String) -> String = { it },
    ): String {
        if (items.isEmpty()) return ""
        val body = items.sortedBy { it.time }.joinToString(SEPARATOR) { h ->
            buildString {
                append(stamp.format(Instant.ofEpochMilli(h.time).atZone(zone)))
                if (h.favorite) append("  ★ избранное")
                append('\n')
                append(label(h.source)).append(" → ").append(label(h.target)).append("\n\n")
                append(h.input).append("\n\n").append(h.output)
            }
        }
        return body + "\n"
    }
}
