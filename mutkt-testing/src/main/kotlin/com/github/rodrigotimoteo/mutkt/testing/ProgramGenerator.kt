@file:Suppress("MagicNumber")

package com.github.rodrigotimoteo.mutkt.testing

import kotlin.random.Random

private const val HEADER = """
package gen

enum class Color { RED, GREEN, BLUE }

sealed class Shape {
    data class Circle(val r: Int) : Shape()
    data class Square(val s: Int) : Shape()
    object Empty : Shape()
}

data class Pt(val x: Int, val y: Int)

object Util { fun clamp(v: Int, hi: Int) = if (v > hi) hi else v }
"""

/**
 * Source text of a small valid Kotlin program (package `gen`, class `Prog` with 1 to 4 methods) built from a fixed
 * grammar: the same [seed] always gives the same text.
 */
fun generateProgram(seed: Long): String {
    val gen = ProgramGenerator(Random(seed))
    val templates = gen.templates.shuffled(gen.random).take(gen.random.nextInt(1, 5))
    val members = templates.mapIndexed { index, template -> template("m$index") }
    return HEADER +
        "\nclass Prog {\n" +
        "    companion object { fun twice(x: Int) = x * 2 }\n\n" +
        "    private fun hof(x: Int, f: (Int) -> Int): Int = f(f(x))\n\n" +
        members.joinToString("\n\n") +
        "\n}\n"
}

private class ProgramGenerator(
    val random: Random,
) {
    private fun literal() = random.nextInt(0, 20)

    private fun nonZero() = random.nextInt(1, 10)

    private fun leaf() = if (random.nextBoolean()) listOf("a", "b").random(random) else literal().toString()

    fun int(depth: Int = 2): String {
        if (depth == 0 || random.nextInt(4) == 0) return leaf()
        val (left, right) = int(depth - 1) to int(depth - 1)
        return when (random.nextInt(5)) {
            0 -> "($left + $right)"
            1 -> "($left - $right)"
            2 -> "($left * $right)"
            3 -> "($left / ${nonZero()})"
            else -> "($left % ${nonZero()})"
        }
    }

    fun bool(depth: Int = 2): String {
        val compare = listOf("<", "<=", ">", ">=", "==", "!=").random(random)
        if (depth == 0 || random.nextInt(3) == 0) return "(${int(1)} $compare ${int(1)})"
        return when (random.nextInt(3)) {
            0 -> "(${bool(depth - 1)} && ${bool(depth - 1)})"
            1 -> "(${bool(depth - 1)} || ${bool(depth - 1)})"
            else -> "!${bool(depth - 1)}"
        }
    }

    // Shapes of kotlinc output with user-looking code (docs/corpus-bug-shapes.md): synthetic members.
    private val compilerGeneratedMembers: List<(String) -> String> =
        listOf(
            { n ->
                "interface Greeter_$n { fun hi(x: Int): Int = x + ${literal()} }\n\n" +
                    "class Impl_$n : Greeter_$n\n\n" +
                    "fun $n(a: Int, b: Int): Int = Impl_$n().hi(${int()}) + b"
            },
            { n ->
                "class Box_$n {\n" +
                    "    companion object { @JvmStatic fun k(x: Int) = x * ${nonZero()} + ${literal()} }\n}\n\n" +
                    "fun $n(a: Int, b: Int): Int = Box_$n.k(${int()}) + b"
            },
            { n ->
                "fun $n(a: Int, b: Int): Int {\n" +
                    "    var c by kotlin.properties.Delegates.observable(${literal()}) { _, _, v -> check(v == v) }\n" +
                    "    val w by lazy { ${int()} }\n" +
                    "    c = a + b\n    return c + w\n}"
            },
        )

    // Shapes where kotlinc copies a body into the caller.
    private val inlineCopies: List<(String) -> String> =
        listOf(
            { n ->
                "inline fun <T> pick_$n(c: Boolean, f: () -> T): T? = if (c) f() else null\n\n" +
                    "fun $n(a: Int, b: Int): Int = pick_$n(${bool()}) { ${int()} } ?: b"
            },
            { n ->
                "fun $n(a: Int, b: Int): Int =\n" +
                    "    a.coerceIn(0, ${literal() + 1}).let { it + b }.let { v -> v.mod(${nonZero()}) } +\n" +
                    "        ${int()}.mod(${nonZero()})"
            },
            { n ->
                "private val lock_$n = Any()\n\n" +
                    "fun $n(a: Int, b: Int): Int =\n" +
                    "    synchronized(lock_$n) {\n        if (${bool()}) return ${int()}\n        ${int()}\n    }"
            },
        )

    // Logger calls and the level guards around them.
    private val logCalls: List<(String) -> String> =
        listOf(
            { n ->
                "private val log_$n = java.util.logging.Logger.getLogger(\"gen.$n\")\n\n" +
                    "fun $n(a: Int, b: Int): Int {\n" +
                    "    log_$n.fine { \"a=\$a\" }\n" +
                    "    if (log_$n.isLoggable(java.util.logging.Level.FINE)) { log_$n.fine(\"b=\$b\") }\n" +
                    "    return ${int()}\n}"
            },
        )

    // Each template is a method (and what it needs) named by its argument; every one takes (a: Int, b: Int) first.
    val templates: List<(String) -> String> =
        listOf<(String) -> String>(
            { n -> "fun $n(a: Int, b: Int): Int = ${int()}" },
            { n -> "fun $n(a: Int, b: Int): Boolean = ${bool()}" },
            { n ->
                "fun $n(a: Int, b: Int): String =\n" +
                    "    if (${bool()}) \"x\$a-\${${int()}}\" else \"y\" + ${int()}"
            },
            { n ->
                "fun $n(a: Int, b: Int): Int = when (a % 3) { 0 -> ${int()}; 1 -> ${int()}; else -> ${int()} }"
            },
            { n ->
                "fun $n(a: Int, b: Int): Int {\n" +
                    "    val c = Color.values()[(a and 1) + (b and 1)]\n" +
                    "    return when (c) { Color.RED -> ${int()}; Color.GREEN -> ${int()}; Color.BLUE -> ${int()} }\n}"
            },
            { n ->
                "fun $n(a: Int, b: Int): Int {\n" +
                    "    val s: Shape =\n" +
                    "        if (${bool()}) Shape.Circle(a) else if (b > 3) Shape.Square(b) else Shape.Empty\n" +
                    "    return when (s) { is Shape.Circle -> s.r + ${int()}; is Shape.Square -> s.s * ${nonZero()}; " +
                    "Shape.Empty -> ${int()} }\n}"
            },
            { n ->
                "fun $n(a: Int, b: Int): Int {\n    var t = ${literal()}\n" +
                    "    for (i in 0 until (a % 5)) { t += ${int(1)} + i }\n" +
                    "    var j = b % 4\n    while (j > 0) { t -= ${int(1)}; j-- }\n    return t\n}"
            },
            { n ->
                "fun $n(a: Int, b: Int): Int {\n    val s: String? = if (${bool()}) null else \"v\$a\"\n" +
                    "    return (s?.length ?: ${int()}) + (s ?: \"zz\").length + (if (a > b) s!!.length else 0)\n}"
            },
            { n ->
                "fun $n(a: Int, b: Int): Int =\n" +
                    "    hof(${int()}) { it + ${int(1)} } - hof(b) { v -> v * ${nonZero()} }"
            },
            { n ->
                "fun $n(a: Int, b: Int): Int =\n" +
                    "    ${int()}.let { it + b }.also { check(it >= Int.MIN_VALUE) }.run { this * 2 }"
            },
            { n ->
                "private val lz$n: Int by lazy { ${literal()} + ${literal()} }\n\n" +
                    "fun $n(a: Int, b: Int): Int = lz$n + ${int()}"
            },
            { n ->
                "fun $n(a: Int, b: Int): Int =\n" +
                    "    Pt(a, b).copy(x = ${int()}).let { it.x + it.y + Util.clamp(a, ${literal()}) }"
            },
            { n -> "fun $n(a: Int, b: Int): Int = twice(${int()}) + Util.clamp(b, ${literal()})" },
            { n ->
                "fun $n(a: Int, b: Int): Int =\n    try { ${int()} / (b - ${literal()}) } " +
                    "catch (e: ArithmeticException) { ${int()} } finally { check(a == a) }"
            },
            { n -> "suspend fun $n(a: Int, b: Int): Int = ${int()}" },
        ) + compilerGeneratedMembers + inlineCopies + logCalls
}
