package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ClassStagingTest {
    @TempDir
    lateinit var dir: File

    // Staging only copies files, so the bytes need not be a class.
    private fun classFile(
        root: String,
        path: String,
        content: Byte = 1,
    ) = File(dir, "$root/$path").apply {
        parentFile.mkdirs()
        writeBytes(byteArrayOf(content))
    }

    @Test
    fun `merges the roots and records where each class came from`() {
        classFile("kotlin", "a/B.class")
        classFile("kotlin", "a/B\$1.class")
        classFile("java", "C.class")
        val kotlin = File(dir, "kotlin")
        val java = File(dir, "java")

        val staged = stage(setOf(kotlin, java, File(dir, "missing")), File(dir, "staged"))

        assertTrue(Files.isRegularFile(staged.dir.resolve("a/B.class")))
        assertTrue(Files.isRegularFile(staged.dir.resolve("C.class")))
        assertEquals(
            mapOf("a.B" to kotlin.toPath(), "a.B\$1" to kotlin.toPath(), "C" to java.toPath()),
            staged.origins,
        )
    }

    @Test
    fun `a class with the same bytes in two roots is staged once, from the first`() {
        classFile("instrumented", "a/B.class")
        classFile("kotlin", "a/B.class")
        val instrumented = File(dir, "instrumented")

        val staged = stage(setOf(instrumented, File(dir, "kotlin")), File(dir, "staged"))

        assertTrue(Files.isRegularFile(staged.dir.resolve("a/B.class")))
        assertEquals(mapOf("a.B" to instrumented.toPath()), staged.origins)
    }

    @Test
    fun `a class with different bytes in two roots fails the run`() {
        classFile("main", "a/B.class")
        classFile("other", "a/B.class", content = 2)

        val error =
            assertThrows<GradleException> { stage(setOf(File(dir, "main"), File(dir, "other")), File(dir, "staged")) }

        assertTrue("a/B.class is in both" in error.message.orEmpty(), error.message)
    }

    private fun jarWithE(): File {
        val jar = File(dir, "classes.jar")
        ZipOutputStream(jar.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("d/E.class"))
            zip.write(byteArrayOf(1))
            zip.closeEntry()
        }
        return jar
    }

    @Test
    fun `a class with the same bytes in a jar and a directory is staged once, from the first`() {
        val jar = jarWithE()
        classFile("kotlin", "d/E.class")
        val kotlin = File(dir, "kotlin")

        assertEquals(mapOf("d.E" to jar.toPath()), stage(setOf(jar, kotlin), File(dir, "a")).origins)
        assertEquals(mapOf("d.E" to kotlin.toPath()), stage(setOf(kotlin, jar), File(dir, "b")).origins)
    }

    @Test
    fun `a class unpacked from a jar comes from the jar`() {
        val jar = jarWithE()

        val staged = stage(setOf(jar), File(dir, "staged"))

        assertTrue(Files.isRegularFile(staged.dir.resolve("d/E.class")))
        assertEquals(mapOf("d.E" to jar.toPath()), staged.origins)
    }
}
