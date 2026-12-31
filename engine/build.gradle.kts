import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.minitranslate.engine"
    compileSdk = 36

    defaultConfig {
        minSdk = 28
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
    // Foxlet 0.5.0 (локальный AAR, не на Maven Central). api: типы Foxlet видны потребителям (PackageRow).
    api(files("libs/foxlet-v0.5.0.aar"))
    api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}
