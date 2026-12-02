package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class KmpTargetTest {
    private fun fails(
        jvm: List<String>,
        others: List<String>,
        wanted: String?,
    ) = assertThrows(GradleException::class.java) { chooseJvmTarget(jvm, others, wanted) }.message

    @Test
    fun `the only JVM target is the default`() {
        assertEquals("jvm", chooseJvmTarget(listOf("jvm"), listOf("js", "linuxX64"), null))
    }

    @Test
    fun `a named JVM target is chosen among several`() {
        assertEquals("desktop", chooseJvmTarget(listOf("jvm", "desktop"), emptyList(), "desktop"))
    }

    @Test
    fun `several JVM targets without a choice are named`() {
        assertEquals(
            "MutKt found several JVM targets (desktop, jvm): set mutkt { target = '<name>' }",
            fails(listOf("jvm", "desktop"), emptyList(), null),
        )
    }

    @Test
    fun `no JVM target names the targets the project has`() {
        assertEquals(
            "MutKt needs a JVM target in the Kotlin Multiplatform plugin (native, JS and wasm are not supported); " +
                "this project's targets: js, linuxX64",
            fails(emptyList(), listOf("linuxX64", "js"), null),
        )
        assertEquals(
            "MutKt needs a JVM target in the Kotlin Multiplatform plugin (native, JS and wasm are not supported); " +
                "this project's targets: none",
            fails(emptyList(), emptyList(), null),
        )
    }

    @Test
    fun `a target that is not a JVM target or does not exist fails with the JVM targets`() {
        assertEquals(
            "MutKt target 'js' is not a JVM target (native, JS and wasm are not supported); JVM targets: jvm",
            fails(listOf("jvm"), listOf("js"), "js"),
        )
        assertEquals(
            "MutKt cannot find target 'nope'; JVM targets: desktop, jvm",
            fails(listOf("jvm", "desktop"), emptyList(), "nope"),
        )
    }
}
