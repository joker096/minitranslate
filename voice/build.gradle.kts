import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Голосовой ввод офлайн: Vosk (Apache-2.0). Библиотека с нативным движком встроена в APK (arm64-v8a),
// языковые модели скачиваются по запросу из каталога VoiceCatalog.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.minitranslate.voice"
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
    // Vosk Android 0.3.47 (Apache-2.0); тянет JNA.
    implementation("com.alphacephei:vosk-android:0.3.47")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
}
