package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.testing.compileCompose
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.ClassNode

class ComposeAccessorsTest {
    private val classes =
        compileCompose(
            """
            import androidx.compose.runtime.*
            @Composable fun Screen(): Boolean {
                var open by remember { mutableStateOf(false) }
                val items = remember { mutableStateOf(listOf(1)) }
                return open && items.value.isNotEmpty()
            }
            class Holder {
                var isFiltering by mutableStateOf(false)
                private var count by mutableStateOf(0)
                fun inc() { count++ }
                fun peek(s: State<Boolean>) = s.value
            }
            fun reads(s: State<Boolean>): () -> Boolean = { s.value }
            """.trimIndent(),
        )

    private fun methodsWithSites(className: String) =
        Operators.all
            .flatMap { discover(classes.getValue(className), it) }
            .map { it.methodName }
            .toSet()

    private fun methodNames(className: String) =
        ClassNode().also { ClassReader(classes.getValue(className)).accept(it, 0) }.methods.map { it.name }

    @Test
    fun `the accessors of a delegated property of a class have no sites`() {
        assertEquals(setOf("inc", "peek"), methodsWithSites("Holder"))
    }

    @Test
    fun `the accessors kotlinc extracts for a local delegated property have no sites`() {
        val methods = methodNames("SourceKt")
        val sites = methodsWithSites("SourceKt")

        assertTrue(methods.any { it.startsWith("Screen\$lambda") })
        assertEquals(emptyList<String>(), sites.filter { it.startsWith("Screen\$lambda") })
        assertTrue("Screen" in sites)
    }

    @Test
    fun `a user lambda that reads a State keeps its sites`() {
        assertTrue(methodsWithSites("SourceKt").any { it.startsWith("reads\$lambda") })
    }
}
