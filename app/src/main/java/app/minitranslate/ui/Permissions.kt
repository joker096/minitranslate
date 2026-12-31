package app.minitranslate.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/**
 * Открывает экран настроек приложения. Нужен, когда доступ запрещён окончательно:
 * системный запрос тогда больше не показывается и без этого пользователь не может включить камеру или микрофон.
 */
fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}
