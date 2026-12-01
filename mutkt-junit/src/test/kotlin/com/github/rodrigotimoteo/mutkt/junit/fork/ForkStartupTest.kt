package com.github.rodrigotimoteo.mutkt.junit.fork

import com.github.rodrigotimoteo.mutkt.application.TestNameFilter
import com.github.rodrigotimoteo.mutkt.junit.CALC
import com.github.rodrigotimoteo.mutkt.junit.splitClasses
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class ForkStartupTest {
    @TempDir
    lateinit var dir: Path

    private fun parse(vararg lines: String) = parseLines(lines.toList() + "token=t")

    private fun parseLines(lines: List<String>) = ForkStartup.parse(Files.write(dir.resolve("startup"), lines))

    @Test
    fun `reads the directories and every classpath entry in order`() {
        val startup =
            parse("projectClassDir=/p", "testClassDir=/t", "", "classpath=/a.jar", "classpath=/b=c.jar", "engine=e")
        assertEquals(
            ForkStartup(
                Path.of("/p"),
                Path.of("/t"),
                listOf(Path.of("/a.jar"), Path.of("/b=c.jar")),
                listOf("e"),
                token = "t",
            ),
            startup,
        )
    }

    @Test
    fun `reads engines and tags in order, keeping tag expressions intact`() {
        val startup =
            parse(
                "projectClassDir=/p",
                "testClassDir=/t",
                "engine=junit-jupiter",
                "engine=junit-vintage",
                "includeTag=fast",
                "includeTag=a & b",
                "excludeTag=!slow",
            )
        assertEquals(listOf("junit-jupiter", "junit-vintage"), startup.engines)
        assertEquals(listOf("fast", "a & b"), startup.includeTags)
        assertEquals(listOf("!slow"), startup.excludeTags)
    }

    @Test
    fun `reads test class globs in order`() {
        val startup =
            parse(
                "projectClassDir=/p",
                "testClassDir=/t",
                "engine=e",
                "includeTest=a.**",
                "includeTest=b.*Test",
                "excludeTest=**Screenshot*",
            )
        assertEquals(listOf("a.**", "b.*Test"), startup.includeTests)
        assertEquals(listOf("**Screenshot*"), startup.excludeTests)
    }

    @Test
    fun `reads the Test task's filter patterns in order`() {
        val startup =
            parse(
                "projectClassDir=/p",
                "testClassDir=/t",
                "engine=e",
                "includeTestPattern=demo.*",
                "includeTestPattern=Calc*.adds",
                "excludeTestPattern=Screenshot*",
            )
        assertEquals(TestNameFilter(listOf("demo.*", "Calc*.adds"), listOf("Screenshot*")), startup.testNameFilter)
    }

    @Test
    fun `reads code sources by class name`() {
        val startup =
            parse("projectClassDir=/p", "testClassDir=/t", "engine=e", "codeSource=a.B=/c=d", "codeSource=E=/f")
        assertEquals(mapOf("a.B" to Path.of("/c=d"), "E" to Path.of("/f")), startup.codeSources)
    }

    @Test
    fun `rejects unknown keys, missing keys and malformed lines`() {
        assertThrows<IllegalArgumentException> {
            parse("projectClassDir=/p", "testClassDir=/t", "engine=e", "other=1")
        }
        assertThrows<IllegalArgumentException> { parse("projectClassDir=/p", "testClassDir=/t") }
        assertThrows<IllegalArgumentException> { parse("projectClassDir=/p") }
        assertThrows<IllegalArgumentException> {
            parse("projectClassDir=/p", "projectClassDir=/q", "testClassDir=/t", "engine=e")
        }
        assertThrows<IllegalArgumentException> { parse("projectClassDir") }
        assertThrows<IllegalArgumentException> {
            parseLines(
                listOf("projectClassDir=/p", "testClassDir=/t", "engine=e"),
            )
        }
    }

    @Test
    fun `the class directories keep their place on the classpath and go first when they are not on it`() {
        val (main, test, jar) = listOf(Path.of("/p"), Path.of("/t"), Path.of("/a.jar"))
        assertEquals(listOf(jar, test, main), loaderClasspath(main, test, listOf(jar, test, main)))
        assertEquals(listOf(main, jar, test), loaderClasspath(main, test, listOf(jar, test)))
        assertEquals(listOf(main, test, jar), loaderClasspath(main, test, listOf(jar)))
    }

    @Test
    fun `class files are named by binary name from nested directories`() {
        val calc = splitClasses(CALC).first.single().bytes
        Files.createDirectories(dir.resolve("a/b"))
        Files.write(dir.resolve("a/b/Calc.class"), calc)
        Files.write(dir.resolve("notes.txt"), byteArrayOf(1))
        assertEquals(listOf("a.b.Calc"), readClassFiles(dir).map { it.name })
    }
}
