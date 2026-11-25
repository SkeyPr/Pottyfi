// Plain Kotlin/JVM, not Kotlin Multiplatform.
//
// Everything in here is pure Kotlin plus kotlinx-serialization, Retrofit and OkHttp -
// all of which run unchanged on Android and on the desktop JVM. A KMP conversion would
// buy nothing and would mean restructuring an Android app that is in daily use.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    // 17, matching the Android module, for two reasons: :shared is consumed by an
    // app that compiles at 17, and jpackage - which builds the desktop installer -
    // ships in the JDK 17 toolchain Gradle already has. Nothing here needs 21.
    jvmToolchain(17)
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)
    implementation(libs.kotlinx.coroutines.core)
}
