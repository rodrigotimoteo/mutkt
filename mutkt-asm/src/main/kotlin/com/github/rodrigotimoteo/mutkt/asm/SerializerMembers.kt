package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.Opcodes.ACC_SYNTHETIC
import org.objectweb.asm.Opcodes.NEW
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TypeInsnNode

// serializer(typeSerial0, ...) of a @Serializable class's companion (or object), and the generatedSerializer of
// @KeepGeneratedSerializer, which kotlinc suffixes with the module name.
private const val KSERIALIZER = "Lkotlinx/serialization/KSerializer;"
private val SERIALIZER_ACCESSOR = Regex("""(serializer|generatedSerializer(\$.+)?)\(($KSERIALIZER)*\)$KSERIALIZER""")

// The plugin's X$$serializer; a user-written KSerializer does not implement GeneratedSerializer.
internal fun ClassNode.isGeneratedSerializer() =
    "kotlinx/serialization/internal/GeneratedSerializer" in interfaces.orEmpty()

// The plugin gives its accessors the class declaration's line, so only the body tells them from a user's
// serializer(): it reads the X$$serializer of the companion's own class or the synthetic cached serializer, which
// source code cannot name, or builds a sealed interface's SealedClassSerializer.
internal fun ClassNode.isGeneratedSerializerAccessor(method: MethodNode): Boolean {
    val own = name.substringBeforeLast('$') + "\$\$serializer"
    return SERIALIZER_ACCESSOR.matches(method.name + method.desc) &&
        method.instructions.any { it.readsPluginSerializer(own) }
}

private fun AbstractInsnNode.readsPluginSerializer(own: String) =
    when (this) {
        is FieldInsnNode -> owner == own
        is TypeInsnNode -> opcode == NEW && (desc == own || desc == "kotlinx/serialization/SealedClassSerializer")
        is MethodInsnNode -> name == "get\$cachedSerializer"
        else -> false
    }

// The plugin copies a default value's lambda into write$Self (`write_Self$lambda$0`, as the JVM sees it); the user's
// own is the one in the constructor.
private fun isSerializationLambdaCopy(method: MethodNode) =
    method.name.startsWith("write_Self\$") && "\$lambda\$" in method.name

// An implementation of an annotation the plugin (`X$$serializer$annotationImpl$Tag$0`) or kotlinc instantiates;
// a user class never has this synthetic name.
internal fun ClassNode.isAnnotationImpl() = access and ACC_SYNTHETIC != 0 && "\$annotationImpl\$" in name

internal fun ClassNode.isPluginMember(method: MethodNode) =
    isGeneratedSerializerAccessor(method) || isSerializationLambdaCopy(method) || isParcelizeMember(method)
