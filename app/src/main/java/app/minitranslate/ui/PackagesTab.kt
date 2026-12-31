package app.minitranslate.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.minitranslate.dict.DictCatalog
import app.minitranslate.engine.Langs
import app.minitranslate.engine.PackageRow
import app.minitranslate.ocr.OcrCatalog
import app.minitranslate.ocr.OcrLanguage

@Composable
fun PackagesTab(vm: AppViewModel) {
    val rows by vm.packages.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val ocrInstalled by vm.ocrInstalled.collectAsStateWithLifecycle()
    val ocrProgress by vm.ocrProgress.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }

    val installedBytes = rows.filter { it.installed }.sumOf { it.sizeBytes }
    val ocrBytes = OcrCatalog.languages.filter { it.tessCode in ocrInstalled }.sumOf { it.sizeBytes }
    val ocrMinMb = OcrCatalog.languages.minOf { it.sizeBytes } / 1_000_000
    val ocrMaxMb = OcrCatalog.languages.maxOf { it.sizeBytes } / 1_000_000
    val dictInstalled by vm.dictInstalled.collectAsStateWithLifecycle()
    val voiceInstalled by vm.voiceInstalled.collectAsStateWithLifecycle()
    val voiceProgress by vm.voiceProgress.collectAsStateWithLifecycle()
    val dictProgress by vm.dictProgress.collectAsStateWithLifecycle()
    val loading by vm.packagesLoading.collectAsStateWithLifecycle()
    val loadError by vm.packagesError.collectAsStateWithLifecycle()
    val shown = remember(rows, query) {
        val q = query.trim()
        rows
            .filter {
                q.isEmpty() ||
                    Langs.name(it.source).contains(q, ignoreCase = true) ||
                    Langs.name(it.target).contains(q, ignoreCase = true) ||
                    it.source.contains(q, ignoreCase = true) ||
                    it.target.contains(q, ignoreCase = true)
            }
            // Сначала установленные, затем по алфавиту.
            .sortedWith(compareByDescending<PackageRow> { it.installed }.thenBy { Langs.name(it.source) }.thenBy { Langs.name(it.target) })
    }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // ---- Распознавание текста (OCR) ----
        item(key = "ocr-header") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Распознавание текста (фото)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Каждый язык — отдельный пакет (примерно ${ocrMinMb}–${ocrMaxMb} МБ), скачивается по запросу. Движок уже в приложении. " +
                        "Установлено: ${ocrInstalled.size} из ${OcrCatalog.languages.size}, занято ${formatMb(ocrBytes)}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(OcrCatalog.languages, key = { "ocr-${it.tessCode}" }) { lang ->
            OcrRow(
                lang = lang,
                installed = lang.tessCode in ocrInstalled,
                progress = ocrProgress[lang.tessCode],
                onInstall = { vm.installOcr(lang) },
                onRemove = { vm.removeOcr(lang) },
            )
        }

        // ---- Голосовой ввод ----
        item(key = "voice-header") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Голосовой ввод (офлайн)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Распознавание речи на устройстве по модели Vosk (Apache-2.0). Во время распознавания модель занимает около 300 МБ памяти. " +
                        "Запись не сохраняется. Нужно разрешение на микрофон.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(app.minitranslate.voice.VoiceCatalog.models, key = { "voice-${it.lang}" }) { model ->
            VoiceRow(
                model = model,
                installed = model.lang in voiceInstalled,
                progress = voiceProgress[model.lang],
                onInstall = { vm.installVoice(model) },
                onRemove = { vm.removeVoice(model) },
            )
        }

        // ---- Словарь ----
        item(key = "dict-header") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Словарь (толкования слов)", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Wiktionary на английском: толкования английских слов. Архив около ${formatMb(DictCatalog.wiktionaryEn.archiveBytes)}, " +
                        "после установки занимает примерно столько же. Лицензия: ${DictCatalog.wiktionaryEn.license}. " +
                        "Работает офлайн.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (dictInstalled) "Установлен" else "Не установлен",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    when {
                        dictProgress != null -> Text("${(dictProgress!! * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                        dictInstalled -> OutlinedButton(onClick = vm::removeDict) { Text("Удалить") }
                        else -> Button(onClick = vm::installDict) { Text("Скачать") }
                    }
                }
                dictProgress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
                HorizontalDivider()
            }
        }

        // ---- Языки перевода ----
        item(key = "trans-header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalDivider()
                Text("Переводы", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Пакет — одно направление, например «Английский → Русский». Перевод между языками без прямого " +
                        "пакета идёт через английский (нужны два пакета). Скачивание требует сети; потом перевод работает офлайн.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Поиск языка") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (rows.isEmpty()) "Пакеты не загружены" else "Установлено: ${rows.count { it.installed }} из ${rows.size} · занято ${formatMb(installedBytes)}",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = vm::refreshPackages, enabled = !loading) { Text("Обновить") }
                }
            }
        }

        // Пустые состояния: загрузка, ошибка с повтором, пустой список, пустой поиск.
        if (rows.isEmpty()) {
            item(key = "trans-state") {
                val err = loadError
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        err != null -> {
                            Text(err, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                            Button(onClick = vm::refreshPackages) { Text("Повторить") }
                        }
                        loading -> Text("Загружаем список пакетов…", style = MaterialTheme.typography.bodyMedium)
                        else -> Text(
                            "Список пакетов пуст. Попробуйте «Обновить»; если не поможет, переустановите приложение.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        } else if (shown.isEmpty()) {
            item(key = "trans-no-match") {
                Text(
                    "Ничего не найдено по запросу «${query.trim()}». Ищите по названию языка или коду, например «ru» или «немецкий».",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        items(shown, key = { "${it.source}-${it.target}" }) { row ->
            val key = "${row.source}-${row.target}"
            val p: Float? = progress[key]
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${Langs.name(row.source)} → ${Langs.name(row.target)}",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            "${row.source} → ${row.target} · ${formatMb(row.sizeBytes)}" +
                                if (row.installed) " · установлен" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when {
                        p != null -> Text("${(p * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                        row.installed -> OutlinedButton(onClick = { vm.remove(row) }) { Text("Удалить") }
                        else -> Button(onClick = { vm.install(row) }) { Text("Скачать") }
                    }
                }
                if (p != null) {
                    LinearProgressIndicator(
                        progress = { p },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun OcrRow(
    lang: OcrLanguage,
    installed: Boolean,
    progress: Float?,
    onInstall: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(lang.title, style = MaterialTheme.typography.bodyLarge)
                val note = when {
                    lang.translationCode == null -> "распознавание есть, перевод пока недоступен"
                    installed -> "установлен"
                    else -> formatMb(lang.sizeBytes)
                }
                Text(
                    if (installed) "${formatMb(lang.sizeBytes)} · $note" else note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when {
                progress != null -> Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                installed -> OutlinedButton(onClick = onRemove) { Text("Удалить") }
                else -> Button(onClick = onInstall) { Text("Скачать") }
            }
        }
        if (progress != null) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        }
    }
}

private fun formatMb(bytes: Long): String = "%.1f МБ".format(bytes / 1_000_000.0)

@Composable
private fun VoiceRow(
    model: app.minitranslate.voice.VoiceModel,
    installed: Boolean,
    progress: Float?,
    onInstall: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(model.title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (installed) "на диске ${formatMb(model.installedBytes)}" else "скачивание ${formatMb(model.archiveBytes)}, на диске ${formatMb(model.installedBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when {
                progress != null -> Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                installed -> OutlinedButton(onClick = onRemove) { Text("Удалить") }
                else -> Button(onClick = onInstall) { Text("Скачать") }
            }
        }
        if (progress != null) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        }
    }
}
