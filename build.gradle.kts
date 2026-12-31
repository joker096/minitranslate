// Корневой файл: только объявления плагинов (применяются в :app).
// Версии согласованы: Foxlet 0.5.0 собран с метаданными Kotlin 2.4.0,
// поэтому компилятор должен быть не ниже 2.4.x.
plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.jvm") version "2.4.21" apply false
}
