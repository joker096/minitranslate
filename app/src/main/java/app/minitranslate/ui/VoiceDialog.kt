package app.minitranslate.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.minitranslate.engine.Langs
import app.minitranslate.voice.VoiceCatalog

/** Голосовой ввод офлайн: текст распознаётся на устройстве и переводится по кнопке. */
@Composable
fun VoiceDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val installed by vm.voiceInstalled.collectAsStateWithLifecycle()
    val text by vm.voiceText.collectAsStateWithLifecycle()
    val listening by vm.voiceListening.collectAsStateWithLifecycle()
    val ready by vm.voiceReady.collectAsStateWithLifecycle()
    val languages = VoiceCatalog.models.filter { it.lang in installed }
    val source by vm.source.collectAsStateWithLifecycle()
    var lang by remember {
        mutableStateOf(
            source.takeIf { s -> languages.any { it.lang == s } } ?: languages.firstOrNull()?.lang.orEmpty(),
        )
    }
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    var pendingStart by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        denied = !ok
        if (ok && pendingStart) vm.startVoice(lang)
        pendingStart = false
    }

    // Выход из окна останавливает запись.
    DisposableEffect(Unit) { onDispose { vm.stopVoice() } }

    fun start() {
        if (granted) vm.startVoice(lang) else {
            pendingStart = true
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Как и камера, окно сразу начинает работать: лишний тап «Начать» не нужен.
    LaunchedEffect(Unit) {
        if (languages.isNotEmpty() && !listening && text.isEmpty()) start()
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Голосовой ввод", style = MaterialTheme.typography.titleMedium)
                if (languages.isEmpty()) {
                    Text(
                        "Нет голосовых пакетов. Скачайте язык во вкладке «Языки», раздел «Голосовой ввод».",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        languages.forEach { model ->
                            FilterChip(
                                selected = lang == model.lang,
                                onClick = {
                                    if (!listening) lang = model.lang
                                },
                                label = { Text(Langs.name(model.lang)) },
                                enabled = !listening,
                            )
                        }
                    }
                    Text(
                        when {
                            listening && !ready -> "Загрузка модели…"
                            listening -> "Говорите. Распознавание идёт на устройстве."
                            text.isBlank() -> "Нажмите «Начать» и говорите на выбранном языке."
                            else -> "Остановлено. Проверьте текст и вставьте его."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ElevatedCard(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 260.dp)) {
                        Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState())) {
                            Text(
                                text.ifBlank { " " },
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                    if (denied && !granted) {
                        Text(
                            "Нет доступа к микрофону. Разрешите его в настройках приложения.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (listening) {
                            OutlinedButton(onClick = vm::stopVoice) { Text("Стоп") }
                        } else {
                            Button(onClick = ::start) { Text("Начать") }
                            if (denied && !granted) {
                                OutlinedButton(onClick = { openAppSettings(context) }) { Text("Настройки") }
                            }
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Закрыть") }
                    Button(
                        onClick = {
                            vm.input.value = text.trim()
                            vm.translate()
                            onDismiss()
                        },
                        enabled = !listening && text.isNotBlank(),
                    ) { Text("Вставить и перевести") }
                }
            }
        }
    }
}
