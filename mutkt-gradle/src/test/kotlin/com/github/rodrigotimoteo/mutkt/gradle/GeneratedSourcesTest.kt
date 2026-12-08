package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.testing.compileJava
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class GeneratedSourcesTest {
    @TempDir
    lateinit var root: Path

    private val generated get() = root.resolve("build/generated")
    private val main get() = root.resolve("src/main/kotlin")

    private val repo = "package demo\n\nclass Repo {\n    fun count() = 2\n}\n"
    private val impl = "package demo\n\nclass Repo_Impl {\n    fun count() = 1\n\n    class Holder\n}\n"

    private val classes =
        (
            compileKotlin(repo, fileName = "Repo.kt") +
                compileKotlin(impl, fileName = "Repo_Impl.kt")
        ).map { ClassFile(it.key, it.value) }

    private fun write(path: Path) {
        Files.createDirectories(path.parent)
        Files.writeString(path, "// source\n")
    }

    @Test
    fun `classes compiled from a file under the generated root are generated, nested ones included`() {
        write(main.resolve("demo/Repo.kt"))
        write(generated.resolve("ksp/main/kotlin/demo/Repo_Impl.kt"))

        assertEquals(
            setOf("demo.Repo_Impl", "demo.Repo_Impl\$Holder"),
            generatedClasses(classes, listOf(generated), listOf(main)),
        )
    }

    @Test
    fun `a file that also resolves in the main sources is not generated`() {
        write(main.resolve("demo/Repo.kt"))
        write(main.resolve("demo/Repo_Impl.kt"))
        write(generated.resolve("source/kapt/main/demo/Repo_Impl.kt"))

        assertEquals(emptySet<String>(), generatedClasses(classes, listOf(generated), listOf(main)))
    }

    @Test
    fun `a same-named main file exempts the class, even when several share its name and a generated one does too`() {
        write(main.resolve("a/Repo.kt"))
        write(main.resolve("b/Repo.kt"))
        write(main.resolve("demo/Repo_Impl.kt"))
        write(generated.resolve("ksp/main/kotlin/demo/Repo.kt"))

        assertEquals(emptySet<String>(), generatedClasses(classes, listOf(generated), listOf(main)))
    }

    @Test
    fun `a generated file of the same name in another package does not count`() {
        write(generated.resolve("ksp/main/kotlin/other/Repo_Impl.kt"))

        assertEquals(emptySet<String>(), generatedClasses(classes, listOf(generated), listOf(main)))
    }

    @Test
    fun `no generated directory means no generated classes`() {
        assertEquals(emptySet<String>(), generatedClasses(classes, listOf(generated), listOf(main)))
    }

    @Test
    fun `classes compiled from the generated-src of the antlr and jooq plugins are generated`() {
        write(main.resolve("demo/Repo.kt"))
        write(root.resolve("build/generated-src/antlr/main/demo/Repo_Impl.kt"))

        assertEquals(
            setOf("demo.Repo_Impl", "demo.Repo_Impl\$Holder"),
            generatedClasses(classes, listOf(generated, root.resolve("build/generated-src")), listOf(main)),
        )
    }

    // The Koin compiler plugin names the file of a class it generates after the class.
    @Test
    fun `a class whose source file exists nowhere is generated`() {
        write(main.resolve("demo/Repo.kt"))

        assertEquals(
            setOf("demo.Repo_Impl", "demo.Repo_Impl\$Holder"),
            generatedClasses(classes, listOf(generated), listOf(main)),
        )
    }

    @Test
    fun `classes skipped because their Kotlin source is in no source directory are warned about by name`() {
        write(main.resolve("demo/Repo.kt"))
        val warnings = mutableListOf<String>()

        generatedClasses(classes, listOf(generated), listOf(main), warnings::add)

        assertEquals(
            listOf(
                "MutKt skips 2 classes whose Kotlin source file is in no source directory of the module: " +
                    "demo.Repo_Impl, demo.Repo_Impl\$Holder",
            ),
            warnings,
        )
    }

    @Test
    fun `a long list of skipped classes is cut after ten names`() {
        write(main.resolve("demo/Repo.kt"))
        val many =
            compileKotlin((1..12).joinToString("\n") { "class C${it + 10}" }, fileName = "Many.kt")
                .map { ClassFile(it.key, it.value) }
        val warnings = mutableListOf<String>()

        val skipped = generatedClasses(many, listOf(generated), listOf(main), warnings::add)

        assertEquals(12, skipped.size)
        assertEquals(
            "MutKt skips 12 classes whose Kotlin source file is in no source directory of the module: " +
                "C11, C12, C13, C14, C15, C16, C17, C18, C19, C20, and 2 more",
            warnings.single(),
        )
    }

    @Test
    fun `classes of a generated file are skipped without a warning`() {
        write(main.resolve("demo/Repo.kt"))
        write(generated.resolve("ksp/main/kotlin/demo/Repo_Impl.kt"))
        val warnings = mutableListOf<String>()

        generatedClasses(classes, listOf(generated), listOf(main), warnings::add)

        assertEquals(emptyList<String>(), warnings)
    }

    @Test
    fun `a Java class whose source file exists nowhere is mutated`() {
        write(main.resolve("demo/Repo.kt"))
        val java =
            compileJava("public class Elsewhere { public int one() { return 1; } }", "Elsewhere.java")
                .map { ClassFile(it.key, it.value) }

        assertEquals(emptySet<String>(), generatedClasses(java, listOf(generated), listOf(main)))
    }

    @Test
    fun `user code inlined from a library file keeps its class, generated code inlined is skipped`() {
        val lib = root.resolve("lib")
        Files.createDirectories(lib)
        compileKotlin(
            "interface Cb { fun call(): Int }\n" +
                "object Lib {\n" +
                "    inline fun make(crossinline f: () -> Int) = object : Cb { override fun call() = f() }\n}\n",
            fileName = "Lib.kt",
        ).forEach { (name, bytes) -> Files.write(lib.resolve("$name.class"), bytes) }

        fun caller(name: String) =
            compileKotlin(
                "class $name { fun run() = Lib.make { 1 + 1 }.call() }",
                fileName = "$name.kt",
                classpath = listOf(lib),
            ).map { ClassFile(it.key, it.value) }
        val user = caller("UserRepo")
        val gen = caller("GenRepo")
        write(main.resolve("UserRepo.kt"))
        write(generated.resolve("ksp/main/kotlin/GenRepo.kt"))

        assertEquals(2, gen.size)
        assertEquals(
            gen.map { it.name }.toSet(),
            generatedClasses(user + gen, listOf(generated), listOf(main)),
        )
    }

    @Test
    fun `a multifile facade whose source file is in the main sources is not generated`() {
        val facade =
            compileKotlin(
                "@file:JvmMultifileClass\n@file:JvmName(\"Facade\")\npackage demo\n\nfun answer() = 42\n",
                fileName = "Parts.kt",
            ).map { ClassFile(it.key, it.value) }
        write(main.resolve("demo/Parts.kt"))

        assertEquals(emptySet<String>(), generatedClasses(facade, listOf(generated), listOf(main)))
    }
}
