package app.minitranslate.ui

import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val LightFallback = lightColorScheme(
    primary = Color(0xFF1565C0),
    secondaryContainer = Color(0xFFD6E3FF),
)

private val DarkFallback = darkColorScheme(
    primary = Color(0xFF9EC8FF),
    secondaryContainer = Color(0xFF244A78),
)

/**
 * Тема: на Android 12+ берутся цвета обоев (Material You), иначе — фирменная палитра.
 * Светлая и тёмная тема следуют системной настройке.
 */
@Composable
fun MiniTranslateTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkFallback
        else -> LightFallback
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
