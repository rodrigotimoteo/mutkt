package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.filters.isInlineFunctionOriginal
import com.github.rodrigotimoteo.mutkt.asm.filters.isSuspendLambdaPlumbing
import org.objectweb.asm.Opcodes.ACC_ABSTRACT
import org.objectweb.asm.Opcodes.ACC_BRIDGE
import org.objectweb.asm.Opcodes.ACC_NATIVE
import org.objectweb.asm.Opcodes.ACC_SYNTHETIC
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.MethodNode

private const val NO_BODY_OR_GENERATED = ACC_SYNTHETIC or ACC_BRIDGE or ACC_ABSTRACT or ACC_NATIVE

// A value class in the signature mangles componentN and copy to "<name>-<hash>" (URL-safe base64), an internal member
// to "<name>$<module>" (component1$main), both to "<name>-<hash>$<module>". A value class
// keeps its members in statics named "<name>-impl" ("equals-impl0" compares two unboxed values); a constructor-impl
// without lines only returns its argument, while init blocks and secondary constructors give it lines.
private const val MANGLING = """(-[\w-]+)?(\$[\w$]+)?"""

private val DATA_MEMBER =
    Regex(
        """equals\(Ljava/lang/Object;\)Z|hashCode\(\)I|toString\(\)Ljava/lang/String;""" +
            """|component\d+$MANGLING\(\).*|copy$MANGLING\(.*""" +
            """|(toString|hashCode|equals|box|unbox|constructor)-impl\(.*|equals-impl0\(.*""",
    )

/**
 * False for compiler-generated methods, methods without code, initializers and user-defined inline functions.
 * An inline body is exercised only through copies in callers, which the noise filters leave alone, so mutants of
 * the original method would survive for tests that never reach it. Needs debug info (the marker is a local).
 */
internal fun isMutable(method: MethodNode): Boolean = hasCode(method) && !isInlineFunctionOriginal(method)

private fun hasCode(method: MethodNode) =
    (method.access and NO_BODY_OR_GENERATED) == 0 && method.name != "<init>" && method.name != "<clinit>"

/**
 * The [isMutable] methods of this class, minus the members kotlinc generates for a data class, data object, value
 * class, the members javac or kotlinc generates for an enum class, the forwarders of an interface implemented `by` a
 * delegate, the `@JvmOverloads` overloads, the kotlinx.serialization plugin's serializer accessors, the
 * kotlin-parcelize plugin's Parcelable members, the lambdas of Koin definitions ([isKoinDefinition]), the static
 * wrappers that convert a function value to a Java SAM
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
internal fun ClassNode.mutableMethods(templates: InlineTemplates): List<MethodNode> = triage(templates).mutable

/** The [mutableMethods], and every other method with code under the name of the rule that left it out. */
internal data class MethodTriage(
    val mutable: List<MethodNode>,
    val skipped: List<Pair<String, MethodNode>>,
)

internal fun ClassNode.triage(templates: InlineTemplates): MethodTriage {
    val withCode = methods.filter(::hasCode)
    classRule(templates)?.let { rule ->
        return MethodTriage(emptyList(), withCode.filter(::isMutable).map { rule to it })
    }
    val kotlin = info().isKotlin
    val recognises = kotlin && methods.any { it.hasLines() }
    val rules =
        withCode.associateWith {
            if (isInlineFunctionOriginal(it)) INLINE_FUNCTIONS else rule(it, kotlin, recognises)
        }
    return MethodTriage(
        rules.filterValues { it == null }.keys.toList(),
        rules.mapNotNull { (method, rule) -> rule?.let { it to method } },
    )
}

private const val ACCESSORS = "property accessors"
private const val DATA_MEMBERS = "data class members"
private const val ENUM_MEMBERS = "enum members"
private const val FORWARDERS = "forwarders"
private const val COROUTINE_PLUMBING = "coroutine plumbing"
private const val INLINE_FUNCTIONS = "inline functions"
private const val KOIN_DEFINITIONS = "Koin definitions"
private const val PLUGIN_MEMBERS = "plugin members"
private const val SAM_WRAPPERS = "SAM wrappers"

private fun ClassNode.classRule(templates: InlineTemplates) =
    when {
        isGeneratedClass() -> "generated classes"
        templates.isTemplate(this) -> "inline templates"
        else -> null
    }

private fun ClassNode.rule(
    method: MethodNode,
    kotlin: Boolean,
    recognises: Boolean,
): String? =
    (if (recognises) generatedMemberRule(method) else null) ?: when {
        isGeneratedEnumMember(method) -> ENUM_MEMBERS
        !kotlin -> null
        isPropertyAccessor(method) -> ACCESSORS
        isPluginMember(method) -> PLUGIN_MEMBERS
        isSamWrapper(method) -> SAM_WRAPPERS
        isKoinDefinition(method) -> KOIN_DEFINITIONS
        isCompanionForwarder(name, method) || isReferenceForwarder(method) || isDefaultImplsBridge(name, method) ->
            FORWARDERS
        isSuspendLambdaPlumbing(method) -> COROUTINE_PLUMBING
        else -> null
    }

private fun ClassNode.isGeneratedClass() =
    isSamAdapter() || isCallableReference() || isGeneratedSerializer() || isParcelizeCreator() || isAnnotationImpl()

private fun ClassNode.generatedMemberRule(method: MethodNode): String? =
    when {
        isDefaultImplsForwarder(method) -> FORWARDERS
        method.hasLines() -> null
        DATA_MEMBER.matches(method.name + method.desc) -> DATA_MEMBERS
        isDelegationForwarder(name, method) || isDefaultForwarder(name, method) -> FORWARDERS
        else -> null
    }

internal fun MethodNode.hasLines() = instructions.any { it is LineNumberNode }

// Debug info names the locals of a generated method by the compiler's own scheme; the names of a method the user wrote
// differ. Without debug info nothing contradicts the shape.
internal fun MethodNode.hasOnlyLocals(generated: Regex) = localVariables.orEmpty().all { generated.matches(it.name) }
