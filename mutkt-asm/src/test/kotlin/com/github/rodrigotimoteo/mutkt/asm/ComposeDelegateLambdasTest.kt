package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.operators.ExtremeOperator
import com.github.rodrigotimoteo.mutkt.asm.operators.VoidMethodCallsOperator
import com.github.rodrigotimoteo.mutkt.testing.compileCompose
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

// A lambda that only writes a local delegated property calls the extracted accessor; it is not that accessor.
class ComposeDelegateLambdasTest {
    private val file =
        compileCompose(
            """
            import androidx.compose.runtime.*
            @Composable fun Button(onClick: () -> Unit) { onClick() }
            @Composable fun Screen() {
                var expanded by remember { mutableStateOf(false) }
                Button(onClick = { expanded = false })
            }
            @Composable fun Param(open: MutableState<Boolean>) {
                var shown by open
                Button { shown = false }
            }
            fun plain() {
                var count by mutableStateOf(1)
                val reset = { count = 0 }
                val runnable = Runnable { count = 0 }
                reset()
                runnable.run()
            }
            fun direct(state: MutableState<Boolean>): () -> Unit = { state.value = false }
            """.trimIndent(),
        ).getValue("SourceKt")

    private fun lambdas(operator: Operator) =
        discover(file, operator)
            .filter { "\$lambda\$" in it.methodName }
            .map { it.methodName.substringBefore('$') }
            .sorted()

    @Test
    fun `a lambda that only writes a delegated local keeps its sites`() {
        val expected = listOf("Param", "Screen", "direct", "plain", "plain")

        assertEquals(expected, lambdas(ExtremeOperator))
        assertEquals(expected - "direct", lambdas(VoidMethodCallsOperator) - "direct")
    }
}
