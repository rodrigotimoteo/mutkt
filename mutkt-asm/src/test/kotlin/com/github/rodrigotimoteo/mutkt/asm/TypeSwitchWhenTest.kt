package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.operators.WhenSwitchOperator
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.Opcodes.INVOKEDYNAMIC
import org.objectweb.asm.tree.InvokeDynamicInsnNode

class TypeSwitchWhenTest {
    // A sealed when compiled for JDK 21 becomes SwitchBootstraps.typeSwitch followed by a plain tableswitch.
    private val classes =
        compileKotlin(
            """
            sealed interface S
            class X(val v: Int) : S
            class Y : S
            fun d(s: S): Int = when (s) { is X -> s.v + 1; is Y -> 2 }
            """.trimIndent(),
            kotlincArguments = listOf("-Xwhen-expressions=indy", "-jvm-target=21"),
        )

    @Test
    fun `a sealed when compiled to typeSwitch gets branch mutants`() {
        val indy =
            parse(classes.getValue("SourceKt"))
                .methods
                .flatMap {
                    it.instructions
                }.filterIsInstance<InvokeDynamicInsnNode>()
        assertTrue(indy.any { it.opcode == INVOKEDYNAMIC && it.name == "typeSwitch" }, "fixture shapes")

        val sites = discover(classes.getValue("SourceKt"), WhenSwitchOperator).map { it.description }

        assertEquals(listOf("when case 0 -> default", "when case 1 -> default", "when default -> case 0"), sites)
    }
}
