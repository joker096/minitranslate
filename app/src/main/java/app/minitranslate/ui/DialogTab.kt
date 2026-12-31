package app.minitranslate.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.minitranslate.dialog.Party
import app.minitranslate.dialog.Turn
import app.minitranslate.engine.Engine

/** Режим диалога: два собеседника на разных языках. Каждая реплика переводится на язык другого. */
@Composable
fun DialogTab(vm: AppViewModel) {
    val first by vm.conversation.first.collectAsStateWithLifecycle()
    val second by vm.conversation.second.collectAsStateWithLifecycle()
    val turns by vm.conversation.turns.collectAsStateWithLifecycle()
    val languages by vm.languages.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var draft by rememberSaveable { mutableStateOf("") }
    val tooLong = draft.length > Engine.MAX_INPUT_CHARS
    val listState = rememberLazyListState()

    // Новая реплика прокручивает список вниз.
    LaunchedEffect(turns.size) {
        if (turns.isNotEmpty()) listState.animateScrollToItem(turns.lastIndex)
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LangPicker(
                label = langLabel(first),
                options = languages,
                selected = first,
                onSelect = { vm.setDialogLanguage(Party.First, it) },
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = vm::swapDialogLanguages) {
                Text("⇄", style = MaterialTheme.typography.titleLarge)
            }
            LangPicker(
                label = langLabel(second),
                options = languages,
                selected = second,
                onSelect = { vm.setDialogLanguage(Party.Second, it) },
                modifier = Modifier.weight(1f),
            )
        }

        if (languages.isEmpty()) {
            Text(
                "Пакеты не установлены: скачайте языки во вкладке «Языки».",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = vm::clearDialog, enabled = turns.isNotEmpty()) { Text("Очистить диалог") }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (turns.isEmpty()) {
                item {
                    Text(
                        "Каждый пишет на своём языке. Введите реплику и нажмите кнопку того, кто говорит. " +
                            "Перевод появится у собеседника на его языке.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(turns, key = { it.id }) { turn ->
                TurnBubble(
                    turn = turn,
                    onSpeak = { text, lang ->
                        if (!vm.speak(text, lang)) {
                            Toast.makeText(context, "Озвучка недоступна для этого языка", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
        }

        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text("Реплика") },
            supportingText = {
                Text("${draft.length} / ${Engine.MAX_INPUT_CHARS}", style = MaterialTheme.typography.labelSmall)
            },
            isError = tooLong,
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    vm.sayInDialog(Party.First, draft)
                    draft = ""
                },
                enabled = draft.isNotBlank() && !tooLong,
                modifier = Modifier.weight(1f),
            ) {
                Text("Говорит: ${langLabel(first)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Button(
                onClick = {
                    vm.sayInDialog(Party.Second, draft)
                    draft = ""
                },
                enabled = draft.isNotBlank() && !tooLong,
                modifier = Modifier.weight(1f),
            ) {
                Text("Говорит: ${langLabel(second)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun TurnBubble(turn: Turn, onSpeak: (text: String, lang: String) -> Unit) {
    val fromFirst = turn.party == Party.First
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (fromFirst) Arrangement.Start else Arrangement.End) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (fromFirst) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.tertiaryContainer,
            ),
            modifier = Modifier.fillMaxWidth(0.88f),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    langLabel(turn.sourceLang),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SelectionContainer {
                    Text(turn.text, style = MaterialTheme.typography.bodyLarge)
                }
                val translation = turn.translation
                val error = turn.error
                when {
                    translation != null -> {
                        HorizontalDivider()
                        Text(
                            langLabel(turn.targetLang),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SelectionContainer {
                            Text(
                                translation,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        TextButton(onClick = { onSpeak(translation, turn.targetLang) }) { Text("Озвучить") }
                    }
                    error != null -> Text(
                        error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    else -> Text(
                        "Перевожу…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
