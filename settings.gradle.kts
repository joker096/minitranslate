pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "MiniTranslate"
include(":app")
include(":ocr")
include(":lid")
include(":engine")
include(":history")
include(":tts")
include(":dialog")
include(":dict")
include(":voice")
