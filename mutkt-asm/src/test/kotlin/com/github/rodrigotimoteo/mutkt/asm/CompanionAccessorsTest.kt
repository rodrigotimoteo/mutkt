package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.objectweb.asm.tree.LineNumberNode

class CompanionAccessorsTest {
    private val classes =
        compileKotlin(
            """
            class Settings {
                companion object {
                    val NAMES = listOf("a", "b")
                    val NULLABLE: String? = null
                    val LIMIT = 5
                    var counter = 0
                    var isReady = false
                    @JvmStatic val shared = listOf(1)
                    @JvmStatic var mode = "m"
                    const val CONST = 3
                    @JvmField val FIELD = 2
                    val next: Int get() = counter + 1
                    val label: String get() = "x"
                    var doubled = 0
                        set(v) { field = v * 2 }
                    val twice: Int get() = LIMIT
                    val computed: List<String> get() = NAMES.map { it + "!" }
                    lateinit var late: String
                    fun size() = NAMES.size
                }
            }
            class Other { companion object { val view: Int get() = Settings.LIMIT } }
            """.trimIndent(),
        )

    private fun sitesIn(
        className: String,
        bytes: ByteArray = classes.getValue(className),
    ) = Operators.all
        .flatMap { discover(bytes, it) }
        .map { it.methodName }
        .toSet()

    @Test
    fun `the getters and setters of companion properties have no sites`() {
        val sites = sitesIn("Settings\$Companion")

        val plain = setOf("getNAMES", "getNULLABLE", "getLIMIT", "getCounter", "setCounter", "isReady", "setReady")
        assertEquals(emptySet<String>(), sites intersect plain)
        assertEquals(emptySet<String>(), sites intersect setOf("getShared", "getMode", "setMode"))
    }

    // lateinit exposes its field, so its accessors read it directly and the getter throws when it is unset.
    @Test
    fun `a getter with a body of its own and the accessors of a lateinit property keep their sites`() {
        val sites = sitesIn("Settings\$Companion")

        assertEquals(
            setOf("getNext", "getLabel", "getTwice", "getComputed", "getLate", "setLate", "size", "setDoubled"),
            sites,
        )
    }

    @Test
    fun `a getter that reads another class's companion property keeps its sites`() {
        assertEquals(setOf("getView"), sitesIn("Other\$Companion"))
    }

    @Test
    fun `the accessor has no sites without line numbers either`() {
        val node = parse(classes.getValue("Settings\$Companion"))
        node.methods.forEach { m -> m.instructions.removeAll { it is LineNumberNode } }

        val sites = sitesIn("Settings\$Companion", node.toBytes())

        assertEquals(emptySet<String>(), sites intersect setOf("getNAMES", "getLIMIT", "setCounter", "isReady"))
        assertEquals(true, "getNext" in sites)
    }
}
