package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.gradle.AndroidBuild.Companion.JUPITER_JARS
import com.github.rodrigotimoteo.mutkt.gradle.AndroidBuild.Companion.REPOSITORIES
import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.GATE
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipFile

/** The test JVMs' classpath order on real AGP; run by `agpTest`. */
@Tag("agp")
class MutKtAndroidClasspathTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `the test JVMs search the unit-test task's classpath in its order, the copies where their classes were`() {
        val android = AndroidBuild(dir)
        android.setUp(
            """
            $REPOSITORIES
            android { testOptions { unitTests.all { useJUnitPlatform() } } }
            dependencies { testImplementation files($JUPITER_JARS) }
            tasks.register('printTestClasspath') {
                def classpath = tasks.named('testDebugUnitTest').map { it.classpath }
                doLast { classpath.get().each { println "unit test classpath: ${'$'}it" } }
            }
            """.trimIndent(),
        )
        android.write("src/main/java/demo/Gate.java", GATE)
        android.write("src/test/java/demo/GateTest.java", GATE_TEST)
        val runner = android.runner("printTestClasspath")
        val output = runner.withArguments(runner.arguments + listOf("mutkt", "--info")).build().output

        val unitTest = output.entries("unit test classpath: ")
        val launched = output.entries("  test classpath: ")
        val main = launched.indexOfFirst { it.endsWith(MAIN) }
        val test = launched.indexOfFirst { it.endsWith(TEST) }
        val dropped = unitTest - launched.toSet()
        // The test classes' directories give way to their copy, at the first one's place; nothing else moves.
        assertTrue(dropped.any { File(it, "demo/GateTest.class").isFile }, output)
        val beforeTestRoot = unitTest.getOrNull(unitTest.indexOf(dropped.first()) - 1)
        assertEquals(beforeTestRoot, launched.getOrNull(test - 1), output)
        assertEquals(unitTest - dropped.toSet(), launched.filterNot { it.endsWith(MAIN) || it.endsWith(TEST) }, output)
        // AGP builds the jar the test task reads the main classes from; the main copy stands just before it.
        assertEquals(unitTest.first { File(it).holds("demo/Gate.class") }, launched[main + 1], output)
    }

    private fun String.entries(prefix: String) =
        lines().filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }

    private fun File.holds(path: String) =
        if (isDirectory) resolve(path).isFile else isFile && ZipFile(this).use { it.getEntry(path) != null }

    private companion object {
        const val MAIN = " (main classes)"
        const val TEST = " (test classes)"

        val GATE_TEST =
            """
            package demo;
            import org.junit.jupiter.api.Assertions;
            import org.junit.jupiter.api.Test;
            public class GateTest {
                @Test void adult() { Assertions.assertTrue(new Gate().isAdult(30)); }
            }
            """.trimIndent()
    }
}
