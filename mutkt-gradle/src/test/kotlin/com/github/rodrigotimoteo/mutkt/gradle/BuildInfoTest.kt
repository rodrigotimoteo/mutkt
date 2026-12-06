package com.github.rodrigotimoteo.mutkt.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BuildInfoTest {
    @Test
    fun `the plugin knows the version it was built as`() {
        assertEquals(System.getProperty("mutkt.pluginVersion"), BuildInfo.read().version)
    }

    @Test
    fun `the commit is a git hash from a checkout and null without one`() {
        val commit = BuildInfo.read().commit

        assertTrue(commit == null || Regex("[0-9a-f]{7,40}").matches(commit), "commit: $commit")
    }
}
