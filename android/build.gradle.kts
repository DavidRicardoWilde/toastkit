plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    // Not applied: AGP 9 compiles Kotlin itself. Declared so the Kotlin Gradle plugin on
    // the build classpath matches the Compose compiler plugin's version.
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
