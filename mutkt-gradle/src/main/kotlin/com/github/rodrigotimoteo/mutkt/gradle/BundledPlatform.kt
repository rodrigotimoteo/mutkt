package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.junit.mutktClasspath
import org.gradle.api.GradleException
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

// Packed into the plugin jar by the build (bundledPlatform), version-free; META-INF/NOTICE names them too.
internal val bundledJars =
    listOf(
        "junit-platform-launcher",
        "junit-platform-engine",
        "junit-platform-commons",
        "opentest4j",
        "junit-vintage-engine",
    )

/** The child JVMs' own classpath: MutKt's code and the bundled JUnit Platform and vintage engine, copied into [dir]. */
internal fun engineClasspath(dir: File): List<Path> =
    mutktClasspath() + bundledJars.map { copyBundled(it, dir.toPath()) }

private fun copyBundled(
    name: String,
    dir: Path,
): Path {
    val jar = dir.resolve("$name.jar")
    val bytes =
        checkNotNull(MutKtPlugin::class.java.getResourceAsStream("platform/$name.jar")) { "No bundled $name" }
            .use { it.readBytes() }
    try {
        // An unchanged copy keeps its timestamp, so tools watching the directory see nothing new.
        if (Files.isRegularFile(jar) && Files.readAllBytes(jar).contentEquals(bytes)) return jar
        Files.createDirectories(dir)
        Files.write(jar, bytes)
    } catch (e: IOException) {
        throw GradleException("MutKt cannot copy its bundled $name to $jar: $e", e)
    }
    return jar
}
