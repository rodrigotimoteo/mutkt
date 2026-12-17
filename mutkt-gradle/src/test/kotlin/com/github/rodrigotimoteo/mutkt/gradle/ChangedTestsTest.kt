package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.report.FileSourceLookup
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

class ChangedTestsTest {
    @TempDir
    lateinit var dir: File

    private val sources by lazy { dir.resolve("src/test/kotlin").toPath() }

    private fun test(
        name: String,
        body: String = "@Test fun t() {}",
        written: Boolean = true,
    ): List<ClassFile> {
        val source = "package demo\nimport org.junit.jupiter.api.Test\nimport org.junit.jupiter.api.Nested\n$body"
        if (written) {
            sources
                .resolve("demo/$name.kt")
                .toFile()
                .apply { parentFile.mkdirs() }
                .writeText(source)
        }
        return compileKotlin(source, inheritClassPath = true, fileName = "$name.kt").map { (n, b) -> ClassFile(n, b) }
    }

    private fun changed(
        classes: List<ClassFile>,
        vararg files: String,
    ): Set<String> =
        changedTests(
            classes,
            FileSourceLookup(listOf(sources)),
            files.map { sources.resolve("demo/$it").real() }.toSet(),
        )

    @Test
    fun `a test class is changed when its source file is, and only then`() {
        val calc = test("CalcTest", "class CalcTest { @Test fun t() {} }")
        val gate = test("GateTest", "class GateTest { @Test fun t() {} }")

        assertEquals(setOf("demo.CalcTest"), changed(calc + gate, "CalcTest.kt"))
        assertEquals(emptySet<String>(), changed(calc + gate))
    }

    @Test
    fun `a nested class is changed with its outer class, and several classes of a file with each other`() {
        val nested = test("OuterTest", "class OuterTest { @Nested inner class Inner { @Test fun t() {} } }")
        val several = test("Many", "class AlphaTest { @Test fun t() {} }\nclass BetaTest { @Test fun t() {} }")

        assertEquals(setOf("demo.OuterTest", "demo.OuterTest\$Inner"), changed(nested + several, "OuterTest.kt"))
        assertEquals(setOf("demo.AlphaTest", "demo.BetaTest"), changed(nested + several, "Many.kt"))
    }

    @Test
    fun `a class whose file is not found, as a deleted test, is not changed`() {
        val gone = test("GoneTest", "class GoneTest { @Test fun t() {} }", written = false)

        assertEquals(emptySet<String>(), changed(gone, "GoneTest.kt"))
    }

    @Test
    fun `a renamed test file is changed under its new name only`() {
        fun git(vararg args: String) {
            val process = ProcessBuilder("git", "-c", "user.name=t", "-c", "user.email=t@example.com", *args)
            val code =
                process
                    .directory(dir)
                    .redirectErrorStream(true)
                    .start()
                    .waitFor()
            assertEquals(0, code, args.joinToString(" "))
        }
        val old = test("OldTest", "class OldTest { @Test fun t() {} }")
        val untouched = test("StayTest", "class StayTest { @Test fun t() {} }")
        git("init", "-q", "-b", "main")
        git("add", ".")
        git("commit", "-q", "-m", "base")
        git("mv", "src/test/kotlin/demo/OldTest.kt", "src/test/kotlin/demo/NewTest.kt")
        val renamed = test("NewTest", "class NewTest { @Test fun t() {} }", written = false)
        val files: Set<Path> = changedFiles(processGit(dir), "HEAD")
        val lookup = FileSourceLookup(listOf(sources))

        assertEquals(setOf("demo.NewTest"), changedTests(old + untouched + renamed, lookup, files))
    }
}
