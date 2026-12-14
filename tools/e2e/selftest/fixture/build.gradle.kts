plugins {
    kotlin("jvm") version "2.1.10" apply false
    // Resolved only, never applied. With the init script adding MutKt to this classpath, Gradle's strict pin of
    // org.jetbrains:annotations to the embedded Kotlin (13.0) fails against the 23.0.0 that AGP 9.4 asks for. The set
    // comes from a public Android app; fewer plugins resolve cleanly.
    id("com.android.application") version "9.4.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.20" apply false
    id("com.google.dagger.hilt.android") version "2.60.1" apply false
    id("com.google.devtools.ksp") version "2.3.10" apply false
    id("io.github.elnix90.settings") version "1.4.2" apply false
    id("com.autonomousapps.dependency-analysis") version "3.19.2" apply false
}
