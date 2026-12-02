package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.operators.ReturnValsOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.objectweb.asm.tree.ClassNode

class SamWrappersTest {
    private val source =
        """
        import java.util.Comparator
        import java.util.function.*
        class V(val major: Int, val minor: Long, val d: Double)
        fun byMajor(): Comparator<V> = Comparator.comparingInt { it.major }
        fun byMinor(): Comparator<V> = Comparator.comparingLong { it.minor }
        fun byD(): Comparator<V> = Comparator.comparingDouble { it.d }
        fun empties(s: List<String>) = s.stream().filter { it.isEmpty() }.count()
        fun each(s: List<String>, out: MutableList<String>) = s.stream().forEach { out.add(it) }
        fun merge(m: HashMap<String, Int>) = m.merge("a", 1) { a, b -> a + b }
        fun inc(f: (Long) -> Long): LongUnaryOperator = LongUnaryOperator(f)
        fun sum(f: (Double, Double) -> Double): DoubleBinaryOperator = DoubleBinaryOperator(f)
        fun supply(f: () -> Int): IntSupplier = IntSupplier(f)
        fun run(f: () -> Unit): Runnable = Runnable(f)
        fun forward(): ((Int) -> Int, Int) -> Int = { f, x -> f(x) }
        class Holder(val k: Int) {
            fun cmp(): Comparator<V> = Comparator.comparingInt { it.major + k }
        }
        """.trimIndent()

    // What kotlinc writes for each SAM conversion above: Function0 to Function2, boxed long/double parameters, and
    // returns of every kind (unboxed, cast only, popped for void).
    private val wrappers =
        setOf(
            "(Lkotlin/jvm/functions/Function1;Ljava/lang/Object;)I",
            "(Lkotlin/jvm/functions/Function1;Ljava/lang/Object;)J",
            "(Lkotlin/jvm/functions/Function1;Ljava/lang/Object;)D",
            "(Lkotlin/jvm/functions/Function1;Ljava/lang/Object;)Z",
            "(Lkotlin/jvm/functions/Function1;Ljava/lang/Object;)V",
            "(Lkotlin/jvm/functions/Function2;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Integer;",
            "(Lkotlin/jvm/functions/Function1;J)J",
            "(Lkotlin/jvm/functions/Function2;DD)D",
            "(Lkotlin/jvm/functions/Function0;)I",
            "(Lkotlin/jvm/functions/Function0;)V",
        )

    private fun compiled(lambdas: String) =
        compileKotlin(source, kotlincArguments = listOfNotNull(lambdas.takeIf { it.isNotEmpty() }))

    private fun lambdaDescs(
        bytes: ByteArray,
        mutable: Boolean,
    ): Set<String> {
        val node = parse(bytes)
        val methods = if (mutable) node.mutableMethods(InlineTemplates(NoClasses)) else node.methods
        return methods.filter { "\$lambda\$" in it.name }.map { it.desc }.toSet()
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "-Xlambdas=class"])
    fun `SAM wrappers around a function value are not mutable`(lambdas: String) {
        val bytes = compiled(lambdas).getValue("SourceKt")

        val generated = lambdaDescs(bytes, mutable = false).filter { "functions/Function" in it }.toSet() - FORWARD
        assertEquals(wrappers, generated)
        assertEquals(emptySet<String>(), lambdaDescs(bytes, mutable = true) intersect wrappers)
    }

    // The user's forwarding lambda has the wrapper's instructions after the null check of its function parameter.
    @Test
    fun `lambda bodies stay mutable, also one that only calls its function parameter`() {
        val mutable = lambdaDescs(compiled("").getValue("SourceKt"), mutable = true)

        val bodies =
            setOf(
                "(LV;)I",
                "(LV;)J",
                "(LV;)D",
                "(Ljava/lang/String;)Z",
                "(Ljava/util/List;Ljava/lang/String;)Lkotlin/Unit;",
                "(Ljava/lang/Integer;Ljava/lang/Integer;)Ljava/lang/Integer;",
                FORWARD,
            )
        assertEquals(bodies, mutable)
    }

    // It has a wrapper's descriptor, body and line; only its variable names differ (a wrapper's are $tmp0, p0, ...).
    // Without variable names a wrapper cannot be told from that lambda, so both are skipped.
    @Test
    fun `without debug info a lambda capturing a function value is skipped like a wrapper`() {
        val node =
            parse(
                compileKotlin(
                    """
                    import java.util.function.IntUnaryOperator
                    fun capture(f: (Int) -> Int): IntUnaryOperator = IntUnaryOperator { x -> f(x) }
                    """.trimIndent(),
                ).getValue("SourceKt"),
            )
        node.methods.forEach { it.localVariables = null }

        assertEquals(
            emptyList<String>(),
            node.mutableMethods(InlineTemplates(NoClasses)).map { it.name }.filter {
                "\$lambda\$" in
                    it
            },
        )
    }

    @Test
    fun `a lambda capturing a function value stays mutable`() {
        val bytes =
            compileKotlin(
                """
                import java.util.function.IntUnaryOperator
                fun capture(f: (Int) -> Int): IntUnaryOperator = IntUnaryOperator { x -> f(x) }
                fun convert(f: (Int) -> Int): IntUnaryOperator = IntUnaryOperator(f)
                """.trimIndent(),
            ).getValue("SourceKt")

        assertEquals(setOf("(Lkotlin/jvm/functions/Function1;I)I"), lambdaDescs(bytes, mutable = false))
        assertEquals(
            listOf("capture\$lambda\$0"),
            parse(bytes).mutableMethods(InlineTemplates(NoClasses)).map { it.name }.filter { "\$lambda\$" in it },
        )
    }

    @Test
    fun `return-vals finds a primitive SAM lambda once, in its body`() {
        val classes = compiled("")
        val sites =
            listOf("SourceKt", "Holder").flatMap { name ->
                discover(classes.getValue(name), ReturnValsOperator).filter { "\$lambda\$" in it.methodName }
            }

        assertEquals(
            listOf("(LV;)I", "(LV;)J", "(LV;)D", FORWARD, "(LHolder;LV;)I"),
            sites.map { it.descriptor },
        )
    }

    private val objects =
        """
        import java.util.concurrent.Callable
        import java.util.function.Supplier
        fun interface Foo { fun get(x: Int): String }
        fun fromValue(g: (Int) -> String): Foo = Foo(g)
        fun fromLambda(): Foo = Foo { it.toString() }
        fun supply(g: () -> String): Supplier<String> = Supplier(g)
        fun call(g: () -> String): Callable<String> = Callable(g)
        fun names(l: List<String>, g: (String) -> String) = l.stream().map(g).count()
        fun capture(g: (String) -> String): java.util.function.Function<String, String> =
            java.util.function.Function { x -> g(x) }
        fun bang(g: (String) -> String): java.util.function.Function<String, String> =
            java.util.function.Function { x -> g(x) + "!" }
        fun trimmed(g: (String) -> String): java.util.function.Function<String, String> =
            java.util.function.Function { x -> g(x).trim() }
        fun text(g: () -> Any): Supplier<String> = Supplier { g().toString() }
        """.trimIndent()

    private fun mutableLambdas(node: ClassNode) =
        node
            .mutableMethods(InlineTemplates(NoClasses))
            .filter { "\$lambda\$" in it.name }
            .map { it.name.substringBefore('$') }
            .sorted()

    // kotlinc casts the result of invoke to the object type the SAM returns and adds nothing else.
    @Test
    fun `a wrapper that returns an object is skipped like one that returns a primitive`() {
        val node = parse(compileKotlin(objects).getValue("SourceKt"))

        val wrappers = node.methods.filter(::isSamWrapper)
        assertEquals(setOf("supply", "call", "names"), wrappers.map { it.name.substringBefore('$') }.toSet())
        assertEquals(
            setOf(
                "(Lkotlin/jvm/functions/Function0;)Ljava/lang/String;",
                "(Lkotlin/jvm/functions/Function1;Ljava/lang/Object;)Ljava/lang/String;",
            ),
            wrappers.map { it.desc }.toSet(),
        )
        assertEquals(listOf("bang", "capture", "fromLambda", "text", "trimmed"), mutableLambdas(node))
    }

    // A conversion is a cast or boxing: String.valueOf (what `toString()` on Any calls), a concatenation or a trim is
    // work of the lambda, so it stays even when the locals that would name it are gone. `capture` stays too: kotlinc
    // null-checks its non-null parameter, which a wrapper does not.
    @Test
    fun `a lambda with work of its own stays mutable, also without debug info`() {
        val node = parse(compileKotlin(objects).getValue("SourceKt"))
        node.methods.forEach { it.localVariables = null }

        assertEquals(listOf("bang", "capture", "fromLambda", "text", "trimmed"), mutableLambdas(node))
    }

    @Test
    fun `a fun interface gets an adapter class and no wrapper in the file class`() {
        val classes = compileKotlin(objects)
        val adapters = classes.filterKeys { "\$sam\$" in it }

        assertEquals(1, adapters.size, "${adapters.keys}")
        assertEquals(
            emptyList<String>(),
            parse(
                adapters.values.single(),
            ).mutableMethods(InlineTemplates(NoClasses)).map {
                it.name
            },
        )
        assertEquals(false, parse(classes.getValue("SourceKt")).methods.any { it.name.startsWith("fromValue\$lambda") })
    }

    private companion object {
        const val FORWARD = "(Lkotlin/jvm/functions/Function1;I)I"
    }
}
