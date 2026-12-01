package com.github.rodrigotimoteo.mutkt.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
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
}
