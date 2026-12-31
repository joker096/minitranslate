package app.minitranslate.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.items
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.minitranslate.engine.Engine
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import app.minitranslate.ocr.OcrCatalog


@Composable
fun TranslateTab(vm: AppViewModel, onPickImage: () -> Unit) {
    val source by vm.source.collectAsStateWithLifecycle()
    val target by vm.target.collectAsStateWithLifecycle()
    val input by vm.input.collectAsStateWithLifecycle()
    val output by vm.output.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val detected by vm.detectedInfo.collectAsStateWithLifecycle()
    val languages by vm.languages.collectAsStateWithLifecycle()
    val packages by vm.packages.collectAsStateWithLifecycle()
    val currentId by vm.currentId.collectAsStateWithLifecycle()
    val historyOn by vm.history.enabled.collectAsStateWithLifecycle()
    val history by vm.history.items.collectAsStateWithLifecycle()
    val ocrInstalled by vm.ocrInstalled.collectAsStateWithLifecycle()
    val ocrChoice by vm.ocrChoice.collectAsStateWithLifecycle()
    val dictInstalled by vm.dictInstalled.collectAsStateWithLifecycle()
    var ocrDialogOpen by remember { mutableStateOf(false) }
    var cameraOpen by remember { mutableStateOf(false) }
    var voiceOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val hasInstalled = packages.any { it.installed }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (packages.isNotEmpty() && !hasInstalled) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "Языковые пакеты не установлены. Откройте вкладку «Языки» и скачайте нужные направления.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            LangPicker(
                label = langLabel(source),
                options = listOf(AUTO) + languages,
                selected = source,
                onSelect = vm::setSource,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = vm::swap,
                enabled = source != AUTO,
                modifier = Modifier.semantics { contentDescription = "Поменять языки местами" },
            ) {
                Text("⇄", style = MaterialTheme.typography.titleLarge)
            }
            LangPicker(
                label = langLabel(target),
                options = languages,
                selected = target,
                onSelect = vm::setTarget,
                modifier = Modifier.weight(1f),
            )
        }

        OutlinedTextField(
            value = input,
            onValueChange = { vm.input.value = it },
            label = { Text("Текст") },
            placeholder = { Text("Введите или вставьте текст") },
            trailingIcon = {
                if (input.isNotEmpty()) {
                    IconButton(
                        onClick = vm::clearInput,
                        modifier = Modifier.semantics { contentDescription = "Очистить текст" },
                    ) { Text("✕", style = MaterialTheme.typography.titleMedium) }
                }
            },
            supportingText = {
                Text(
                    "${input.length} / ${Engine.MAX_INPUT_CHARS}",
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.labelSmall,
                )
            },
            minLines = 5,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 140.dp),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = {
                val pasted = clipboardText(context)
                if (pasted.isNullOrBlank()) {
                    vm.status.value = "В буфере обмена нет текста."
                } else {
                    vm.input.value = if (input.isBlank()) pasted else input.trimEnd() + "\n" + pasted
                }
            }) { Text("Вставить из буфера") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = vm::translate,
                enabled = !busy && input.isNotBlank(),
                modifier = Modifier.weight(1f),
            ) { Text(if (busy) "Перевожу…" else "Перевести") }
            OutlinedButton(onClick = { ocrDialogOpen = true }, enabled = !busy) { Text("Фото → текст") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { cameraOpen = true }, enabled = !busy, modifier = Modifier.weight(1f)) {
                Text("С камеры")
            }
            OutlinedButton(onClick = { voiceOpen = true }, enabled = !busy, modifier = Modifier.weight(1f)) {
                Text("Голосом")
            }
        }

        detected?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        if (ocrInstalled.isEmpty()) {
            Text(
                "Чтобы переводить текст с фото, установите пакет распознавания во вкладке «Языки» (раздел «Распознавание текста»).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        status?.let {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        if (cameraOpen) {
            CameraOcrDialog(vm) { cameraOpen = false }
        }

        if (voiceOpen) {
            VoiceDialog(vm) { voiceOpen = false }
        }

        if (ocrDialogOpen) {
            OcrLanguageDialog(
                installed = ocrInstalled,
                current = ocrChoice,
                onConfirm = { choice ->
                    vm.chooseOcrLanguage(choice)
                    ocrDialogOpen = false
                    onPickImage()
                },
                onDismiss = { ocrDialogOpen = false },
            )
        }

        // Словарь: только если введено одно слово и словарь установлен.
        input.trim().takeIf { w -> w.length in 1..40 && w.all { it.isLetter() || it == '-' || it == '\'' } }
            ?.let { DefinitionsCard(vm, it, dictInstalled) }

        if (output.isNotEmpty()) {
            ElevatedCard(
                colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectionContainer {
                        Text(output, style = MaterialTheme.typography.bodyLarge)
                    }
                    HorizontalDivider()
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton(onClick = { copyToClipboard(context, output) }) { Text("Копировать") }
                        TextButton(onClick = { share(context, output) }) { Text("Поделиться") }
                        TextButton(onClick = {
                            if (!vm.speakOutput()) {
                                vm.status.value = "Озвучка недоступна: установите голос для этого языка в настройках TTS."
                            }
                        }) { Text("Озвучить") }
                        if (historyOn && currentId != null) {
                            val fav = history.firstOrNull { it.id == currentId }?.favorite == true
                            TextButton(onClick = vm::toggleFavoriteCurrent) {
                                Text(if (fav) "★ В избранном" else "☆ В избранное")
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Текст из буфера обмена или null. Читается только по нажатию кнопки. */
private fun clipboardText(context: Context): String? {
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java) ?: return null
    val clip = clipboard.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()?.trim()
}

/** Пометка «чувствительно» скрывает текст в превью буфера Android 13+. */
private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
    val clip = ClipData.newPlainText("translation", text)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    } else {
        Toast.makeText(context, "Скопировано", Toast.LENGTH_SHORT).show()
    }
    clipboard.setPrimaryClip(clip)
}

private fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, null))
}

/** Перед выбором фото: язык текста на снимке. Точность выше, когда язык один. */
@Composable
private fun OcrLanguageDialog(
    installed: Set<String>,
    current: String?,
    onConfirm: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember { mutableStateOf(current) }
    val options = OcrCatalog.languages.filter { it.tessCode in installed }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Язык текста на фото") },
        text = {
            Column {
                Text(
                    if (options.isEmpty()) {
                        "Пакетов распознавания пока нет. Скачайте нужный язык во вкладке «Языки»."
                    } else {
                        "Выберите язык текста на снимке: один язык даёт более точный результат. «Автоматически» читает язык перевода и английский (при «Авто» — все установленные пакеты)."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                OcrChoiceRow("Автоматически", selected == null) { selected = null }
                options.forEach { lang ->
                    OcrChoiceRow(lang.title, selected == lang.tessCode) { selected = lang.tessCode }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected) }, enabled = options.isNotEmpty() || selected == null) {
                Text("Выбрать фото")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun OcrChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = 8.dp))
    }
}

/** Толкования одного слова из офлайн-словаря. Ничего не показывает, если слова нет в словаре. */
@Composable
private fun DefinitionsCard(vm: AppViewModel, word: String, installed: Boolean) {
    var definitions by remember(word, installed) { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(word, installed) {
        // Поиск запускается после паузы в наборе: иначе каждый символ даёт отдельный запрос к словарю.
        definitions = emptyList()
        if (!installed) return@LaunchedEffect
        delay(DICT_DEBOUNCE_MS)
        definitions = runCatching { vm.define(word) }.getOrDefault(emptyList())
    }
    if (definitions.isEmpty()) return
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Словарь: Wiktionary, английский",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            SelectionContainer {
                Text(
                    definitions.joinToString("\n\n").take(3000),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

private const val DICT_DEBOUNCE_MS = 300L
