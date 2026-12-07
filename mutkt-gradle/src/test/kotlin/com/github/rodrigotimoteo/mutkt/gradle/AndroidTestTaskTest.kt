package com.github.rodrigotimoteo.mutkt.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AndroidTestTaskTest {
    @Test
    fun `the default testTask is the variant's unit-test task`() {
        assertEquals("testDebugUnitTest", unitTestTaskName("debug"))
        assertEquals("testFreeDebugUnitTest", unitTestTaskName("freeDebug"))
    }

    @Test
    fun `a unit-test task of another variant is named with both fixes`() {
        assertEquals(
            "MutKt testTask 'testDebugUnitTest' runs the unit tests of variant 'debug', but variant is 'release': " +
                "set variant = 'debug' or testTask = 'testReleaseUnitTest'",
            otherVariantTestTask("testDebugUnitTest", "release", setOf("debug", "release")),
        )
    }

    @Test
    fun `the variant's own unit-test task and other Test tasks pass`() {
        val variants = setOf("debug", "release")

        assertNull(otherVariantTestTask("testReleaseUnitTest", "release", variants))
        assertNull(otherVariantTestTask("testH2", "release", variants))
    }

    @Test
    fun `no debug variant fails naming the variants with unit tests`() {
        val problem = variantProblem(null, emptyList(), mapOf("release" to true, "staging" to false))

        assertEquals(
            "MutKt found no variant of the debug build type; variants with unit tests: release. " +
                "Choose one in the build script, for example mutkt { variant = \"release\" }",
            problem,
        )
    }

    @Test
    fun `several debug variants name the example from the debug ones with unit tests`() {
        val variants = mapOf("fossRelease" to true, "fossDebug" to true, "playDebug" to false)

        assertEquals(
            "MutKt found several debug variants (fossDebug, playDebug); variants with unit tests: " +
                "fossDebug, fossRelease. " +
                "Choose one in the build script, for example mutkt { variant = \"fossDebug\" }",
            variantProblem(null, listOf("playDebug", "fossDebug"), variants),
        )
    }

    @Test
    fun `the example falls back to the first variant with unit tests, then to debug`() {
        assertTrue(
            variantProblem("nope", listOf("debug"), mapOf("b" to true, "a" to true))!!.endsWith("variant = \"a\" }"),
        )
        assertTrue(variantProblem("nope", emptyList(), emptyMap())!!.endsWith("variant = \"debug\" }"))
    }

    @Test
    fun `a usable variant is no problem`() {
        assertNull(variantProblem(null, listOf("debug"), mapOf("debug" to true)))
        assertEquals(
            "MutKt variant 'debug' has no unit tests; variants with unit tests: none. " +
                "Choose one in the build script, for example mutkt { variant = \"debug\" }",
            variantProblem("debug", listOf("debug"), mapOf("debug" to false)),
        )
    }
}
