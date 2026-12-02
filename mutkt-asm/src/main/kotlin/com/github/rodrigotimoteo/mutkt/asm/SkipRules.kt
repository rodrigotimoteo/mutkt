package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.filters.isInlineFunctionOriginal
import org.objectweb.asm.Opcodes.ACC_ABSTRACT
import org.objectweb.asm.Opcodes.ACC_BRIDGE
import org.objectweb.asm.Opcodes.ACC_NATIVE
import org.objectweb.asm.Opcodes.ACC_SYNTHETIC
import org.objectweb.asm.Opcodes.NEW
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TypeInsnNode

private const val NO_BODY_OR_GENERATED = ACC_SYNTHETIC or ACC_BRIDGE or ACC_ABSTRACT or ACC_NATIVE

// A value class in the signature mangles componentN and copy to "<name>-<hash>" (URL-safe base64). A value class
// keeps its members in statics named "<name>-impl" ("equals-impl0" compares two unboxed values); a constructor-impl
// without lines only returns its argument, while init blocks and secondary constructors give it lines.
private val DATA_MEMBER =
    Regex(
        """equals\(Ljava/lang/Object;\)Z|hashCode\(\)I|toString\(\)Ljava/lang/String;""" +
            """|component\d+(-[\w-]+)?\(\).*|copy(-[\w-]+)?\(.*""" +
            """|(toString|hashCode|equals|box|unbox|constructor)-impl\(.*|equals-impl0\(.*""",
    )

// serializer(typeSerial0, ...) of a @Serializable class's companion (or object), and the generatedSerializer of
// @KeepGeneratedSerializer, which kotlinc suffixes with the module name.
private const val KSERIALIZER = "Lkotlinx/serialization/KSerializer;"
private val SERIALIZER_ACCESSOR = Regex("""(serializer|generatedSerializer(\$.+)?)\(($KSERIALIZER)*\)$KSERIALIZER""")

/**
 * False for compiler-generated methods, methods without code, initializers and user-defined inline functions.
 * An inline body is exercised only through copies in callers, which the noise filters leave alone, so mutants of
 * the original method would survive for tests that never reach it. Needs debug info (the marker is a local).
 */
internal fun isMutable(method: MethodNode): Boolean =
    (method.access and NO_BODY_OR_GENERATED) == 0 &&
        method.name != "<init>" &&
        method.name != "<clinit>" &&
        !isInlineFunctionOriginal(method)

/**
 * The [isMutable] methods of this class, minus the members kotlinc generates for a data class, data object, value
 * class, the members javac or kotlinc generates for an enum class, the forwarders of an interface implemented `by` a
 * delegate, the `@JvmOverloads` overloads, the kotlinx.serialization plugin's serializer accessors, the
 * kotlin-parcelize plugin's Parcelable members, the static wrappers that convert a function value to a Java SAM
 * interface, the forwarders of callable references converted to a Java SAM and the static forwarders of
 * `@JvmStatic` companion members, and none of a SAM adapter, a
 * callable-reference class, a plugin-generated serializer or Parcelable creator, or a class declared in an inline
 * function ([InlineTemplates]). kotlinc (K2, and K1 with the JVM IR backend) writes no line number into data
 * members and forwarders; a member the user declares has its own.
 * Without debug info every method lacks lines, so neither is recognised. Enum members (javac gives them the
 * declaration's line), serializer accessors, SAM wrappers and reference forwarders (which have the call's line) are
 * recognised by their bodies, the last three only in a class with `@kotlin.Metadata`. Parcelable members are
 * recognised by the class's `@Parcelize` (kept in bytecode).
 */
internal fun ClassNode.mutableMethods(templates: InlineTemplates): List<MethodNode> {
    if (isGeneratedClass() || templates.isTemplate(this)) return emptyList()
    val kotlin = info().isKotlin
    val recognises = kotlin && methods.any { it.hasLines() }
    return methods.filter {
        isMutable(it) &&
            !(recognises && isGeneratedMember(it)) &&
            !isGeneratedEnumMember(it) &&
            !(
                kotlin &&
                    (
                        isGeneratedSerializerAccessor(it) ||
                            isParcelizeMember(it) ||
                            isSamWrapper(it) ||
                            isCompanionForwarder(name, it) ||
                            isReferenceForwarder(it)
                    )
            )
    }
}

// The plugin's X$$serializer; a user-written KSerializer does not implement GeneratedSerializer.
private fun ClassNode.isGeneratedSerializer() =
    "kotlinx/serialization/internal/GeneratedSerializer" in interfaces.orEmpty()

// The plugin gives its accessors the class declaration's line, so only the body tells them from a user's
// serializer(): it reads the X$$serializer of the companion's own class or the synthetic cached serializer, which
// source code cannot name, or builds a sealed interface's SealedClassSerializer.
private fun ClassNode.isGeneratedSerializerAccessor(method: MethodNode): Boolean {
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

// A function value converted to a SAM interface is wrapped in a synthetic Caller$sam$Iface$0 whose
// equals, hashCode and getFunctionDelegate are generated, and so is the call it forwards.
private fun ClassNode.isSamAdapter() =
    access and ACC_SYNTHETIC != 0 && "kotlin/jvm/internal/FunctionAdapter" in interfaces.orEmpty()

private fun ClassNode.isGeneratedClass() =
    isSamAdapter() || isCallableReference() || isGeneratedSerializer() || isParcelizeCreator()

private fun ClassNode.isGeneratedMember(method: MethodNode) =
    isDefaultImplsForwarder(method) ||
        !method.hasLines() &&
        (
            DATA_MEMBER.matches(method.name + method.desc) ||
                isDelegationForwarder(name, method) ||
                isDefaultForwarder(name, method)
        )

internal fun MethodNode.hasLines() = instructions.any { it is LineNumberNode }

// Debug info names the locals of a generated method by the compiler's own scheme; the names of a method the user wrote
// differ. Without debug info nothing contradicts the shape.
internal fun MethodNode.hasOnlyLocals(generated: Regex) = localVariables.orEmpty().all { generated.matches(it.name) }
