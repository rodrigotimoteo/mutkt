package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.asm.operators.ArithmeticOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Files
import java.nio.file.Path

// Stand-in with the shape of the library: inline reified members taking `noinline definition`.
private val KOIN_MODULE =
    """
    import org.koin.core.parameter.ParametersHolder
    import org.koin.core.scope.Scope

    typealias Definition<T> = Scope.(ParametersHolder) -> T
    class Instance<T>(val type: String, val definition: Definition<T>)
    class Module {
        val all = ArrayList<Instance<*>>()
        fun index(instance: Instance<*>) { all.add(instance) }
        inline fun <reified T> single(noinline definition: Definition<T>): Instance<T> {
            val instance = Instance(T::class.java.name, definition)
            index(instance)
            return instance
        }
        inline fun <reified T> factory(noinline definition: Definition<T>) = single(definition)
        inline fun <reified T> scoped(noinline definition: Definition<T>) = single(definition)
        inline fun <reified T> viewModel(
            qualifier: String? = null,
            createdAtStart: Boolean = false,
            noinline definition: Definition<T>,
        ) = single(definition)
        fun scope(name: String, declaration: ScopeDsl.() -> Unit) = ScopeDsl(this).declaration()
    }
    class ScopeDsl(val module: Module) {
        inline fun <reified T> scoped(noinline definition: Definition<T>) = module.single(definition)
    }
    object Dsl { fun module(declaration: Module.() -> Unit): Module = Module().apply(declaration) }
    """.trimIndent()

// The lambdas of Koin's registration functions only construct an instance; no test names them, so they are NO_COVERAGE.
class KoinDefinitionSkipRuleTest {
    // Stand-ins in Koin's packages.
    private fun koinOnClasspath(dir: Path) {
        val parts =
            listOf(
                "org.koin.core.scope" to "class Scope",
                "org.koin.core.parameter" to "class ParametersHolder",
                "org.koin.core.module" to KOIN_MODULE,
            )
        parts.forEach { (pkg, body) ->
            val compiled = compileKotlin("package $pkg\n$body", fileName = "Koin.kt", classpath = listOf(dir))
            compiled.forEach { (name, bytes) ->
                val file = dir.resolve(name.replace('.', '/') + ".class")
                Files.createDirectories(file.parent)
                Files.write(file, bytes)
            }
        }
    }

    private val source =
        """
        import org.koin.core.module.Dsl.module

        class Repo(val n: Int)
        class Svc(val r: Repo, val k: Int)
        fun base() = 10
        val appModule = module {
            val extra = base() + 7
            single { Repo(base() + 2) }
            factory { Svc(Repo(1), base() * 4) }
            scoped { Repo(base() - 3) }
            single { Repo(extra / 5) }
            viewModel("vm", true) { Repo(base() + 4) }
            single(definition = { Repo(base() * 6) })
            scope("s") { scoped { Repo(base() - 8) } }
        }
        fun other(x: Int) = x + 1
        """.trimIndent()

    // Declares its own Scope, ParametersHolder and registration functions in a package that is not Koin's.
    private val lookalike =
        """
        package app.di

        class Scope
        class ParametersHolder
        class Repo(val n: Int)
        class Module {
            fun <T> single(definition: Scope.(ParametersHolder) -> T) = definition
            fun <T> factory(definition: Scope.(ParametersHolder) -> T) = definition
        }
        fun base() = 10
        fun wiring() = Module().apply {
            single { Repo(base() + 2) }
            factory { Repo(base() * 4) }
        }
        """.trimIndent()

    private fun arithmeticLines(classes: Map<String, ByteArray>): Pair<List<Int>, Map<String, Int>> {
        val files = classes.map { ClassFile(it.key, it.value) }
        val generator = AsmMutantGenerator(::error) { null }
        val mutants = generator.discover(files, files).filter { it.operator == ArithmeticOperator.id }
        return mutants.mapNotNull { it.line }.sorted() to generator.skippedIn(classes.keys)
    }

    private fun lineOf(
        text: String,
        within: String = source,
    ) = within.lines().indexOfFirst { text in it } + 1

    @ParameterizedTest
    // indy: kotlinc 2 compiles a lambda to a method of its class; class: kotlinc 1.x compiles it to a class of its own.
    @ValueSource(strings = ["indy", "class"])
    fun `the lambdas of single, factory, scoped, viewModel and scope are skipped and the code around them is not`(
        lambdas: String,
        @TempDir dir: Path,
    ) {
        koinOnClasspath(dir)
        val classes = compileKotlin(source, classpath = listOf(dir), kotlincArguments = listOf("-Xlambdas=$lambdas"))

        val (lines, counts) = arithmeticLines(classes)

        // Every Repo(...) and Svc(...) arithmetic site is gone, also with leading parameters, a named argument, a
        // nested scope and a captured value (extra / 5).
        assertEquals(listOf(lineOf("val extra"), lineOf("fun other")), lines)
        // Counted per site of every default operator, so the number is not the arithmetic sites alone.
        assertTrue(counts.getValue("Koin definitions") > 0)
    }

    @ParameterizedTest
    @ValueSource(strings = ["indy", "class"])
    fun `a registration function of another package keeps the sites of its lambdas`(lambdas: String) {
        val classes = compileKotlin(lookalike, kotlincArguments = listOf("-Xlambdas=$lambdas"))

        val (lines, counts) = arithmeticLines(classes)

        assertEquals(listOf(lineOf("single {", lookalike), lineOf("factory {", lookalike)), lines)
        assertEquals(null, counts["Koin definitions"])
    }
}
