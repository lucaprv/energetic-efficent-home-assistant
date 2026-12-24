plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.energeticefficiency.girasole"
    compileSdk = 35

    defaultConfig {
        // Different from the Fortis app, so both can be installed on the same phone.
        applicationId = "com.energeticefficiency.girasole"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.1.${System.getenv("GITHUB_RUN_NUMBER") ?: "0"}"
    }

    signingConfigs {
        // Public key of the repository, shared with the Fortis app: for debug and local builds only.
        create("sideload") {
            storeFile = rootProject.file("../android/app/fortis-sideload.jks")
            storePassword = "fortis-sideload"
            keyAlias = "fortis"
            keyPassword = "fortis-sideload"
        }
        // Secret key, given by CI from the GIRASOLE_SIGNING repository secret. Never commit it.
        System.getenv("GIRASOLE_KEYSTORE")?.let { path ->
            create("secret") {
                storeFile = file(path)
                storeType = "PKCS12"
                storePassword = System.getenv("GIRASOLE_KEYSTORE_PASSWORD")
                keyAlias = "girasole"
                keyPassword = System.getenv("GIRASOLE_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("secret") ?: signingConfigs.getByName("sideload")
        }
        debug {
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("sideload")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

// Files of the Fortis app with no dependency on its screens (history database, connection settings, labels,
// charts) are compiled here too, from their single copy in android/app.
val sharedSources by tasks.registering(Sync::class) {
    from(rootProject.file("../android/app/src/main/java")) {
        include("**/fortis/HistoryStore.kt", "**/fortis/Settings.kt", "**/fortis/Labels.kt", "**/fortis/ui/Charts.kt")
    }
    into(layout.buildDirectory.dir("generated/shared"))
}

kotlin.sourceSets.getByName("main").kotlin.srcDir(sharedSources)

dependencies {
    implementation(project(":domain"))

    val composeBom = platform("androidx.compose:compose-bom:2025.05.01")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
}
