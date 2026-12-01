package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import java.util.zip.ZipFile

class BundledPlatformTest {
    @TempDir
    lateinit var dir: File

    private val platformDir by lazy { dir.resolve("platform") }

    private fun bundled() = engineClasspath(platformDir).filter { it.startsWith(platformDir.toPath()) }

    @Test
    fun `the child classpath holds the bundled platform and vintage engine`() {
        val jars = bundled()
        val classes =
            jars.flatMap { jar ->
                ZipFile(jar.toFile()).use { zip -> zip.entries().toList().map { it.name } }
            }
        val expected =
            listOf(
                "org/junit/platform/launcher/core/LauncherFactory.class",
                "org/junit/platform/engine/TestEngine.class",
                "org/junit/platform/commons/JUnitException.class",
                "org/opentest4j/AssertionFailedError.class",
                "org/junit/vintage/engine/VintageTestEngine.class",
            )
        assertTrue(classes.containsAll(expected), jars.toString())
    }

    @Test
    fun `an identical copy is kept and a different one replaced`() {
        val (kept, stale) = bundled()
        val old = FileTime.fromMillis(0)
        Files.setLastModifiedTime(kept, old)
        val original = Files.readAllBytes(stale)
        Files.write(stale, byteArrayOf(1))
        bundled()
        assertEquals(old, Files.getLastModifiedTime(kept))
        assertTrue(Files.readAllBytes(stale).contentEquals(original))
    }

    @Test
    fun `a copy that cannot be written fails naming its path`() {
        platformDir.writeText("not a directory")
        val error = assertThrows<GradleException> { bundled() }
        assertTrue(platformDir.path in error.message.orEmpty(), error.message)
    }

    @Test
    fun `the jar's notice names every bundled jar`() {
        val notice =
            MutKtPlugin::class.java.classLoader
                .getResources("META-INF/NOTICE")
                .toList()
                .map { it.readText() }
                .single { it.startsWith("MutKt") }
        assertEquals(emptyList<String>(), bundledJars.filterNot(notice::contains))
    }
}
