package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.testing.compileSerializable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SerializationGeneratedCodeTest {
    private val classes =
        compileSerializable(
            """
            import kotlinx.serialization.*
            import kotlinx.serialization.descriptors.*
            import kotlinx.serialization.encoding.*

            @SerialInfo
            @Target(AnnotationTarget.PROPERTY)
            annotation class Tag(val v: String)

            object Fs : KSerializer<() -> Int> {
                override val descriptor = PrimitiveSerialDescriptor("F", PrimitiveKind.INT)
                override fun serialize(encoder: Encoder, value: () -> Int) = encoder.encodeInt(value())
                override fun deserialize(decoder: Decoder): () -> Int { val v = decoder.decodeInt(); return { v } }
            }

            @Serializable
            class Foo(@Tag("a") val x: Int, @Serializable(with = Fs::class) val f: () -> Int = { 1 })
            """.trimIndent(),
        )

    private fun methodsWithSites(className: String) =
        Operators.all
            .flatMap { discover(classes.getValue(className), it) }
            .map { it.methodName }
            .toSet()

    @Test
    fun `the annotation implementations the plugin writes have no sites`() {
        val impls = classes.keys.filter { "\$annotationImpl\$" in it }

        assertTrue(impls.isNotEmpty(), "fixture shapes")
        assertEquals(emptySet<String>(), impls.flatMapTo(mutableSetOf()) { methodsWithSites(it) })
    }

    @Test
    fun `the copy of a default lambda in write-self is skipped, the one in the constructor stays`() {
        val sites = methodsWithSites("Foo")

        assertTrue(
            parse(classes.getValue("Foo")).methods.any { it.name.startsWith("write_Self\$lambda") },
            "fixture shapes",
        )
        assertEquals(emptyList<String>(), sites.filter { it.startsWith("write_Self") })
        assertTrue(sites.any { it.startsWith("_init_\$lambda") })
    }

    @Test
    fun `the user's serializer next to them stays mutable`() {
        assertTrue(methodsWithSites("Fs").containsAll(listOf("serialize", "deserialize")))
    }
}
