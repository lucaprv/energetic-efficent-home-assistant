pluginManagement {
    repositories {
        google { content { includeGroupByRegex("com\\.android.*"); includeGroupByRegex("com\\.google\\.testing.*"); includeGroupByRegex("androidx.*") } }
        mavenCentral()
        gradlePluginPortal()
    }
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
        google { content { includeGroupByRegex("com\\.android.*"); includeGroupByRegex("com\\.google\\.testing.*"); includeGroupByRegex("androidx.*") } }
        mavenCentral()
    }
}

rootProject.name = "girasole-android"

// Inverter protocols, register profile, Home Assistant client and demo: the same library the Fortis app uses.
include(":core")
project(":core").projectDir = file("../android/core")

// Weather, production estimate, 5-minute curves and self-consumption advice. Pure Kotlin.
include(":domain")

// The Android app needs the Android SDK. Skip it with -PcoreOnly (e.g. on machines without the SDK).
if (!providers.gradleProperty("coreOnly").isPresent) {
    include(":app")
}
