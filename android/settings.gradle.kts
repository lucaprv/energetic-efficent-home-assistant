pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    // Versions are declared here (not in a root build script) so that building only :core
    // never needs to resolve the Android Gradle Plugin.
    plugins {
        id("com.android.application") version "8.10.1"
        id("org.jetbrains.kotlin.android") version "2.1.21"
        id("org.jetbrains.kotlin.jvm") version "2.1.21"
        id("org.jetbrains.kotlin.plugin.compose") version "2.1.21"
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "fortis-android"

// Pure Kotlin protocol library: builds and tests on any JVM.
include(":core")

// The Android app needs the Android SDK. Skip it with -PcoreOnly (e.g. on machines without the SDK).
if (!providers.gradleProperty("coreOnly").isPresent) {
    include(":app")
}
