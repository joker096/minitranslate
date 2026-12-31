package app.minitranslate.ocr

import android.content.Context
import java.io.File

/** Коммит репозитория tessdata_fast, из которого взяты файлы. Закреплён, чтобы содержимое не менялось незаметно. */
private const val TESSDATA_COMMIT = "88169441a5a6de8aa40939d709b3db1ab4270774"
private const val TESSDATA_BASE = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/$TESSDATA_COMMIT"

/**
 * Языковой пакет распознавания.
 * [translationCode] — код направления Foxlet; null, если перевод с этого языка не поддерживается.
 */
data class OcrLanguage(
    val tessCode: String,
    val title: String,
    val translationCode: String?,
    val sizeBytes: Long,
    val sha256: String,
) {
    val fileName: String get() = "$tessCode.traineddata"
    val url: String get() = "$TESSDATA_BASE/$fileName"
}

object OcrCatalog {
    /** Порядок — по списку приоритетов: русский, английский, китайский, грузинский, немецкий, итальянский, французский. */
    val languages: List<OcrLanguage> = listOf(
        OcrLanguage("rus", "Русский", "ru", 3_861_738, "e16e5e036cce1d9ec2b00063cf8b54472625b9e14d893a169e2b0dedeb4df225"),
        OcrLanguage("eng", "Английский", "en", 4_113_088, "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2"),
        OcrLanguage("chi_sim", "Китайский (упрощённый)", "zh-Hans", 2_469_156, "a5fcb6f0db1e1d6d8522f39db4e848f05984669172e584e8d76b6b3141e1f730"),
        OcrLanguage("kat", "Грузинский", null, 2_524_769, "557abb6f1c68bc1b286f1bdd00bb6b82f85a427a91899807dab6c2f6c7986731"),
        OcrLanguage("deu", "Немецкий", "de", 1_525_436, "19d219bbb6672c869d20a9636c6816a81eb9a71796cb93ebe0cb1530e2cdb22d"),
        OcrLanguage("ita", "Итальянский", "it", 2_701_314, "b8f89e1e785118dac4d51ae042c029a64edb5c3ee42ef73027a6d412748d8827"),
        OcrLanguage("fra", "Французский", "fr", 1_130_365, "ced037562e8c80c13122dece28dd477d399af80911a28791a66a63ac1e3445ca"),
    )

    /** Пакет для языка перевода (например, «ru» → rus), либо null. */
    fun forTranslation(code: String): OcrLanguage? = languages.firstOrNull { it.translationCode == code }

    fun byTess(code: String): OcrLanguage? = languages.firstOrNull { it.tessCode == code }
}

/** Корень данных OCR. Tesseract ищет языковые файлы в подкаталоге `tessdata`. Хранится вне резервных копий. */
internal fun ocrRoot(context: Context): File = File(context.noBackupFilesDir, "ocr")
