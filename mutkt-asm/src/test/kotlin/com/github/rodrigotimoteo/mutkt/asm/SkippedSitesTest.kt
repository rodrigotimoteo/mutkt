package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SkippedSitesTest {
    // One generated shape of each kind next to code that stays; the operators are named so new ones change nothing.
    private val operators = setOf("non-void-method-calls", "empty-returns", "negate-conditionals")

    private val source =
        """
        import java.util.function.Supplier
        data class Point(val label: String, val x: Int)
        enum class Color { RED, GREEN }
        interface Repo { fun find(id: Int): String }
        class Delegating(r: Repo) : Repo by r
        fun supply(g: () -> String): Supplier<String> = Supplier(g)
        fun names(l: List<String>, g: (String) -> String) = l.stream().map(g).count()
        fun assertive(s: String?): String { assert(s != null); return s ?: "" }
        fun plain(): String = "kept"
        """.trimIndent()

    private var names = emptySet<String>()

    // Over every class of the last discovery.
    private val AsmMutantGenerator.skipped get() = skippedIn(names)

    private fun generate(
        code: String,
        ids: Set<String> = operators,
    ): Pair<AsmMutantGenerator, List<com.github.rodrigotimoteo.mutkt.domain.Mutant>> {
        val files =
            compileKotlin("import com.github.rodrigotimoteo.mutkt.annotations.SuppressMutations\n$code", true)
                .map { (name, bytes) -> ClassFile(name, bytes) }
        names = files.mapTo(HashSet()) { it.name }
        val generator = AsmMutantGenerator(ids, ::error) { null }
        return generator to generator.discover(files, files)
    }

    @Test
    fun `each rule counts the sites of the operators it left out, largest first`() {
        val skipped = generate(source).first.skipped

        assertEquals(
            mapOf(
                "data class members" to 8,
                "enum members" to 3,
                "SAM wrappers" to 2,
                "assertion guards" to 1,
                "forwarders" to 1,
                "property accessors" to 1,
            ),
            skipped,
        )
        assertEquals(skipped.entries.sortedByDescending { it.value }.map { it.value }, skipped.values.toList())
    }

    @Test
    fun `only the sites of the classes asked for are counted`() {
        val (generator, _) = generate(source)

        assertEquals(mapOf("enum members" to 3), generator.skippedIn(setOf("Color")))
        assertEquals(emptyMap<String, Int>(), generator.skippedIn(emptySet()))
    }

    // The operators' own site lists, before any filter or rule: a site is a mutant or counted under one rule.
    @Test
    fun `the mutants and the counts add up to the sites the operators find`() {
        val (generator, mutants) = generate(source)
        val classes = compileKotlin(source)
        val hierarchy = hierarchyOf(classes) { null }
        val found =
            classes.values.sumOf { bytes ->
                val node = parse(bytes)
                val info = node.info(hierarchy)
                node.methods.filter(::isMutable).sumOf { method ->
                    Operators.byId(operators).sumOf { it.sites(method, info).size }
                }
            }

        assertEquals(found, mutants.size + generator.skipped.values.sum())
    }

    @Test
    fun `a suppressed class does not count the sites it would have skipped`() {
        val code = source.replace("data class Point", "@SuppressMutations(reason = \"x\")\ndata class Point")

        assertEquals(null, generate(code).first.skipped["data class members"])
    }

    @Test
    fun `a run is counted again from scratch by the next discovery`() {
        val (generator, _) = generate(source)
        val files = compileKotlin("fun plain(): String = \"kept\"").map { (n, b) -> ClassFile(n, b) }

        generator.discover(files, files)
        names += files.map { it.name }

        assertEquals(emptyMap<String, Int>(), generator.skipped)
    }
}
