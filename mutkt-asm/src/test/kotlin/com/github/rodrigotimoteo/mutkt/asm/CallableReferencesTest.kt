package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.operators.NullReturnsOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.MethodNode

class CallableReferencesTest {
    private val source =
        """
        import java.util.ArrayDeque
        import java.util.function.*
        fun top(x: Int): Int = x + 1
        fun withDefault(a: Int, b: Int = 2) = a + b
        fun vararged(vararg xs: Int) = xs.sum()
        suspend fun susp(x: Int) = x + 2
        val topVal = 5
        var topVar = 6
        fun interface MyFun { fun run(x: Int): Int }
        class Foo(var p: Int) {
            fun bar(x: Int) = x * p
            fun unit(x: Int) { p = x + 1 }
            val q get() = p + 1
        }
        class Refs(private val queue: ArrayDeque<String>, var count: Int, val foo: Foo) {
            fun unbound(): (Int) -> Int = ::top
            fun bound(): (Int) -> Int = foo::bar
            fun member(): (Foo, Int) -> Int = Foo::bar
            fun remove(): (String) -> Boolean = queue::remove
            fun prop() = this::count
            fun topValRef() = ::topVal
            fun topVarRef() = ::topVar
            fun memberProp() = Foo::p
            fun memberVal() = Foo::q
            fun adaptedDefault(): (Int) -> Int = ::withDefault
            fun adaptedVararg(): (Int, Int) -> Int = ::vararged
            fun adaptedUnit(): (Int) -> Unit = foo::bar
            fun ctor(): (Int) -> Foo = ::Foo
            fun suspending(): suspend (Int) -> Int = ::susp
            fun funInterface(): ((Int) -> Int) -> MyFun = ::MyFun
            fun lambda(): (Int) -> Int = { top(it) * 2 }
        }
        class Sam(private val queue: ArrayDeque<String>, val foo: Foo) {
            fun topLevel(): IntUnaryOperator = IntUnaryOperator(::top)
            fun bound(): IntUnaryOperator = IntUnaryOperator(foo::bar)
            fun remove(): Predicate<String> = Predicate(queue::remove)
            fun member(): ToIntBiFunction<Foo, Int> = ToIntBiFunction(Foo::bar)
            fun unit(): IntConsumer = IntConsumer(foo::unit)
            fun wide(): LongUnaryOperator = LongUnaryOperator(Math::abs)
            fun max(): DoubleBinaryOperator = DoubleBinaryOperator(Math::max)
            fun lambda(): IntUnaryOperator = IntUnaryOperator { top(it) }
            fun local(x: Int): Int {
                fun twice(y: Int) = top(y)
                return twice(x)
            }
            fun localForward(f: Foo): Int {
                fun bar(x: Int) = f.bar(x)
                return bar(1)
            }
        }
        """.trimIndent()

    private val classes = compileKotlin(source)

    private fun sitesIn(bytes: ByteArray) =
        Operators.all
            .flatMap { discover(bytes, it) }
            .map { it.methodName }
            .toSet()

    private fun keys(methods: List<MethodNode>) = methods.map { it.name + it.desc }.toSet()

    // Their invoke, get and set are neither synthetic nor line-less, so only the class tells them apart.
    @Test
    fun `callable-reference classes have no mutable methods`() {
        val references = classes.mapValues { parse(it.value) }.filterValues { it.superName.startsWith(INTERNAL) }

        assertEquals(REFERENCE_BASES, references.values.map { it.superName.removePrefix(INTERNAL) }.toSet())
        assertTrue(references.values.all { node -> node.methods.any(::isMutable) })
        assertEquals(
            emptyList<String>(),
            references
                .filterValues {
                    it.mutableMethods(InlineTemplates(NoClasses)).isNotEmpty()
                }.keys
                .toList(),
        )
    }

    @Test
    fun `referenced members, the methods creating references and lambdas keep their sites`() {
        assertEquals(
            setOf("top", "withDefault", "vararged", "susp"),
            sitesIn(classes.getValue("SourceKt")),
        )
        assertTrue(sitesIn(classes.getValue("Foo")).containsAll(listOf("bar", "unit", "getQ")))
        assertTrue(
            sitesIn(classes.getValue("Refs")).containsAll(listOf("unbound", "remove", "prop", "lambda\$lambda\$0")),
        )
    }

    // kotlinc 2.4 converts a reference to a Java SAM through invokedynamic on a static "caller$name" forwarder, which
    // is not synthetic and has the reference's line; -Xlambdas does not change it.
    @ParameterizedTest
    @ValueSource(strings = ["", "-Xlambdas=class"])
    fun `forwarders of references converted to a Java SAM are not mutable`(lambdas: String) {
        val node =
            parse(compileKotlin(source, kotlincArguments = listOfNotNull(lambdas.ifEmpty { null })).getValue("Sam"))

        assertTrue(keys(node.methods.filter(::isMutable)).containsAll(FORWARDERS))
        assertEquals(emptySet<String>(), keys(node.mutableMethods(InlineTemplates(NoClasses))) intersect FORWARDERS)
    }

    // The lambda and the local functions have a forwarder's body, and the last one its name too, but they have lines
    // and name their own parameters where a forwarder's are p0, p1 and <this>.
    @Test
    fun `a lambda and a local function that only call another function stay mutable`() {
        val mutable = keys(parse(classes.getValue("Sam")).mutableMethods(InlineTemplates(NoClasses)))

        assertTrue(
            mutable.containsAll(listOf("lambda\$lambda\$0(I)I", "local\$twice(I)I", "localForward\$bar(LFoo;I)I")),
            mutable.toString(),
        )
    }

    // The forwarder is recognised by its code, so it needs neither lines nor local variable names.
    @Test
    fun `without debug info forwarders are not mutable either`() {
        val node = parse(classes.getValue("Sam"))
        node.methods.forEach { m ->
            m.localVariables = null
            m.instructions.filterIsInstance<LineNumberNode>().forEach(m.instructions::remove)
        }

        assertEquals(
            emptySet<String>(),
            keys(parse(node.toBytes()).mutableMethods(InlineTemplates(NoClasses))) intersect FORWARDERS,
        )
    }

    @Test
    fun `a reference to a dependency member has no sites and is counted`() {
        val source = "fun ref(): (java.util.concurrent.Callable<Any>) -> Any = java.util.concurrent.Callable<Any>::call"
        val reference =
            compileKotlin(source)
                .values
                .single { parse(it).superName.startsWith(INTERNAL) }
        val skipped = SkippedSites()

        assertEquals(emptyList<Found>(), discover(reference, NullReturnsOperator, skips = skipped))
        assertEquals(mapOf("generated classes" to 1), skipped.byRule())
    }

    private companion object {
        const val INTERNAL = "kotlin/jvm/internal/"
        val REFERENCE_BASES =
            setOf(
                "FunctionReferenceImpl",
                "AdaptedFunctionReference",
                "FunInterfaceConstructorReference",
                "PropertyReference0Impl",
                "MutablePropertyReference0Impl",
                "PropertyReference1Impl",
                "MutablePropertyReference1Impl",
            )
        val FORWARDERS =
            setOf(
                "topLevel\$top(I)I",
                "bound\$bar(LFoo;I)I",
                "remove\$remove(Ljava/util/ArrayDeque;Ljava/lang/String;)Z",
                "member\$bar(LFoo;I)I",
                "unit\$unit(LFoo;I)V",
                "wide\$abs(J)J",
                "max\$max(DD)D",
            )
    }
}
