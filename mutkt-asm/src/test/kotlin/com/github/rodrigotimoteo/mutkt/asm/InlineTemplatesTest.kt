package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import com.github.rodrigotimoteo.mutkt.testing.loadAndInvoke
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.ClassNode
import java.nio.file.Files
import java.nio.file.Path

class InlineTemplatesTest {
    private val source =
        """
        interface Callback { fun call(x: Int): Int }
        inline fun callback(crossinline f: (Int) -> Int): Callback =
            object : Callback { override fun call(x: Int): Int = f(x) + x.let { it + 100 } }
        inline fun deferred(crossinline f: () -> Int): () -> Int = { f() + 1 }
        private inline fun hidden(crossinline f: () -> Int) = object : Callback { override fun call(x: Int) = f() + x }
        inline fun nested(crossinline f: () -> Int) =
            object : Callback {
                override fun call(x: Int) = object : Callback { override fun call(x: Int) = f() + x }.call(x + 1)
            }
        inline fun plain(k: Int) = object : Callback { override fun call(x: Int) = x + k }
        suspend inline fun suspended(crossinline f: () -> Int): Int {
            val g: suspend () -> Int = { f() + 5 }
            return g()
        }
        inline fun chained(crossinline f: (Int) -> Int) = callback { f(it) + 7 }
        internal inline fun scoped(crossinline f: (Int) -> Int) =
            object : Callback { override fun call(x: Int) = f(x) + x.let { it + 200 } }
        fun regular(k: Int) = object : Callback { override fun call(x: Int) = x + k }
        fun local(n: Int) = hidden { n + 3 }.call(2) + callback { it + n }.call(1) + scoped { it + n }.call(1)
        class Caller {
            fun use(n: Int) = callback { it + n }.call(n) + deferred { n + 2 }() + nested { n + 4 }.call(1) +
                chained { it + n }.call(1)
        }
        """.trimIndent()
    private val classes = compileKotlin(source)
    private val hierarchy = hierarchyOf(classes, NoClasses)
    private val templates =
        listOf("callback\$1", "deferred\$1", "hidden\$1", "nested\$1", "nested\$1\$call\$1", "plain\$1")
            .map { "SourceKt\$$it" } +
            classes.keys.filter { it.startsWith("SourceKt\$suspended\$") || it.startsWith("SourceKt\$scoped") }

    private fun sites(
        className: String,
        bytes: ByteArray = classes.getValue(className),
        lookup: Hierarchy = hierarchy,
    ) = Operators.all.flatMap { discover(bytes, it, hierarchy = lookup) }

    private fun additions(className: String) = discover(classes.getValue(className), ToyOperator, hierarchy = hierarchy)

    @Test
    fun `classes declared in an inline function have no sites`() {
        assertEquals(8, templates.size)
        assertEquals(templates.associateWith { 0 }, templates.associateWith { sites(it).size })
    }

    @Test
    fun `an object of a regular function keeps its sites`() {
        assertEquals(1, additions("SourceKt\$regular\$1").size)
        assertEquals(true, sites("SourceKt\$regular\$1").isNotEmpty())
    }

    @Test
    fun `a regenerated copy keeps only the lambda its caller passed`() {
        // it + n, n + 3, n + 2 and n + 4; the template's own sums, its let lambdas (it + 100, it + 200, the latter in
        // the internal, name-mangled scoped) and the lambda chained passes to callback (f(it) + 7) are not sites, nor
        // the outer object of nested (x + 1).
        val copies =
            listOf("SourceKt\$local\$\$inlined", "Caller\$use\$\$inlined").flatMap { prefix ->
                classes.keys.filter { it.startsWith(prefix) }
            }

        val expected = copies.associateWith { if (it.endsWith("nested\$1")) 0 else 1 }

        assertEquals(8, copies.size)
        assertEquals(expected, copies.associateWith { additions(it).size })
    }

    @Test
    fun `same-module callers of a crossinline template never load it`() {
        val regenerated = listOf("SourceKt\$hidden\$1", "SourceKt\$callback\$1") + templates.filter { "scoped" in it }

        // hidden: (5 + 3) + 2; callback: (1 + 5) + (1 + 100); scoped: (1 + 5) + (1 + 200).
        assertEquals(324, loadAndInvoke(classes - regenerated.toSet(), "SourceKt", "local", 5))
    }

    // Documented limits: the outer class must be known and carry its debug info (the inline marker is a local).
    @Test
    fun `without the outer class or its debug info a template keeps its sites`() {
        val stripped =
            parse(classes.getValue("SourceKt")).also { n -> n.methods.forEach { it.localVariables = null } }.toBytes()
        val noDebug = hierarchyOf(classes + ("SourceKt" to stripped), NoClasses)

        assertEquals(1, discover(classes.getValue("SourceKt\$plain\$1"), ToyOperator).size)
        assertEquals(
            1,
            discover(classes.getValue("SourceKt\$plain\$1"), ToyOperator, hierarchy = noDebug).size,
        )
    }

    // Malformed input: the walk along EnclosingMethod must end.
    @Test
    fun `classes declared in each other fail with their names`() {
        val loop =
            listOf("A" to "B", "B" to "A").associate { (name, outer) ->
                name to
                    ClassNode()
                        .apply {
                            version = Opcodes.V17
                            this.name = name
                            superName = "java/lang/Object"
                            outerClass = outer
                        }.toBytes()
            }

        val error =
            assertThrows<IllegalStateException> { InlineTemplates(loop::get).isTemplate(parse(loop.getValue("A"))) }

        assertEquals("Classes are declared in each other: A, B, A", error.message)
    }

    @Test
    fun `the generator lists and materializes no mutant of a template`() {
        val files = classes.map { (name, bytes) -> ClassFile(name, bytes) }
        val generator = AsmMutantGenerator(::error) { null }
        val mutants = generator.discover(files, files)

        assertEquals(emptyList<String>(), mutants.map { it.className }.filter { it in templates })
        assertEquals(true, mutants.any { it.className == "SourceKt\$regular\$1" })
        mutants.forEach { generator.materialize(it) }
    }

    @Test
    fun `a caller in another module never loads the template`(
        @TempDir dir: Path,
    ) {
        val lib =
            compileKotlin(
                """
                interface Cb { fun call(x: Int): Int }
                object Lib {
                    inline fun make(crossinline f: (Int) -> Int) = object : Cb { override fun call(x: Int) = f(x) + 1 }
                    inline fun plain(k: Int) = object : Cb { override fun call(x: Int) = x + k }
                }
                """.trimIndent(),
                fileName = "Lib.kt",
            )
        lib.forEach { (name, bytes) -> Files.write(dir.resolve("$name.class"), bytes) }
        val app =
            compileKotlin(
                "fun app(n: Int) = Lib.make { it * n }.call(3) + Lib.plain(n).call(10)",
                fileName = "App.kt",
                classpath = listOf(dir),
            )

        val templates = listOf("Lib\$make\$1", "Lib\$plain\$1")

        // Also the object capturing no lambda: only callers in Lib's own module would use it as it is.
        val counts = templates.associateWith { sites(it, lib.getValue(it), hierarchyOf(lib, NoClasses)).size }

        assertEquals(templates.associateWith { 0 }, counts)
        // (3 * 2) + 1 and 10 + 2.
        assertEquals(19, loadAndInvoke(lib - templates.toSet() + app, "AppKt", "app", 2))
    }
}
