package app.minitranslate.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.minitranslate.engine.Langs

/** Подпись языка для списков и кнопок. [AUTO] показывается как «Авто (определить)». */
internal fun langLabel(code: String): String = if (code == AUTO) "Авто (определить)" else Langs.name(code)

/** Кнопка выбора языка с поиском в диалоге. */
@Composable
internal fun LangPicker(
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = modifier) {
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (open) {
        var query by remember { mutableStateOf("") }
        val shown = remember(options, query) {
            val q = query.trim()
            options
                .filter { code -> q.isEmpty() || langLabel(code).contains(q, ignoreCase = true) || code.contains(q, ignoreCase = true) }
                .sortedWith(compareBy<String>({ it != AUTO }, { langLabel(it) }))
        }
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Закрыть") } },
            title = { Text("Выберите язык") },
            text = {
                Column {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Поиск") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (shown.isEmpty()) {
                        Text(
                            if (options.isEmpty()) {
                                "Пакетов перевода пока нет. Скачайте их во вкладке «Языки»."
                            } else {
                                "Ничего не найдено по запросу «${query.trim()}»."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                        )
                    }
                    LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        items(shown) { code ->
                            val isSelected = code == selected
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelect(code)
                                        open = false
                                    }
                                    .padding(vertical = 12.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    langLabel(code),
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isSelected) Text("✓", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            },
        )
    }
}
