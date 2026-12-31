import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.minitranslate"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.minitranslate"
        minSdk = 28            // Foxlet 0.5.0: Android 9+
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        // Foxlet поставляется только для arm64-v8a: остальные ABI не нужны (вес).
        ndk {
            abiFilters += listOf("arm64-v8a")
        }

        // Ресурсы библиотек (Compose, AndroidX) есть для ~60 языков. Оставляем русский и английский.
        androidResources {
            localeFilters += listOf("ru", "en")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }


    buildFeatures {
        compose = true
    }

    packaging {
        jniLibs {
            // Нативные библиотеки (Foxlet, Tesseract) хранятся в APK сжатыми: около 5,3 МБ вместо 13,4 МБ.
            // Цена: при установке библиотеки распаковываются на диск, установленный размер растёт примерно на 5 МБ.
            useLegacyPackaging = true
        }
        resources {
            excludes += setOf("META-INF/*.kotlin_module", "META-INF/versions/**")
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // Модули по границам ответственности. UI зависит от них, но не наоборот.
    implementation(project(":engine"))   // перевод (Foxlet), каталог языков
    implementation(project(":lid"))      // определение языка (fastText)
    implementation(project(":history"))  // история и избранное (шифрование)
    implementation(project(":tts"))      // озвучка
    implementation(project(":dialog"))   // режим диалога (чистая логика, JVM)
    implementation(project(":dict"))     // офлайн-словарь StarDict (чистая логика, JVM)
    implementation(project(":ocr"))      // распознавание текста (Tesseract, пакеты по запросу)
    implementation(project(":voice"))    // голосовой ввод офлайн (Vosk, модели по запросу)
    implementation("com.alphacephei:vosk-android:0.3.47") // тип org.vosk.Model виден в :app (версия как в :voice)
    // Камера для OCR в реальном времени. Только предпросмотр и анализ кадров, без записи видео.
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")


    testImplementation("junit:junit:4.13.2")
}
