package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GeneratedAccessorsTest {
    private val classes =
        compileKotlin(
            """
            import kotlin.properties.Delegates
            class Props(val label: String?, var optional: Boolean, val n: Int) {
                val body: Int = 5
                val cached by lazy { "x" }
                var observed by Delegates.observable(1) { _, _, _ -> }
                val custom: Int get() = n + 1
                private val _items = mutableListOf<Int>()
                val items: List<Int> get() = _items
                fun name() = label
            }
            class Hidden {
                private val x by lazy { 1 }
                fun use() = x + 1
            }
            data class Point(val x: Int, val y: Int)
            object Single { val z = 1; var w = 2 }
            val top = 3
            var mutableTop = 4
            fun local(): Int {
                val twice by lazy { 2 }
                return twice + 1
            }
            interface Base { fun foo(): String? = "x"; val p: Int get() = 3 }
            interface Derived : Base
            """.trimIndent(),
        )

    private fun sitesIn(className: String) =
        Operators.all
            .flatMap { discover(classes.getValue(className), it) }
            .map { it.methodName }
            .toSet()

    @Test
    fun `getters and setters that only read or write their field have no sites`() {
        assertEquals(setOf("getCustom", "getItems", "name", "cached_delegate\$lambda\$0"), sitesIn("Props"))
        assertEquals(emptySet<String>(), sitesIn("Point"))
        assertEquals(emptySet<String>(), sitesIn("Single"))
    }

    @Test
    fun `top-level property accessors have no sites`() {
        // local$lambda$0 is the body of the lazy block, which is the user's.
        assertEquals(setOf("local", "local\$lambda\$0"), sitesIn("SourceKt"))
    }

    @Test
    fun `the accessors of a property delegate have no sites`() {
        val sites = sitesIn("Props")

        assertEquals(emptySet<String>(), sites intersect setOf("getCached", "getObserved", "setObserved"))
    }

    @Test
    fun `a method that reads a private delegate through its getter is the user's`() {
        assertEquals(true, "use" in sitesIn("Hidden"))
    }

    // kotlinc writes into Derived$DefaultImpls a forwarder with no line for each default member Derived inherits.
    @Test
    fun `a DefaultImpls forwarder of an inherited default member has no sites`() {
        assertEquals(emptySet<String>(), sitesIn("Derived\$DefaultImpls"))
    }

    @Test
    fun `the default members and the DefaultImpls forwarders of their own interface keep their sites`() {
        assertEquals(setOf("foo", "getP"), sitesIn("Base"))
        assertEquals(setOf("foo", "getP"), sitesIn("Base\$DefaultImpls"))
    }
}
