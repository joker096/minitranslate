import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Модуль распознавания текста (OCR). Движок Tesseract 5 встроен в APK (arm64-v8a),
// языковые файлы скачиваются по запросу из каталога OcrCatalog.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.minitranslate.ocr"
    compileSdk = 36

    defaultConfig {
        minSdk = 28
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // Tesseract4Android 4.9.0 (Apache-2.0), vendored без изменений. Исходники: github.com/adaptech-cz/Tesseract4Android
    implementation(files("libs/tesseract4android-4.9.0.aar"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
}
