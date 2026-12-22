// AGP 9 compiles Kotlin itself (built-in Kotlin). The Kotlin Gradle plugin on the classpath picks
// the Kotlin version, and the Compose compiler (for the Glance widgets) must match it.
buildscript {
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")
    }
}

plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
