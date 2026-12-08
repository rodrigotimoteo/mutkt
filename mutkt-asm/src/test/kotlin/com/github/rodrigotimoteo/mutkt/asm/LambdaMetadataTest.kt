package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.objectweb.asm.tree.AnnotationNode
import org.objectweb.asm.tree.ClassNode

// A compiled `suspend () -> String` with its metadata rewritten: an empty string table, then the Function message.
class LambdaMetadataTest {
    @Test
    fun `the compiler's own metadata reads as non-null`() {
        assertEquals(true, lambda().lambdaReturnsNonNull())
    }

    @ParameterizedTest
    @MethodSource("skippable")
    fun `fields of every skippable wire type are passed over`(bytes: List<Int>) {
        assertEquals(true, withData(listOf(encoded(bytes))).lambdaReturnsNonNull())
    }

    @ParameterizedTest
    @MethodSource("unreadable")
    fun `anything unexpected leaves the return unknown, so its mutant is kept`(data: List<String>) {
        assertEquals(false, withData(data).lambdaReturnsNonNull())
    }

    @Test
    fun `a class without d1 or without metadata is unknown`() {
        val withoutData = lambda().also { node -> metadata(node).values = listOf("k", 3) }
        val withoutMetadata = lambda().also { it.visibleAnnotations = null }

        assertEquals(false, withoutData.lambdaReturnsNonNull())
        assertEquals(false, withoutMetadata.lambdaReturnsNonNull())
    }

    @Test
    fun `a class that is no suspend lambda is not read`() {
        assertEquals(false, lambda().also { it.superName = "java/lang/Object" }.lambdaReturnsNonNull())
    }

    private fun lambda(): ClassNode =
        parse(compileKotlin("val f: suspend () -> String = { \"s\" }").getValue("SourceKt\$f\$1"))

    private fun metadata(node: ClassNode): AnnotationNode =
        node.visibleAnnotations.single { it.desc == "Lkotlin/Metadata;" }

    private fun withData(data: List<String>) =
        lambda().also { node ->
            val values = metadata(node).values
            values[values.indexOf("d1") + 1] = data
        }

    companion object {
        // Field 3, the return type: a message holding field 6, its class name.
        private val RETURNS_CLASS = listOf(0x1a, 2, 0x30, 1)
        private val TABLE = listOf(0)

        private fun encoded(bytes: List<Int>) = (listOf(0) + bytes).map(::Char).joinToString("")

        private fun function(vararg bytes: Int) = listOf(encoded(TABLE + bytes.toList()))

        private fun returnType(vararg fields: Int) = function(0x1a, fields.size, *fields)

        @JvmStatic
        fun skippable() =
            listOf(
                TABLE + RETURNS_CLASS,
                // Field 15 as fixed64 and as fixed32.
                TABLE + listOf(0x79, 1, 2, 3, 4, 5, 6, 7, 8) + RETURNS_CLASS,
                TABLE + listOf(0x7d, 1, 2, 3, 4) + RETURNS_CLASS,
            )

        @JvmStatic
        fun unreadable() =
            listOf(
                emptyList(),
                listOf(""),
                // Not the UTF-8 mode, and a char that is no byte.
                listOf("abc"),
                listOf(Char(0xffff).toString()),
                listOf(encoded(TABLE + RETURNS_CLASS) + Char(0x100)),
                // A group wire type.
                function(0x7b, 0x1a, 2, 0x30, 1),
                // Truncated: the table, a key, a message, a varint, a fixed64, a fixed32.
                listOf(encoded(listOf(9, 1))),
                function(0x80),
                function(0x1a, 9, 0x30, 1),
                function(0x1a, 2, 0x30, 0x80),
                function(0x79, 1, 2),
                function(0x7d, 1),
                // A length that does not fit in an Int.
                function(0x1a, 0xff, 0xff, 0xff, 0xff, 0xff, 0xff, 0xff, 0xff, 0xff, 0x01),
                // Nullable, and the three marks of a platform type.
                returnType(0x18, 1, 0x30, 1),
                returnType(0x20, 1, 0x30, 1),
                returnType(0x2a, 0, 0x30, 1),
                returnType(0x30, 1, 0x40, 0),
            )
    }
}
