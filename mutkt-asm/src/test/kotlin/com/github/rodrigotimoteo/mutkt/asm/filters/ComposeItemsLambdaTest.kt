package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.Operators
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.testing.compileCompose
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

// A stub of foundation's inline `items`: the caller's lambda is inlined into a composable lambda of its own.
class ComposeItemsLambdaTest {
    private val classes =
        compileCompose(
            """
            import androidx.compose.runtime.Composable
            class ItemScope
            class ListScope { fun items(count: Int, key: ((Int) -> Any)?, c: @Composable ItemScope.(Int) -> Unit) {} }
            inline fun <T> ListScope.items(
                items: List<T>,
                noinline key: ((T) -> Any)? = null,
                crossinline c: @Composable ItemScope.(T) -> Unit,
            ) = items(items.size, if (key != null) { i: Int -> key(items[i]) } else null) { c(items[it]) }
            @Composable fun Row(task: String, onClick: (String) -> Unit, onCheck: (Boolean) -> Unit) { onClick(task) }
            @Composable fun Column(content: ListScope.() -> Unit) { ListScope().content() }
            @Composable fun Plain(list: List<String>, onClick: (String) -> Unit, onCheck: (String, Boolean) -> Unit) {
                Column { items(list) { task -> Row(task, onClick) { onCheck(task, it) } } }
            }
            @Composable fun Guarded(list: List<String>, onClick: (String) -> Unit) {
                Column { items(list) { task -> if (task.isEmpty()) Row("none", onClick) {} } }
            }
            """.trimIndent(),
        )

    private fun inlined(function: String) =
        classes.filterKeys { "$function\$lambda" in it && "\$\$inlined\$items" in it }.values.single()

    private fun sites(function: String) =
        Operators.all
            .flatMap { discover(inlined(function), it) }
            .filter { it.methodName == "invoke" }
            .map { it.description }
            .sorted()

    @Test
    fun `the changed bits of an inlined items lambda are noise`() {
        assertEquals(
            listOf(
                "new SourceKt\$Plain\$1\$1\$1\$1\$1 -> null",
                "remove call SourceKt.Row",
            ),
            sites("Plain"),
        )
    }

    @Test
    fun `a user condition in the items lambda keeps its sites`() {
        assertEquals(
            listOf(
                "\"none\" -> \"\"",
                "ifeq -> ifne",
                "remove call SourceKt.Row",
            ),
            sites("Guarded"),
        )
    }
}
