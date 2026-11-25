import org.jetbrains.compose.desktop.application.dsl.TargetFormat
// Explicit: inside a task block `java` resolves to Gradle's Java extension, not the package.
import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    // 17, matching the Android module, for two reasons: :shared is consumed by an
    // app that compiles at 17, and jpackage - which builds the desktop installer -
    // ships in the JDK 17 toolchain Gradle already has. Nothing here needs 21.
    jvmToolchain(17)
}

/**
 * The desktop's half of the secrets, generated from the same local.properties the
 * Android module reads. Android gets them through buildConfigField; a plain JVM module
 * has no BuildConfig, so one is written here rather than inventing a second place for
 * the keys to live and drift.
 */
val generateSecrets by tasks.registering {
    val outDir = layout.buildDirectory.dir("generated/secrets")
    val localProps = rootProject.file("local.properties")

    fun secret(name: String): String {
        val props = Properties()
        if (localProps.exists()) localProps.inputStream().use { props.load(it) }
        // Escaped, because these end up inside Kotlin string literals and a stray
        // backslash or quote in a key would produce a file that will not compile.
        return (System.getenv(name) ?: props.getProperty(name) ?: "")
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
    }

    // Declared so Gradle re-runs this when a key changes, but not on every build.
    inputs.property("groq", secret("GROQ_API_KEY"))
    inputs.property("lastfm", secret("LASTFM_API_KEY"))
    inputs.property("token", secret("POTTYFI_API_TOKEN"))
    outputs.dir(outDir)

    doLast {
        val dir = outDir.get().asFile.resolve("com/pottyfi/desktop")
        dir.mkdirs()
        val text = buildString {
            appendLine("package com.pottyfi.desktop")
            appendLine()
            appendLine("/** Generated from local.properties. Do not edit, do not commit. */")
            appendLine("internal object GeneratedSecrets {")
            appendLine("    const val GROQ_API_KEY = \"" + secret("GROQ_API_KEY") + "\"")
            appendLine("    const val LASTFM_API_KEY = \"" + secret("LASTFM_API_KEY") + "\"")
            appendLine("    const val POTTYFI_API_TOKEN = \"" + secret("POTTYFI_API_TOKEN") + "\"")
            appendLine("}")
        }
        dir.resolve("GeneratedSecrets.kt").writeText(text)
    }
}

sourceSets.main {
    kotlin.srcDir(generateSecrets)
}

dependencies {
    implementation(project(":shared"))

    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(compose.components.resources)

    implementation(libs.kotlinx.coroutines.core)
    // Lets coroutines dispatch onto the AWT event thread, which is what Compose
    // Desktop runs its UI on.
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)

    // JavaFX media, Windows build. Only MediaPlayer is used - no JavaFX UI - but
    // base and graphics are required for its toolkit to start.
    val fxPlatform = "win"
    implementation(variantOf(libs.javafx.base) { classifier(fxPlatform) })
    implementation(variantOf(libs.javafx.graphics) { classifier(fxPlatform) })
    implementation(variantOf(libs.javafx.media) { classifier(fxPlatform) })

    // Windows DPAPI, for the server password. See SecretStore.
    implementation(libs.jna)
    implementation(libs.jna.platform)
}

// Proves JavaFX can decode what Navidrome serves. See SmokeTest.
tasks.register<JavaExec>("playbackSmoke") {
    group = "verification"
    description = "Play a Subsonic stream URL and report whether audio actually advanced."
    mainClass.set("com.pottyfi.desktop.playback.SmokeTestKt")
    classpath = sourceSets["main"].runtimeClasspath
    args = listOfNotNull(project.findProperty("url") as String?)
}

// Proves the password is DPAPI-encrypted and never written in the clear.
tasks.register<JavaExec>("secretSmoke") {
    group = "verification"
    description = "Round-trip the password through DPAPI and the settings file."
    mainClass.set("com.pottyfi.desktop.settings.SecretSmokeTestKt")
    classpath = sourceSets["main"].runtimeClasspath
}

// Checks the pieces that fail silently when wrong. See LibrarySmokeTest.
tasks.register<JavaExec>("librarySmoke") {
    group = "verification"
    description = "Artwork cache keys, play-history persistence, shared library rules."
    mainClass.set("com.pottyfi.desktop.LibrarySmokeTestKt")
    classpath = sourceSets["main"].runtimeClasspath
}

/**
 * The JDK jpackage is run from.
 *
 * Compose Desktop defaults this to the Gradle daemon's own JVM, which here is Android
 * Studio's bundled runtime - and that ships without jpackage, so packaging failed
 * while compiling worked fine. The toolchain already resolves a real JDK; this points
 * packaging at the same one.
 */
val packagingJdk = javaToolchains.launcherFor {
    languageVersion.set(JavaLanguageVersion.of(17))
}

compose.desktop {
    application {
        javaHome = packagingJdk.get().metadata.installationPath.asFile.absolutePath
        mainClass = "com.pottyfi.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "PottyFi"
            packageVersion = "1.0.0"
            description = "PottyFi desktop client"
            vendor = "PottyFi"

            // The JDK ships far more than a music player needs; naming the modules
            // keeps the bundled runtime small enough to copy around.
            includeAllModules = false
            modules("java.instrument", "java.management", "jdk.unsupported", "java.naming")

            windows {
                menuGroup = "PottyFi"
                // Stable so upgrades replace rather than install alongside.
                upgradeUuid = "6f1a4c2e-8d3b-4f77-9a1e-2b5c7d8e9f01"
                shortcut = true
                dirChooser = true
                iconFile.set(project.file("src/main/resources/pottyfi.ico"))
            }
        }
    }
}
