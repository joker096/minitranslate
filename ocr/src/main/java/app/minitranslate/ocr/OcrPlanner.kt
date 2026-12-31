package app.minitranslate.ocr

/**
 * Какие пакеты распознавания применить к фото. Чистая логика, без Android: тестируется на JVM.
 */
object OcrPlanner {
    /**
     * [translationSource] — код языка перевода (`ru`, `auto`, …).
     * [installed] — коды Tesseract установленных пакетов (`rus`, `eng`, …).
     * [chosen] — явный выбор пользователя (код Tesseract) или null для автоматического режима.
     *
     * Явный выбор: только один язык, потому что смесь языков снижает точность.
     * Автоматически: язык перевода + английский (если установлен), либо все установленные пакеты при «Авто».
     */
    fun languages(translationSource: String, installed: Set<String>, chosen: String?): List<OcrLanguage> {
        if (chosen != null) {
            return listOfNotNull(OcrCatalog.byTess(chosen)?.takeIf { it.tessCode in installed })
        }
        val all = OcrCatalog.languages.filter { it.tessCode in installed }
        if (translationSource == AUTO_SOURCE) return all
        val preferred = OcrCatalog.forTranslation(translationSource)?.takeIf { it.tessCode in installed }
            ?: return all
        val english = OcrCatalog.byTess("eng")?.takeIf { it.tessCode in installed && it != preferred }
        return listOfNotNull(preferred, english)
    }

    /** Значение «определить язык автоматически» в приложении. */
    const val AUTO_SOURCE = "auto"
}
