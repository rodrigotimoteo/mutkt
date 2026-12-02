package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.Opcodes.ACC_STATIC
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.LineNumberNode

class StaticForwardersTest {
    private val classes =
        compileKotlin(
            """
            class Api {
                companion object {
                    @JvmStatic
                    fun versionedPath(path: String): String = "v1/" + path

                    @JvmStatic
                    fun mix(a: Int, b: Long, c: Double, s: String): Long = a + b + c.toLong() + s.length

                    @JvmStatic
                    fun log(n: Int) { println(n) }

                    @JvmStatic
                    val label: String get() = "api"

                    const val VERSION = 3
                    @JvmField val field = 1
                }
                fun plain(n: Int): Int = n + 1
            }
            interface Contract {
                companion object Named {
                    @JvmStatic
                    fun make(n: Int): Int = n * 2
                }
            }
            object Registry {
                @JvmStatic
                fun lookup(key: String): Int = key.length
            }
            fun outside(n: Int): Int = Api.mix(n, 1L, 2.0, "x").toInt()
            fun other(n: Int): Int = n + 1
            """.trimIndent(),
        )

    private fun node(className: String) = ClassNode().also { ClassReader(classes.getValue(className)).accept(it, 0) }

    private fun sites(
        className: String,
        prefix: String,
        bytes: ByteArray = classes.getValue(className),
    ) = Operators.all
        .flatMap { discover(bytes, it) }
        .map { it.methodName + it.descriptor }
        .filter { it.startsWith(prefix) }
        .toSet()

    // Without this the tests below would pass for any shape of class. kotlinc puts the declaration's line on the return
    // (older compilers write no line), so the rule must not depend on lines.
    private fun hasStatic(
        className: String,
        name: String,
    ) = node(className).methods.any { it.name == name && it.access and ACC_STATIC != 0 }

    @Test
    fun `the outer static forwarding to a companion function has no sites`() {
        listOf("versionedPath", "mix", "log", "getLabel").forEach {
            assertTrue(hasStatic("Api", it), it)
            assertEquals(emptySet<String>(), sites("Api", it), it)
        }
        assertTrue(hasStatic("Contract", "make"))
        assertEquals(emptySet<String>(), sites("Contract", "make"))
    }

    @Test
    fun `the companion function keeps its sites`() {
        listOf("versionedPath", "mix", "log", "getLabel").forEach {
            assertTrue(sites("Api\$Companion", it).isNotEmpty(), it)
        }
        assertTrue(sites("Contract\$Named", "make").isNotEmpty())
    }

    // An object's @JvmStatic function is a single static method holding the code, not a forwarder.
    @Test
    fun `an object static function keeps its sites`() {
        assertTrue(sites("Registry", "lookup").isNotEmpty())
    }

    @Test
    fun `a static method that does more than forward keeps its sites`() {
        assertTrue(sites("Api", "plain").isNotEmpty())
        assertTrue(sites("SourceKt", "other").isNotEmpty())
    }

    @Test
    fun `the forwarder has no sites without its line either`() {
        val api = node("Api")
        api.methods
            .single { it.name == "versionedPath" }
            .instructions
            .removeAll { it is LineNumberNode }
        assertEquals(emptySet<String>(), sites("Api", "versionedPath", api.toBytes()))
        assertTrue(sites("Api", "plain", api.toBytes()).isNotEmpty())
    }

    // The same call without line numbers: it reads another class's companion, so it is not that class's forwarder.
    @Test
    fun `a lineless static reading the companion of another class keeps its sites`() {
        val source = node("SourceKt")
        source.methods
            .single { it.name == "outside" }
            .instructions
            .removeAll { it is LineNumberNode }
        assertTrue(sites("SourceKt", "outside", source.toBytes()).isNotEmpty())
    }
}
