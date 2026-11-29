package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StagedClasspathTest {
    @TempDir
    lateinit var dir: File

    private val main = Path.of("/mutkt/classes")
    private val test = Path.of("/mutkt/test-classes")

    private fun files(vararg paths: String) = paths.map(::File)

    private fun jar(
        name: String,
        vararg entries: String,
    ) = File(dir, name).apply {
        ZipOutputStream(outputStream()).use { zip -> entries.forEach { zip.putNextEntry(ZipEntry(it)) } }
    }

    @Test
    fun `on Android the main copy stands before the jar the test task reads the main classes from`() {
        val config = File(dir, "config").apply { mkdirs() }
        val rJar = jar("R.jar", "demo/R.class")
        val testClasses = File(dir, "test-classes").apply { resolve("demo").mkdirs() }
        val testResources = File(dir, "test-resources").apply { mkdirs() }
        val mainJar = jar("classes.jar", "demo/R.class", "demo/Gate.class")
        val library = jar("lib.jar", "lib/Lib.class")
        val copies =
            listOf(
                StagedCopy(main, files("/agp/jars/0.jar", "/agp/dirs").toSet(), "demo/Gate.class"),
                StagedCopy(test, setOf(testClasses), "demo/GateTest.class"),
            )
        assertEquals(
            listOf(
                config.toPath(),
                rJar.toPath(),
                test,
                testResources.toPath(),
                main,
                mainJar.toPath(),
                library.toPath(),
            ),
            stagedClasspath(listOf(config, rJar, testClasses, testResources, mainJar, library), copies),
        )
    }

    @Test
    fun `on the JVM the copies stand where their first root was and the other entries keep their order`() {
        val classpath =
            files(
                "/test/kotlin",
                "/test/java",
                "/test/res",
                "/main/kotlin",
                "/main/java",
                "/main/res",
                "/b.jar",
                "/a.jar",
            )
        val copies =
            listOf(
                StagedCopy(main, files("/main/kotlin", "/main/java", "/fixtures").toSet(), "a/B.class"),
                StagedCopy(test, files("/test/kotlin", "/test/java").toSet(), "a/BTest.class"),
            )
        assertEquals(
            listOf(test, Path.of("/test/res"), main, Path.of("/main/res"), Path.of("/b.jar"), Path.of("/a.jar")),
            stagedClasspath(classpath, copies),
        )
    }

    @Test
    fun `a copy's root is not taken for the entry holding the other copy's classes`() {
        val testClasses = File(dir, "test-classes").apply { resolve("demo").mkdirs() }
        testClasses.resolve("demo/Gate.class").writeBytes(byteArrayOf(1))
        val mainJar = jar("classes.jar", "demo/Gate.class")
        val copies =
            listOf(
                StagedCopy(main, files("/agp/dirs").toSet(), "demo/Gate.class"),
                StagedCopy(test, setOf(testClasses), "demo/Gate.class"),
            )
        assertEquals(
            listOf(test, main, mainJar.toPath()),
            stagedClasspath(listOf(testClasses, mainJar), copies),
        )
    }

    @Test
    fun `copies whose classes are in the same entry stand before it in their order`() {
        val both = jar("classes.jar", "demo/Gate.class", "demo/GateTest.class")
        val library = jar("lib.jar", "lib/Lib.class")
        val copies =
            listOf(
                StagedCopy(main, files("/main").toSet(), "demo/Gate.class"),
                StagedCopy(test, files("/test").toSet(), "demo/GateTest.class"),
            )
        assertEquals(
            listOf(library.toPath(), main, test, both.toPath()),
            stagedClasspath(listOf(library, both), copies),
        )
    }

    @Test
    fun `an unreadable jar fails with its path`() {
        val broken = File(dir, "broken.jar").apply { writeText("not a zip") }
        val copies = listOf(StagedCopy(main, files("/main").toSet(), "demo/Gate.class"))
        val error = assertThrows<GradleException> { stagedClasspath(listOf(broken), copies) }
        assertTrue(error.message!!.startsWith("Cannot read the classpath entry $broken"), error.message)
    }

    // The test JVMs put a copy that is not on the classpath first (see ForkSettings.classpath).
    @Test
    fun `a copy with no root and no class on the classpath is left out`() {
        val classpath = files("/test/kotlin", "/missing.jar", "/res")
        val copies =
            listOf(
                StagedCopy(main, files("/main/kotlin").toSet(), "a/B.class"),
                StagedCopy(test, files("/test/kotlin").toSet(), null),
            )
        assertEquals(listOf(test, Path.of("/missing.jar"), Path.of("/res")), stagedClasspath(classpath, copies))
    }
}
