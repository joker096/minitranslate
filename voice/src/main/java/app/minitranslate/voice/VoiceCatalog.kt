package app.minitranslate.voice

/**
 * Языковая модель Vosk (small, Apache-2.0). [sha256] — контрольная сумма архива с alphacephei.com,
 * снятая при подготовке каталога (доверие при первом получении: официальных хэшей сайт не публикует).
 * [archiveBytes] — размер скачивания, [installedBytes] — размер распакованной модели на диске.
 */
data class VoiceModel(
    val lang: String,
    val dirName: String,
    val title: String,
    val url: String,
    val sha256: String,
    val archiveBytes: Long,
    val installedBytes: Long,
)

object VoiceCatalog {
    private const val BASE = "https://alphacephei.com/vosk/models"

    val models: List<VoiceModel> = listOf(
        VoiceModel("ru", "vosk-model-small-ru-0.22", "Русский", "$BASE/vosk-model-small-ru-0.22.zip",
            "961d5ff98a17f4aa6de69864d0aa71fa5bac682301d2b5d17a3f24c5c99a46d4", 46_236_750L, 91_289_240L),
        VoiceModel("en", "vosk-model-small-en-us-0.15", "English (US)", "$BASE/vosk-model-small-en-us-0.15.zip",
            "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498", 41_205_931L, 70_898_967L),
        VoiceModel("de", "vosk-model-small-de-0.15", "Deutsch", "$BASE/vosk-model-small-de-0.15.zip",
            "b7e53c90b1f0a38456f4cd62b366ecd58803cd97cd42b06438e2c131713d5e43", 46_499_967L, 95_621_761L),
        VoiceModel("it", "vosk-model-small-it-0.22", "Italiano", "$BASE/vosk-model-small-it-0.22.zip",
            "9ec65e75861d1c6c2e457cccd932705340dcdf233f5b239f00733b4de0bf3267", 49_665_141L, 91_299_150L),
        VoiceModel("fr", "vosk-model-small-fr-0.22", "Français", "$BASE/vosk-model-small-fr-0.22.zip",
            "cabf6180e177eb9b3a9a9d43a437bd5e549f3a7d09525e5d69a3fed787be12ad", 42_233_323L, 68_483_807L),
        VoiceModel("zh", "vosk-model-small-cn-0.22", "中文（普通话）", "$BASE/vosk-model-small-cn-0.22.zip",
            "3af8b0e7e0f835ae9d414ce5df580237a3cfb08d586c9fbbb0f7ff29ad5b14ba", 43_898_754L, 68_292_271L),
    )

    fun forLang(lang: String): VoiceModel? = models.firstOrNull { it.lang == lang }
}
