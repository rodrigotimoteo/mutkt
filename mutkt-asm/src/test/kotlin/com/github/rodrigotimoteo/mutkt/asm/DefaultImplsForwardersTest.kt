package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.objectweb.asm.Opcodes.ACC_BRIDGE

class DefaultImplsForwardersTest {
    private val classes =
        compileKotlin(
            """
            interface Recovery {
                fun shouldRecover(code: Int, name: String, big: Long): Boolean = code > 0
                fun plain(): Boolean = true
            }
            class Holder {
                val anonymous = object : Recovery {}
                val overriding =
                    object : Recovery {
                        override fun plain(): Boolean = false
                    }
            }
            class Direct : Recovery
            class Calling : Recovery {
                override fun plain(): Boolean {
                    val x = 1
                    return super.plain() && x > 0
                }
            }
            """.trimIndent(),
            kotlincArguments = listOf("-Xjvm-default=disable"),
        )

    // kotlinc 2.4 flags the forwarder ACC_BRIDGE, which is skipped before the shape rule runs. The flag is cleared to
    // test the rule itself, for the compilers that do not set it.
    private fun sitesIn(className: String): Set<String> {
        val node = parse(classes.getValue(className))
        node.methods.forEach { it.access = it.access and ACC_BRIDGE.inv() }
        return Operators.all
            .flatMap { discover(node.toBytes(), it) }
            .map { it.methodName }
            .toSet()
    }

    @Test
    fun `only the default bodies in the interface keep their sites`() {
        assertEquals(setOf("shouldRecover", "plain"), sitesIn("Recovery\$DefaultImpls"))
    }

    @Test
    fun `forwarders of an object expression have no sites`() {
        assertEquals(emptySet<String>(), sitesIn("Holder\$anonymous\$1"))
    }

    @Test
    fun `an override the object writes keeps its sites, its forwarder does not`() {
        assertEquals(setOf("plain"), sitesIn("Holder\$overriding\$1"))
    }

    @Test
    fun `forwarders of a class have no sites`() {
        assertEquals(emptySet<String>(), sitesIn("Direct"))
    }

    @Test
    fun `an override with its own code keeps its sites`() {
        assertEquals(setOf("plain"), sitesIn("Calling"))
    }
}
