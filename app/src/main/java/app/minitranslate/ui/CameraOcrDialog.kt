package app.minitranslate.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import android.util.Size
import app.minitranslate.ocr.OcrEngine
import app.minitranslate.ocr.OcrPlanner
import kotlinx.coroutines.CancellationException
import android.content.Context
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Распознавание текста с камеры в реальном времени. Камера работает только пока открыт экран.
 * Кадры распознаются по одному, не чаще раза в [FRAME_INTERVAL_MS]: Tesseract на телефоне занимает около секунды.
 */
@Composable
fun CameraOcrDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    // Языки фиксируются при открытии: смена языка во время съёмки не нужна.
    val langs = remember { OcrPlanner.languages(vm.source.value, vm.ocrInstalled.value, vm.ocrChoice.value) }

    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var denied by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        denied = !it
    }
    var recognized by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    // Экран не гаснет, пока идёт распознавание кадров; при закрытии флаг сбрасывается вместе с окном.
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; keepScreenOn = true } }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) { onDispose { analysisExecutor.shutdown() } }

    LaunchedEffect(Unit) {
        if (!granted && langs.isNotEmpty()) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    // Привязка камеры к экрану. При выходе из композиции камера отключается.
    LaunchedEffect(granted, langs) {
        if (!granted || langs.isEmpty()) return@LaunchedEffect
        val provider = try {
            cameraProvider(context)
        } catch (e: Exception) {
            error = "Камера недоступна: ${e.message}"
            return@LaunchedEffect
        }
        val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
        val busy = AtomicBoolean(false)
        var lastStart = 0L
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(1280, 960),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                        ),
                    )
                    .build(),
            )
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        analysis.setAnalyzer(analysisExecutor) { frame ->
            val now = SystemClock.elapsedRealtime()
            if (busy.get() || now - lastStart < FRAME_INTERVAL_MS) {
                frame.close()
                return@setAnalyzer
            }
            val bitmap = try {
                rotate(frame.toBitmap(), frame.imageInfo.rotationDegrees)
            } catch (e: Exception) {
                frame.close()
                return@setAnalyzer
            }
            frame.close()
            busy.set(true)
            lastStart = now
            scope.launch {
                try {
                    recognized = OcrEngine.recognizeBitmap(context, bitmap, langs)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = "Не удалось распознать кадр: ${e.message}"
                } finally {
                    busy.set(false)
                    bitmap.recycle()
                }
            }
        }
        try {
            provider.unbindAll()
            provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            awaitCancellation()
        } catch (e: IllegalArgumentException) {
            error = "На этом устройстве нет подходящей камеры."
        } finally {
            provider.unbindAll()
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Распознавание с камеры", style = MaterialTheme.typography.titleMedium)
                when {
                    langs.isEmpty() -> Text(
                        "Нет установленных пакетов распознавания. Скачайте язык во вкладке «Языки».",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    !granted -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (denied) "Доступ к камере запрещён. Разрешите его в настройках приложения."
                            else "Для распознавания нужен доступ к камере.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) { Text("Разрешить камеру") }
                            if (denied) {
                                OutlinedButton(onClick = { openAppSettings(context) }) { Text("Настройки") }
                            }
                        }
                    }
                    else -> AndroidView(
                        factory = { previewView },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp).weight(1f),
                    )
                }

                error?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                ElevatedCard(Modifier.fillMaxWidth().heightIn(max = 180.dp)) {
                    Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState())) {
                        Text(
                            if (recognized.isBlank()) "Наведите камеру на текст. Распознанный текст появится здесь." else recognized,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Отмена") }
                    Button(
                        onClick = {
                            vm.input.value = recognized.trim()
                            vm.translate()
                            onDismiss()
                        },
                        enabled = recognized.isNotBlank(),
                    ) { Text("Перевести") }
                }
            }
        }
    }
}

private const val FRAME_INTERVAL_MS = 1200L

/** Провайдер камеры как suspend-функция (ListenableFuture без отдельной библиотеки). */
private suspend fun cameraProvider(context: Context): ProcessCameraProvider =
    suspendCancellableCoroutine { cont ->
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                try {
                    cont.resume(future.get())
                } catch (e: Exception) {
                    cont.resumeWithException(e)
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

/** Поворот кадра по данным камеры: без него текст на фото в портрете читается боком. */
private fun rotate(bitmap: Bitmap, degrees: Int): Bitmap {
    if (degrees == 0) return bitmap
    val m = Matrix().apply { postRotate(degrees.toFloat()) }
    val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
    bitmap.recycle()
    return rotated
}
