plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

// Single source of truth: the register profile of the Home Assistant integration.
val copyProfiles by tasks.registering(Copy::class) {
    from(rootProject.file("../custom_components/fortis/profiles")) { include("*.yaml") }
    into(layout.buildDirectory.dir("generated/profiles/fortis/profiles"))
}

sourceSets["main"].resources.srcDir(copyProfiles.map { layout.buildDirectory.dir("generated/profiles").get() })

dependencies {
    implementation("org.snakeyaml:snakeyaml-engine:2.9")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    testImplementation(kotlin("test"))
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}

tasks.test {
    useJUnitPlatform()
    // End-to-end tests against the Python fake inverter of the integration (skipped if python3 is missing)
    systemProperty("fortis.repoRoot", rootProject.file("..").absolutePath)
}
