package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.junit.platformEngines
import org.gradle.api.GradleException
import java.io.File

// Without this the baseline fork exits with JUnit's "No TestEngine ID matched" and nothing names the setting.
internal fun MutKtTask.checkEnginesRegistered() {
    val registered = platformEngines(testRuntimeClasspath.files.map(File::toPath))
    // An engine of unknown id is listed by class name, so ids cannot be compared; MutKt supplies the vintage engine.
    if (registered.any { '.' in it }) return
    val absent = (engines.get() - VINTAGE_ENGINE).sorted().filterNot { it in registered }
    if (absent.isEmpty()) return
    val found =
        when {
            registered.isEmpty() -> "registers no JUnit Platform engine"
            else -> "registers only ${registered.joinToString()}"
        }
    throw GradleException(
        "engines contains ${absent.joinToString()}, but the test runtime classpath $found: " +
            "remove it or add the engine",
    )
}

private const val VINTAGE_ENGINE = "junit-vintage"
