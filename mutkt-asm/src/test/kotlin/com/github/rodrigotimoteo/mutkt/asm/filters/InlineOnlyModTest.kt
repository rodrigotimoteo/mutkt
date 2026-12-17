package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.Operators
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

// kotlinc copies `mod` of every number type into the caller with the caller's line and no marker.
class InlineOnlyModTest {
    private val file =
        compileKotlin(
            """
            fun int(a: Int, b: Int): Int = a.mod(b)
            fun long(a: Long, b: Long): Long = a.mod(b)
            fun longByInt(a: Long, b: Int): Int = a.mod(b)
            fun byte(a: Byte, b: Byte): Byte = a.mod(b)
            fun short(a: Short, b: Short): Short = a.mod(b)
            fun double(a: Double, b: Double): Double = a.mod(b)
            fun float(a: Float, b: Float): Float = a.mod(b)
            fun intConst(a: Int): Int = a.mod(2)
            fun intBig(a: Int): Int = a.mod(100000)
            fun longConst(a: Long): Long = a.mod(16L)
            fun byteConst(a: Byte): Byte = a.mod(3.toByte())
            fun shortConst(a: Short): Short = a.mod(300.toShort())
            fun doubleConst(a: Double): Double = a.mod(2.0)
            fun floatConst(a: Float): Float = a.mod(2.5f)
            fun plusOne(a: Int, b: Int): Int = a.mod(b) + 1
            fun plusOneLong(a: Long, b: Long): Long = a.mod(b) + 1L
            fun rem(a: Int, b: Int): Int = a % b
            fun handWritten(a: Int, b: Int): Int {
                val r = a % b
                return r + (b and (((r xor b) and (r or -r)) shr 31))
            }
            """.trimIndent(),
        ).getValue("SourceKt")

    private fun sites(method: String) =
        Operators.all
            .flatMap { op ->
                discover(file, op).filter { it.methodName == method }.map { "${op.id} ${it.description}" }
            }.filterNot { it.startsWith("return-vals") || it.startsWith("extreme") }

    @Test
    fun `mod of any number type leaves no site`() {
        listOf(
            "int",
            "long",
            "longByInt",
            "byte",
            "short",
            "double",
            "float",
            "intConst",
            "intBig",
            "longConst",
            "byteConst",
            "shortConst",
            "doubleConst",
            "floatConst",
        ).forEach {
            // The divisor the user wrote is a site of its own.
            assertEquals(emptyList<String>(), sites(it).filterNot { s -> s.startsWith("constants") }, it)
        }
    }

    @Test
    fun `the user's own arithmetic on the same line is still mutated`() {
        assertEquals(listOf("arithmetic iadd -> isub", "constants 1 -> 2", "constants 1 -> 0"), sites("plusOne"))
        assertEquals(listOf("arithmetic ladd -> lsub"), sites("plusOneLong").filterNot { it.startsWith("constants") })
    }

    @Test
    fun `a remainder or a hand-written copy of the body keeps its sites`() {
        assertEquals(listOf("arithmetic irem -> imul"), sites("rem"))
        assertEquals(
            listOf("arithmetic irem -> imul", "arithmetic iadd -> isub", "remove-negation ineg -> removed"),
            sites("handWritten"),
        )
    }
}
