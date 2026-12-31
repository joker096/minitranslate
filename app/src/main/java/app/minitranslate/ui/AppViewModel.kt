package app.minitranslate.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.StatFs
import androidx.core.content.IntentCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.minitranslate.data.HistoryItem
import app.minitranslate.dict.DictCatalog
import app.minitranslate.dict.DictInstaller
import app.minitranslate.dict.StarDict
import app.minitranslate.data.HistoryStore
import app.minitranslate.engine.Engine
import app.minitranslate.engine.Langs
import app.minitranslate.engine.MissingPackagesException
import app.minitranslate.dialog.Conversation
import app.minitranslate.dialog.Party
import app.minitranslate.engine.PackageRow
import app.minitranslate.lid.LanguageDetector
import app.minitranslate.ocr.OcrPlanner
import app.minitranslate.ocr.OcrEngine
import app.minitranslate.ocr.OcrLanguage
import app.minitranslate.ocr.OcrPackStore
import app.minitranslate.tts.Speaker
import app.minitranslate.voice.VoiceCatalog
import app.minitranslate.voice.VoiceModel
import app.minitranslate.voice.VoiceModelStore
import app.minitranslate.voice.VoiceRecognizer
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Значение «определить язык автоматически». */
const val AUTO = "auto"

/** Порог уверенности определителя; ниже — просим пользователя выбрать язык вручную. */
private const val LOW_CONFIDENCE = 0.5f

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val history = HistoryStore(app, viewModelScope)
    private val ocrPacks = OcrPackStore(app)
    /** Коды Tesseract установленных пакетов распознавания. */
    val ocrInstalled: StateFlow<Set<String>> = ocrPacks.installed
    val ocrProgress: StateFlow<Map<String, Float>> = ocrPacks.progress

    private val _ocrChoice = MutableStateFlow<String?>(null)
    /** Язык текста на фото, выбранный пользователем (код Tesseract). null — автоматически. */
    val ocrChoice: StateFlow<String?> = _ocrChoice.asStateFlow()

    private val _source = MutableStateFlow(AUTO)
    val source: StateFlow<String> = _source.asStateFlow()

    private val _target = MutableStateFlow(Locale.getDefault().language.ifBlank { "en" })
    val target: StateFlow<String> = _target.asStateFlow()

    val input = MutableStateFlow("")
    val output = MutableStateFlow("")
    val status = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    val detectedInfo = MutableStateFlow<String?>(null)

    /** Id записи истории текущего результата (для избранного). */
    val currentId = MutableStateFlow<Long?>(null)

    val packages = MutableStateFlow<List<PackageRow>>(emptyList())
    /** Идёт первичная или повторная загрузка списка пакетов (для пустого состояния на вкладке «Языки»). */
    val packagesLoading = MutableStateFlow(true)
    /** Текст ошибки последней загрузки списка пакетов; null — ошибки нет. */
    val packagesError = MutableStateFlow<String?>(null)
    /** Ход загрузки пакетов: ключ «en-ru» → доля 0..1. */
    val progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    /** Коды языков, для которых есть хотя бы одно направление в каталоге. */
    val languages = MutableStateFlow<List<String>>(emptyList())

    private val dialogLock = Mutex()
    /**
     * Режим диалога. Переводы идут по одному через общий движок (Mutex),
     * поэтому реплики не конкурируют за модели и порядок результатов сохраняется.
     */
    val conversation: Conversation = run {
        val device = Locale.getDefault().language.ifBlank { "en" }
        Conversation(
            first = device,
            second = if (device == "en") "ru" else "en",
            translate = { text, src, tgt -> dialogLock.withLock { Engine.translate(app, text, src, tgt) } },
        )
    }

    private var speaker: Speaker? = null
    /** Текущий перевод. Новый запрос отменяет старый, чтобы устаревший ответ не перезаписал результат. */
    private var translateJob: Job? = null

    init {
        refreshPackages()
        // Модель определения языка грузим заранее, в фоне.
        viewModelScope.launch(Dispatchers.IO) { LanguageDetector.warmUp(app) }
    }

    fun setSource(code: String) {
        _source.value = code
    }

    fun setTarget(code: String) {
        _target.value = code
    }

    fun swap() {
        if (source.value == AUTO) return
        val s = source.value
        _source.value = target.value
        _target.value = s
        val o = output.value
        if (o.isNotBlank()) {
            input.value = o
            output.value = ""
            currentId.value = null
        }
    }

    fun clearInput() {
        translateJob?.cancel()
        input.value = ""
        output.value = ""
        currentId.value = null
        status.value = null
        detectedInfo.value = null
    }

    fun restore(h: HistoryItem) {
        translateJob?.cancel()
        _source.value = h.source
        _target.value = h.target
        input.value = h.input
        output.value = h.output
        currentId.value = h.id
        status.value = null
        detectedInfo.value = null
    }

    fun toggleFavoriteCurrent() {
        currentId.value?.let { history.toggleFavorite(it) }
    }

    /** Перевод текущего текста. При «Авто» язык определяется локально моделью fastText. */
    fun translate() {
        val text = sanitize(input.value).trim()
        if (text.isEmpty()) return
        if (text.length > Engine.MAX_INPUT_CHARS) {
            status.value = "Текст длиннее ${Engine.MAX_INPUT_CHARS} символов. Переведите его частями."
            return
        }
        translateJob?.cancel()
        translateJob = viewModelScope.launch {
            busy.value = true
            status.value = null
            try {
                val src = resolveSource(text) ?: return@launch
                val tgt = target.value
                val out = Engine.translate(getApplication(), text, src, tgt)
                output.value = out
                currentId.value = history.add(src, tgt, text, out)
            } catch (e: CancellationException) {
                throw e
            } catch (e: MissingPackagesException) {
                status.value = "Нет пакетов: ${Langs.name(e.source)} → ${Langs.name(e.target)}. " +
                    "Скачайте их во вкладке «Языки» (нужны оба направления через английский, если прямого нет)."
            } catch (e: Exception) {
                status.value = "Ошибка перевода: ${e.message ?: e::class.java.simpleName}"
            } finally {
                busy.value = false
            }
        }
    }

    private suspend fun resolveSource(text: String): String? {
        if (source.value != AUTO) return source.value
        val top = withContext(Dispatchers.Default) { LanguageDetector.detect(getApplication(), text) }
        if (top == null) {
            status.value = "Не удалось определить язык текста."
            return null
        }
        val percent = (top.prob * 100).toInt()
        detectedInfo.value = "Определён язык: ${Langs.name(top.code)} ($percent%)" +
            if (top.prob < LOW_CONFIDENCE) " — низкая уверенность, выберите язык вручную" else ""
        val code = Langs.matchPackage(top.code, languages.value)
        if (code == null) {
            status.value = "Язык «${Langs.name(top.code)}» распознан, но переводов для него в каталоге нет."
        }
        return code
    }

    /** Текст с фото → поле ввода и перевод. */
    fun recognize(uri: Uri) {
        val langs = OcrPlanner.languages(source.value, ocrPacks.installed.value, _ocrChoice.value)
        if (langs.isEmpty()) {
            status.value = "Нет пакетов распознавания. Скачайте нужный язык во вкладке «Языки» (раздел «Распознавание текста»)."
            return
        }
        viewModelScope.launch {
            busy.value = true
            status.value = null
            val text = try {
                OcrEngine.recognize(getApplication(), uri, langs).trim()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status.value = "Не удалось распознать текст: ${e.message}"
                null
            } finally {
                busy.value = false
            }
            if (text.isNullOrBlank()) {
                if (status.value == null) status.value = "На изображении не найден текст."
            } else {
                input.value = text
                translate()
            }
        }
    }

    fun chooseOcrLanguage(tessCode: String?) {
        _ocrChoice.value = tessCode
    }

    fun installOcr(lang: OcrLanguage) {
        viewModelScope.launch {
            try {
                ocrPacks.install(lang)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status.value = "Не удалось скачать пакет «${lang.title}»: ${e.message}"
            }
        }
    }

    // ---- Словарь (Wiktionary, StarDict) ----

    private val dictPkg = DictCatalog.wiktionaryEn
    private val dictRoot = File(app.noBackupFilesDir, "dict")
    private val dictDir get() = File(dictRoot, dictPkg.id)
    private val _dictInstalled = MutableStateFlow(File(dictRoot, dictPkg.id).isDirectory)
    val dictInstalled: StateFlow<Boolean> = _dictInstalled.asStateFlow()
    private val _dictProgress = MutableStateFlow<Float?>(null)
    val dictProgress: StateFlow<Float?> = _dictProgress.asStateFlow()
    private val dictLock = Mutex()
    private var openDict: StarDict? = null
    private var dictJob: Job? = null

    /** Установка словаря в фоне. Архив не сохраняется на диск, нужно место примерно на распакованный словарь. */
    fun installDict() {
        if (dictJob?.isActive == true) return
        val free = runCatching { StatFs(dictRoot.apply { mkdirs() }.path).availableBytes }.getOrDefault(0L)
        val needed = dictPkg.archiveBytes + dictPkg.archiveBytes / 4
        if (free < needed) {
            status.value = "Недостаточно места: для словаря нужно около ${needed / 1_000_000} МБ свободно."
            return
        }
        dictJob = viewModelScope.launch {
            _dictProgress.value = 0f
            try {
                withContext(Dispatchers.IO) {
                    DictInstaller.install(
                        dictPkg,
                        dictRoot,
                        shouldStop = { dictJob?.isCancelled == true },
                        onProgress = { done, total -> _dictProgress.value = (done.toFloat() / total).coerceIn(0f, 1f) },
                    )
                }
                dictLock.withLock { openDict?.close(); openDict = null }
                _dictInstalled.value = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status.value = "Не удалось установить словарь: ${e.message}"
            } finally {
                _dictProgress.value = null
            }
        }
    }

    fun removeDict() {
        viewModelScope.launch {
            dictLock.withLock {
                openDict?.close()
                openDict = null
                withContext(Dispatchers.IO) { DictInstaller.remove(dictPkg, dictRoot) }
            }
            _dictInstalled.value = false
        }
    }

    /** Толкования слова из установленного словаря. Пусто, если словаря нет или слова нет. */
    suspend fun define(word: String): List<String> = withContext(Dispatchers.IO) {
        dictLock.withLock {
            if (!_dictInstalled.value) return@withLock emptyList()
            try {
                val dict = openDict ?: StarDict.open(dictDir).also { openDict = it }
                dict.lookup(word)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Повреждённый словарь не должен ломать перевод: просто без толкований.
                emptyList()
            }
        }
    }

    fun removeOcr(lang: OcrLanguage) {
        viewModelScope.launch { ocrPacks.remove(lang) }
    }

    // ---- Голосовой ввод (офлайн, Vosk) ----

    private val voiceStore = VoiceModelStore(File(app.noBackupFilesDir, "voice"))
    private val _voiceInstalled = MutableStateFlow(voiceStore.installedLangs())
    val voiceInstalled: StateFlow<Set<String>> = _voiceInstalled.asStateFlow()
    private val _voiceProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val voiceProgress: StateFlow<Map<String, Float>> = _voiceProgress.asStateFlow()
    /** Текст, который распознаёт голосовой ввод: уже зафиксированные фразы и текущая гипотеза. */
    val voiceText = MutableStateFlow("")
    val voiceListening = MutableStateFlow(false)
    /** Модель загружена и микрофон пишет. До этого момента говорить не нужно. */
    val voiceReady = MutableStateFlow(false)
    private val voiceStopRequested = AtomicBoolean(false)
    private var voiceJob: Job? = null

    fun installVoice(model: VoiceModel) {
        viewModelScope.launch {
            _voiceProgress.update { it + (model.lang to 0f) }
            try {
                withContext(Dispatchers.IO) {
                    voiceStore.install(model, onProgress = { done, total ->
                        _voiceProgress.update { it + (model.lang to (done.toFloat() / total).coerceIn(0f, 1f)) }
                    })
                }
                _voiceInstalled.value = voiceStore.installedLangs()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status.value = "Не удалось установить голосовой пакет «${model.title}»: ${e.message}"
            } finally {
                _voiceProgress.update { it - model.lang }
            }
        }
    }

    fun removeVoice(model: VoiceModel) {
        viewModelScope.launch {
            voiceStore.remove(model)
            _voiceInstalled.value = voiceStore.installedLangs()
        }
    }

    /**
     * Начинает слушать микрофон на языке [lang]. Модель загружается на время сессии и выгружается после неё:
     * распознаванию Vosk нужно около 300 МБ памяти, держать её постоянно нельзя.
     */
    fun startVoice(lang: String) {
        val model = VoiceCatalog.forLang(lang) ?: return
        if (voiceJob?.isActive == true) return
        voiceStopRequested.set(false)
        voiceText.value = ""
        voiceReady.value = false
        voiceListening.value = true
        voiceJob = viewModelScope.launch {
            try {
                val vosk = voiceStore.open(model)
                val text = withContext(Dispatchers.IO) {
                    VoiceRecognizer.recognize(
                        vosk,
                        isStopped = { voiceStopRequested.get() },
                        onText = { voiceText.value = it },
                        onReady = { voiceReady.value = true },
                    )
                }
                voiceText.value = text
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status.value = "Голосовой ввод: ${e.message}"
            } finally {
                withContext(NonCancellable) { voiceStore.release() }
                // Флаги сбрасываются последними: кнопка «Начать» появляется только когда сессия завершена.
                voiceReady.value = false
                voiceListening.value = false
            }
        }
    }

    fun stopVoice() {
        voiceStopRequested.set(true)
    }

    /**
     * Входящие Intent: «Поделиться», изображение, «Перевести» из меню выделения.
     * Вызывать один раз на Intent: при повороте экрана Activity пересоздаётся с тем же Intent.
     */
    fun handleIntent(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                if (intent.type?.startsWith("image/") == true) {
                    IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                        ?.let { recognize(it) }
                } else {
                    intent.getStringExtra(Intent.EXTRA_TEXT)?.let { fromExternal(it) }
                }
            }
            Intent.ACTION_PROCESS_TEXT ->
                intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.let { fromExternal(it) }
        }
    }

    private fun fromExternal(text: String) {
        input.value = text
        translate()
    }

    /** Убираем управляющие символы из внешнего ввода (кроме переводов строк и табуляции). */
    private fun sanitize(text: String): String =
        text.filter { it == '\n' || it == '\t' || !it.isISOControl() }

    fun refreshPackages() {
        viewModelScope.launch {
            packagesLoading.value = true
            packagesError.value = null
            try {
                val rows = Engine.packages(getApplication())
                packages.value = rows
                val codes = rows.flatMap { listOf(it.source, it.target) }.distinct().sorted()
                languages.value = codes
                if (target.value !in codes && codes.isNotEmpty()) {
                    _target.value = if ("en" in codes) "en" else codes.first()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Не удалось загрузить список пакетов: ${e.message ?: e::class.java.simpleName}"
                packagesError.value = msg
                status.value = msg
            } finally {
                packagesLoading.value = false
            }
        }
    }

    fun install(row: PackageRow) {
        val key = "${row.source}-${row.target}"
        viewModelScope.launch {
            progress.update { it + (key to 0f) }
            try {
                Engine.install(getApplication(), row) { p ->
                    progress.update { it + (key to p) }
                }
                refreshPackages()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status.value = "Ошибка загрузки ${Langs.name(row.source)} → ${Langs.name(row.target)}: ${e.message}"
            } finally {
                progress.update { it - key }
            }
        }
    }

    fun remove(row: PackageRow) {
        viewModelScope.launch {
            try {
                Engine.remove(getApplication(), row.source, row.target)
                refreshPackages()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status.value = "Не удалось удалить пакет: ${e.message}"
            }
        }
    }

    /** Озвучивает результат. false — движок не готов или нет голоса для языка. */
    fun speakOutput(): Boolean {
        val text = output.value
        if (text.isBlank()) return false
        return speak(text, target.value)
    }

    /** Озвучивает [text] на языке [lang]. false — движок не готов или нет голоса для языка. */
    fun speak(text: String, lang: String): Boolean {
        val s = speaker ?: Speaker(getApplication()).also { speaker = it }
        return s.speak(text, lang)
    }

    /** Реплика в диалоге: очищается от управляющих символов, перевод идёт в фоне. */
    fun sayInDialog(party: Party, text: String) {
        val clean = sanitize(text).trim()
        if (clean.isEmpty() || clean.length > Engine.MAX_INPUT_CHARS) return
        viewModelScope.launch { conversation.say(party, clean) }
    }

    fun setDialogLanguage(party: Party, code: String) = conversation.setLanguage(party, code)

    fun swapDialogLanguages() = conversation.swapLanguages()

    fun clearDialog() = conversation.clear()

    override fun onCleared() {
        speaker?.shutdown()
        speaker = null
    }
}
