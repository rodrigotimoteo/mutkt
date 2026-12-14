package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.util.GradleVersion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

class SupportedVersionsTest {
    @ParameterizedTest
    @ValueSource(strings = ["8.11-rc-1", "8.11", "8.11.1", "8.14.3", "9.0", "10.0"])
    fun `Gradle 8_11 and later gets no warning`(version: String) {
        assertNull(oldGradleWarning(GradleVersion.version(version)))
    }

    @ParameterizedTest
    @ValueSource(strings = ["7.6.4", "8.9", "8.10.2"])
    fun `older Gradle is warned about with the found and the supported version`(version: String) {
        assertEquals(
            "MutKt supports Gradle 8.11 or later and this build runs Gradle $version: it may work, but is unsupported",
            oldGradleWarning(GradleVersion.version(version)),
        )
    }

    @ParameterizedTest
    @CsvSource("8, 4, 0", "8, 13, 2", "9, 0, 0", "10, 0, 0")
    fun `AGP 8_4 and later is supported`(
        major: Int,
        minor: Int,
        micro: Int,
    ) {
        assertNull(unsupportedAgp(major, minor, micro, multiplatform = false))
    }

    // MutKt mutates a multiplatform module's JVM target, which needs nothing from AGP.
    @ParameterizedTest
    @CsvSource("7, 4, 2", "8, 3, 2")
    fun `older AGP is accepted in a Kotlin Multiplatform module`(
        major: Int,
        minor: Int,
        micro: Int,
    ) {
        assertNull(unsupportedAgp(major, minor, micro, multiplatform = true))
    }

    @ParameterizedTest
    @CsvSource("7, 4, 2", "8, 0, 2", "8, 3, 2")
    fun `older AGP is named with the minimum`(
        major: Int,
        minor: Int,
        micro: Int,
    ) {
        assertEquals(
            "MutKt requires Android Gradle plugin 8.4 or later, but this build uses $major.$minor.$micro",
            unsupportedAgp(major, minor, micro, multiplatform = false),
        )
    }
}
