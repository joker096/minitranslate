package app.minitranslate.engine

import java.util.Locale

/** Названия языков на русском и сопоставление кодов определителя с пакетами. */
object Langs {
    private val ru: Locale = Locale.forLanguageTag("ru")

    fun name(code: String): String {
        val raw = Locale.forLanguageTag(code).getDisplayName(ru)
        return if (raw.isBlank()) code else raw.replaceFirstChar { it.titlecase(ru) }
    }

    /**
     * Код fastText (176 языков) → код пакета Foxlet, либо null, если пакетов нет.
     * Для китайского предпочитаем упрощённое письмо.
     */
    fun matchPackage(detected: String, available: Collection<String>): String? {
        if (detected in available) return detected
        if (detected == "zh") return listOf("zh-Hans", "zh-Hant", "zh").firstOrNull { it in available }
        return available.firstOrNull { it.substringBefore('-').equals(detected, ignoreCase = true) }
    }
}
