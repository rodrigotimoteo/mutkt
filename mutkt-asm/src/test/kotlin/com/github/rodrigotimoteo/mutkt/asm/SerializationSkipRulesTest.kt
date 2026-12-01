package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.testing.compileSerializable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val KSERIALIZER = "Lkotlinx/serialization/KSerializer;"

class SerializationSkipRulesTest {
    // Output of the kotlinx.serialization plugin next to user code; keys are "Class.name(desc)".
    private val classes =
        compileSerializable(
            """
            import kotlinx.serialization.*
            import kotlinx.serialization.descriptors.*
            import kotlinx.serialization.encoding.*

            @Serializable
            data class User(val name: String, val age: Int = 3) {
                fun adult() = age >= 18
                companion object { fun guest() = User("guest") }
            }
            @Serializable
            class Box<T>(val value: T, val tags: List<String> = emptyList())
            @Serializable
            enum class Color { RED }
            @Serializable
            sealed interface Event { @Serializable class Click(val x: Int) : Event }
            @Serializable
            object Single

            object ColorAsString : KSerializer<Color> {
                override val descriptor = PrimitiveSerialDescriptor("C", PrimitiveKind.STRING)
                override fun serialize(encoder: Encoder, value: Color) = encoder.encodeString(value.name.lowercase())
                override fun deserialize(decoder: Decoder) = Color.valueOf(decoder.decodeString().uppercase())
            }
            fun s() = serializer<User>()
            object Registry {
                fun serializer(): KSerializer<User> = kotlinx.serialization.serializer<User>()
            }
            class Manual {
                companion object { fun serializer(): KSerializer<Color> = ColorAsString }
            }

            @OptIn(ExperimentalSerializationApi::class)
            @KeepGeneratedSerializer
            @Serializable(with = KeptSerializer::class)
            class Kept(val v: Int)
            object KeptSerializer : KSerializer<Kept> {
                override val descriptor = PrimitiveSerialDescriptor("K", PrimitiveKind.INT)
                override fun serialize(encoder: Encoder, value: Kept) = encoder.encodeInt(value.v + 1)
                override fun deserialize(decoder: Decoder) = Kept(decoder.decodeInt() - 1)
            }
            """.trimIndent(),
        )

    private val mutable: Set<String> =
        classes.flatMapTo(mutableSetOf()) { (name, bytes) ->
            parse(bytes).mutableMethods(InlineTemplates(NoClasses)).map { "$name.${it.name}${it.desc}" }
        }

    private fun methodsOf(className: String) = parse(classes.getValue(className)).methods.map { it.name + it.desc }

    @Test
    fun `generated serializer classes have no mutable methods`() {
        val generated = classes.keys.filter { it.endsWith("\$\$serializer") }

        assertEquals(
            setOf("User\$\$serializer", "Box\$\$serializer", "Event\$Click\$\$serializer", "Kept\$\$serializer"),
            generated.toSet(),
        )
        assertTrue(generated.all { methodsOf(it).contains("childSerializers()[$KSERIALIZER") })
        assertEquals(emptyList<String>(), mutable.filter { it.substringBefore('.') in generated })
    }

    @Test
    fun `generated serializer accessors are skipped`() {
        val accessors =
            listOf(
                "User\$Companion.serializer()$KSERIALIZER",
                "Box\$Companion.serializer($KSERIALIZER)$KSERIALIZER",
                "Color\$Companion.serializer()$KSERIALIZER",
                "Event\$Companion.serializer()$KSERIALIZER",
                "Event\$Click\$Companion.serializer()$KSERIALIZER",
                "Single.serializer()$KSERIALIZER",
                "Kept\$Companion.generatedSerializer\$main()$KSERIALIZER",
            )

        assertTrue(accessors.all { it.substringAfter('.') in methodsOf(it.substringBefore('.')) }, "fixture shapes")
        assertEquals(emptyList<String>(), accessors.filter { it in mutable })
    }

    @Test
    fun `write-self and the serialization constructor are skipped`() {
        val user = methodsOf("User")

        assertTrue(user.any { it.startsWith("write\$Self") })
        assertTrue(user.any { it.startsWith("<init>") && "SerializationConstructorMarker" in it })
        val userMutable = mutable.filter { it.startsWith("User.") }.sorted()
        assertEquals(listOf("User.adult()Z", "User.getAge()I", "User.getName()Ljava/lang/String;"), userMutable)
    }

    @Test
    fun `user code next to generated code stays mutable`() {
        val user =
            listOf(
                "User\$Companion.guest()LUser;",
                "ColorAsString.serialize(Lkotlinx/serialization/encoding/Encoder;LColor;)V",
                "ColorAsString.deserialize(Lkotlinx/serialization/encoding/Decoder;)LColor;",
                "KeptSerializer.serialize(Lkotlinx/serialization/encoding/Encoder;LKept;)V",
                "Manual\$Companion.serializer()$KSERIALIZER",
                "SourceKt.s()$KSERIALIZER",
                "Registry.serializer()$KSERIALIZER",
            )

        assertEquals(user, user.filter { it in mutable })
    }

    // The plugin's accessor for a `with` serializer is the same one-line body a user could write, so it stays.
    @Test
    fun `the accessor of a custom with-serializer stays mutable`() {
        assertTrue("Kept\$Companion.serializer()$KSERIALIZER" in mutable)
    }
}
