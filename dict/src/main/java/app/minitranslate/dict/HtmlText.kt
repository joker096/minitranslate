package app.minitranslate.dict

/** Упрощённое превращение HTML-статьи в простой текст. Не полноценный парсер: для показа словарной статьи. */
object HtmlText {
    private val scripts = Regex("<(script|style)[^>]*>.*?</\\1\\s*>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val listItems = Regex("<li[^>]*>", RegexOption.IGNORE_CASE)
    private val lineBreaks = Regex("<br\\s*/?>|</(p|div|ul|ol|tr|h[1-6])\\s*>", RegexOption.IGNORE_CASE)
    private val tags = Regex("<[^>]+>")
    private val spaces = Regex("[ \\t\\u00a0]+")
    private val blankLines = Regex("\\n{3,}")
    private val numericEntity = Regex("&#(x?[0-9a-fA-F]+);")

    fun plain(html: String): String {
        var s = scripts.replace(html, "")
        s = listItems.replace(s, "\n• ")
        s = lineBreaks.replace(s, "\n")
        s = tags.replace(s, "")
        s = decodeEntities(s)
        val lines = s.lines().map { spaces.replace(it, " ").trim() }
        return blankLines.replace(lines.joinToString("\n"), "\n\n").trim()
    }

    private fun decodeEntities(s: String): String {
        val named = s
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
        return numericEntity.replace(named) { m ->
            val raw = m.groupValues[1]
            val code = if (raw.startsWith("x", ignoreCase = true)) raw.substring(1).toIntOrNull(16) else raw.toIntOrNull()
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else m.value
        }.replace("&amp;", "&")
    }
}
