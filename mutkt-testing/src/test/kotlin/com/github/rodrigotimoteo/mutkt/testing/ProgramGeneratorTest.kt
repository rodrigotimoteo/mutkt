package com.github.rodrigotimoteo.mutkt.testing

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ProgramGeneratorTest {
    private val seeds = (1L..60L)

    // The seeds GeneratedProgramsPropertyTest in mutkt-asm runs: every construct must occur in them.
    private val propertySeeds = (1L..40L)

    @Test
    fun `the same seed gives the same program and another seed another`() {
        assertEquals(generateProgram(7), generateProgram(7))
        assertTrue(seeds.map(::generateProgram).toSet().size > 45)
    }

    @Test
    fun `every program compiles with the real compiler`() {
        seeds.forEach { seed ->
            val classes = runCatching { compileKotlin(generateProgram(seed)) }
            assertTrue(classes.isSuccess, "seed $seed: ${classes.exceptionOrNull()}\n${generateProgram(seed)}")
            assertTrue("gen.Prog" in classes.getOrThrow())
        }
    }

    @Test
    fun `programs have one to four methods and together use every construct of the grammar`() {
        val programs = propertySeeds.map(::generateProgram)

        programs.forEach { assertTrue(Regex("""fun m\d""").findAll(it).count() in 1..4, it) }
        listOf(
            " + ",
            " - ",
            " * ",
            " / ",
            " % ",
            " <= ",
            " == ",
            " && ",
            " || ",
            "!(",
            "if (",
            "else",
            "when (",
            "is Shape.",
            "Color.RED",
            "for (",
            "while (",
            "String?",
            "?.",
            "?:",
            "!!",
            "\"x\$a",
            "hof(",
            ".let",
            ".also",
            ".run",
            "by lazy",
            ".copy(",
            "companion object",
            "Util.clamp",
            "try {",
            "catch",
            "suspend fun",
        ).forEach { construct -> assertTrue(programs.any { construct in it }, "no program uses $construct") }
    }

    // One entry per template of docs/corpus-bug-shapes.md that the generator emits.
    @Test
    fun `programs use every corpus bug shape`() {
        val programs = propertySeeds.map(::generateProgram)

        listOf(
            "interface Greeter_",
            "@JvmStatic",
            "Delegates.observable",
            "val w by lazy",
            "inline fun <T> pick_",
            ".coerceIn(",
            ".mod(",
            "synchronized(lock_",
            "Logger.getLogger",
            ".isLoggable(",
            ".fine {",
        ).forEach { construct -> assertTrue(programs.any { construct in it }, "no program uses $construct") }
    }
}
