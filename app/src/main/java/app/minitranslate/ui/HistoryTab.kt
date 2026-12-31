package app.minitranslate.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.minitranslate.data.HistoryExport
import app.minitranslate.data.HistoryItem
import app.minitranslate.engine.Langs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HistoryTab(vm: AppViewModel, onOpen: (HistoryItem) -> Unit) {
    val all by vm.history.items.collectAsStateWithLifecycle()
    val enabled by vm.history.enabled.collectAsStateWithLifecycle()
    var onlyFavorites by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmExport by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Поиск по тексту и названиям языков, без учёта регистра. Пустой запрос не фильтрует.
    val shown = remember(all, onlyFavorites, query) {
        val q = query.trim()
        all.asSequence()
            .filter { !onlyFavorites || it.favorite }
            .filter {
                q.isEmpty() ||
                    it.input.contains(q, ignoreCase = true) ||
                    it.output.contains(q, ignoreCase = true) ||
                    Langs.name(it.source).contains(q, ignoreCase = true) ||
                    Langs.name(it.target).contains(q, ignoreCase = true)
            }
            .toList()
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) {
            val text = HistoryExport.render(all) { Langs.name(it) }
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(text) }
                    }.isSuccess
                }
                Toast.makeText(
                    context,
                    if (ok) "История сохранена" else "Не удалось сохранить файл",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Сохранять историю", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Хранится на устройстве в зашифрованном виде",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = enabled, onCheckedChange = vm.history::setEnabled)
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Поиск по тексту и языкам") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = !onlyFavorites, onClick = { onlyFavorites = false }, label = { Text("Все") })
            FilterChip(selected = onlyFavorites, onClick = { onlyFavorites = true }, label = { Text("Избранное") })
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (all.isEmpty()) "" else "Записей: ${shown.size} из ${all.size}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(onClick = { confirmExport = true }, enabled = all.isNotEmpty()) { Text("Экспорт") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { confirmClear = true }, enabled = all.isNotEmpty()) { Text("Очистить") }
        }

        if (shown.isEmpty()) {
            Text(
                when {
                    all.isNotEmpty() && query.isNotBlank() -> "Ничего не найдено по запросу «${query.trim()}»."
                    onlyFavorites -> "Избранного пока нет. Отметьте перевод звёздочкой."
                    !enabled -> "Сохранение выключено. Новые переводы не попадают в историю."
                    else -> "История пуста. Здесь появятся ваши переводы."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { h ->
                // Вся карточка открывает запись; кнопки внутри действуют отдельно.
                ElevatedCard(onClick = { onOpen(h) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "${Langs.name(h.source)} → ${Langs.name(h.target)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(h.input, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            h.output,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Row {
                            TextButton(onClick = { vm.history.toggleFavorite(h.id) }) {
                                Text(if (h.favorite) "★ Убрать" else "☆ В избранное")
                            }
                            TextButton(onClick = { vm.history.delete(h.id) }) { Text("Удалить") }
                        }
                    }
                }
            }
        }
    }

    if (confirmExport) {
        AlertDialog(
            onDismissRequest = { confirmExport = false },
            title = { Text("Экспорт истории") },
            text = {
                Text(
                    "Файл сохранится без шифрования: любой, кто его откроет, прочитает все переводы. " +
                        "Храните его осторожно или удалите после использования.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmExport = false
                    exportLauncher.launch("mini-translate-history.txt")
                }) { Text("Сохранить файл") }
            },
            dismissButton = { TextButton(onClick = { confirmExport = false }) { Text("Отмена") } },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Очистить историю?") },
            text = { Text("Будут удалены все записи, включая избранное. Это действие нельзя отменить.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.history.clear()
                    confirmClear = false
                }) { Text("Очистить") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Отмена") } },
        )
    }
}
