package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.tree.LineNumberNode

class DelegationForwardersTest {
    private val classes =
        compileKotlin(
            """
            import kotlinx.coroutines.flow.MutableStateFlow
            import kotlinx.coroutines.flow.StateFlow
            import kotlinx.coroutines.flow.asStateFlow
            interface Repo {
                suspend fun load(id: Long): Int
                val name: String
                var size: Int
                fun <T> pick(a: T, b: Double): T
                fun touch(x: Long, s: String)
                fun greet(): String = "hi"
            }
            class Fwd(r: Repo) : Repo by r {
                fun extra(x: Int) = x + 1
            }
            class Own(private val r: Repo) : Repo by r {
                override val name: String get() = r.name
                override fun greet(): String = r.name + "!"
            }
            class Names(list: List<String>) : List<String> by list
            class Bag(private val items: MutableList<Int>) : MutableList<Int> by items
            class Q<T>(state: MutableStateFlow<T?>) : StateFlow<T?> by state.asStateFlow()
            fun anonymous(r: Repo): Repo = object : Repo by r {}
            @JvmInline value class Ids(val ids: List<Int>) : List<Int> by ids
            interface Flag {
                fun flag(): Boolean
                companion object : Flag { override fun flag() = false }
            }
            class ByCompanion : Flag by Flag.Companion
            class ByClassField(private val d: Flag.Companion) : Flag by d {
                fun both(x: Int) = if (d.flag()) x else 0
            }
            """.trimIndent(),
            inheritClassPath = true,
        )

    private fun sitesIn(bytes: ByteArray) =
        Operators.all
            .flatMap { discover(bytes, it) }
            .map { it.methodName }
            .toSet()

    private fun sitesIn(className: String) = sitesIn(classes.getValue(className))

    @Test
    fun `forwarders to a delegate field have no sites`() {
        assertEquals(setOf("extra"), sitesIn("Fwd"))
    }

    @Test
    fun `forwarders to a delegate typed as a class or companion have no sites`() {
        assertEquals(emptySet<String>(), sitesIn("ByCompanion"))
    }

    @Test
    fun `a user method that calls a delegate typed as a class keeps its sites`() {
        assertEquals(setOf("both"), sitesIn("ByClassField"))
    }

    @Test
    fun `overrides the user writes in a delegating class keep their sites`() {
        assertEquals(setOf("getName", "greet"), sitesIn("Own"))
    }

    // getSize forwards to List.size, so the callee name is not compared. What stays are the stubs kotlinc adds to a
    // read-only collection (mutators that throw, toArray through CollectionToArray): they forward nothing. The
    // SequencedCollection stubs exist only when the compiling JDK is 21 or newer.
    @Test
    fun `collection forwarders have no sites and read-only stubs keep theirs`() {
        val stubs = setOf("add", "addAll", "remove", "removeAll", "retainAll", "clear", "set", "replaceAll", "sort")
        val sequencedStubs = setOf("addFirst", "addLast", "removeFirst", "removeLast")
        assertEquals(stubs + "toArray", sitesIn("Names") - sequencedStubs)
    }

    // removeAt forwards to List.remove.
    @Test
    fun `forwarders that box their arguments or cast their result have no sites`() {
        assertEquals(setOf("toArray"), sitesIn("Bag"))
    }

    @Test
    fun `forwarders of a generic interface with a suspend member have no sites`() {
        assertEquals(emptySet<String>(), sitesIn("Q"))
    }

    @Test
    fun `forwarders of an anonymous object have no sites`() {
        assertEquals(emptySet<String>(), sitesIn("SourceKt\$anonymous\$1"))
    }

    // Without debug info a forwarder cannot be told from the same call written by the user.
    @Test
    fun `without debug info forwarders keep their sites`() {
        val node = parse(classes.getValue("Fwd"))
        node.methods.forEach { m -> m.instructions.filterIsInstance<LineNumberNode>().forEach(m.instructions::remove) }

        assertTrue(sitesIn(node.toBytes()).containsAll(listOf("getName", "pick", "load")))
    }

    // Known gap: a value class forwards through static "-impl" methods that take the unboxed delegate.
    @Test
    fun `value class forwarders keep their sites`() {
        assertTrue("getSize-impl" in sitesIn("Ids"))
    }
}
