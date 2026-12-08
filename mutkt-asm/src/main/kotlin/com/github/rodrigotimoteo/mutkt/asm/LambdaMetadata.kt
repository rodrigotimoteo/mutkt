package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.filters.SUSPEND_LAMBDAS
import org.objectweb.asm.tree.ClassNode
import java.nio.ByteBuffer

// A suspend lambda's invokeSuspend returns Object, and its generic signature has no nullability; only the class's
// kotlin.Metadata keeps the declared return type. Its `d1` is, in kotlinc's UTF-8 mode, a NUL and then one char per
// byte: a length-prefixed string table followed by the protobuf `Function` of metadata.proto. Metadata this cannot
// read must not end a run: the return stays unknown and its mutant is kept.
private const val UTF8_MODE = 0
private const val MAX_BYTE = 0xff

private const val RETURN_TYPE = 3
private const val NULLABLE = 3
private const val CLASS_NAME = 6

// Any of these marks a platform type.
private const val FLEXIBILITY_ID = 4
private const val UPPER_BOUND = 5
private const val UPPER_BOUND_ID = 8
private val FLEXIBLE = listOf(FLEXIBILITY_ID, UPPER_BOUND, UPPER_BOUND_ID)

private const val VARINT = 0
private const val FIXED64 = 1
private const val BYTES = 2
private const val FIXED32 = 5
private const val WIRE_BITS = 3
private const val WIRE_MASK = 7L
private const val PAYLOAD = 0x7f
private const val PAYLOAD_BITS = 7
private const val CONTINUES = 0x80

/**
 * True when the suspend lambda this class implements is declared to return a non-null class type. False for a
 * nullable, platform or type parameter return, and for a class without readable metadata.
 */
internal fun ClassNode.lambdaReturnsNonNull(): Boolean {
    val fields = returnTypeFields() ?: return false
    return CLASS_NAME in fields && fields[NULLABLE] != 1L && FLEXIBLE.none { it in fields }
}

private fun ClassNode.returnTypeFields(): Map<Int, Any>? {
    val data = takeIf { superName in SUSPEND_LAMBDAS }?.metadataBytes()
    // The string table comes first.
    val function = data?.takeIf { it.nested() != null }?.fields()
    return (function?.get(RETURN_TYPE) as? ByteBuffer)?.fields()
}

private fun ClassNode.metadataBytes(): ByteBuffer? {
    val metadata = visibleAnnotations.orEmpty().firstOrNull { it.desc == "Lkotlin/Metadata;" }
    val data =
        metadata
            ?.values
            .orEmpty()
            .chunked(2)
            .firstOrNull { it.first() == "d1" }
            ?.last() as? List<*>
    val text = data?.joinToString("")
    return text
        ?.takeIf { it.firstOrNull()?.code == UTF8_MODE && it.all { char -> char.code <= MAX_BYTE } }
        ?.let { ByteBuffer.wrap(ByteArray(it.length - 1) { index -> it[index + 1].code.toByte() }) }
}

// Field number to value: a Long, or the bytes of a nested or fixed-size value. Null when the message is truncated or
// has a wire type that cannot be skipped.
private fun ByteBuffer.fields(): Map<Int, Any>? {
    val fields = mutableMapOf<Int, Any>()
    while (hasRemaining()) {
        val key = varint()
        val value = key?.let { value((it and WIRE_MASK).toInt()) } ?: return null
        fields[(key shr WIRE_BITS).toInt()] = value
    }
    return fields
}

private fun ByteBuffer.value(wireType: Int): Any? =
    when (wireType) {
        VARINT -> varint()
        FIXED64 -> take(Long.SIZE_BYTES.toLong())
        BYTES -> nested()
        FIXED32 -> take(Int.SIZE_BYTES.toLong())
        else -> null
    }

private fun ByteBuffer.nested(): ByteBuffer? = varint()?.let { take(it) }

private fun ByteBuffer.take(length: Long): ByteBuffer? {
    if (length !in 0..remaining()) return null
    val taken = slice()
    taken.limit(length.toInt())
    position(position() + length.toInt())
    return taken
}

private fun ByteBuffer.varint(): Long? {
    var result = 0L
    var shift = 0
    while (hasRemaining() && shift < Long.SIZE_BITS) {
        val byte = get().toInt()
        result = result or ((byte and PAYLOAD).toLong() shl shift)
        if (byte and CONTINUES == 0) return result
        shift += PAYLOAD_BITS
    }
    return null
}
