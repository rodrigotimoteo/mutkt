package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.ClassInfo
import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.Site
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.objectweb.asm.Opcodes.ACONST_NULL
import org.objectweb.asm.Opcodes.ARETURN
import org.objectweb.asm.Opcodes.GETSTATIC
import org.objectweb.asm.Opcodes.POP
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.InsnList
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.MethodNode

// Array and collection returns belong to the empty-returns operator (an empty value instead of null), so the
// two operators never emit the same mutant. Decided by return descriptor only.
private const val CONTINUATION = "Lkotlin/coroutines/Continuation;"

// kotlin/Unit has a single value, so returning null instead of it is noise rather than a useful mutant.
private val SKIPPED_RETURN_TYPES =
    setOf("Ljava/util/List;", "Ljava/util/Set;", "Ljava/util/Map;", "Ljava/util/Collection;", "Lkotlin/Unit;")

/**
 * Replaces the returned object with null where Kotlin allows it: the return is nullable or of unknown nullability
 * (private, generic, platform or Java), and is not an array, java.util collection, Unit or suspend return.
 */
internal object NullReturnsOperator : Operator {
    override val id = OperatorId("null-returns")

    override fun sites(
        method: MethodNode,
        cls: ClassInfo,
    ): List<Site> {
        // A non-null Kotlin return cannot be null: the caller's first use fails with an NPE, a trivial kill.
        if (!isCandidate(method.desc) || cls.declaresNonNull(method)) return emptyList()
        val values = ReturnedValues(method)
        return method.instructions
            .filter { it.opcode == ARETURN }
            // An already null value gives an equivalent mutant. A lambda or suspend block typed Object returns
            // Unit.INSTANCE; callers never read a Unit result.
            .filterNot { isEquivalent(values.pusher(it)) }
            .map { Site(it, "areturn -> null") }
    }

    // The original ARETURN stays and returns the pushed null.
    override fun apply(
        method: MethodNode,
        site: Site,
    ) = method.instructions.insertBefore(
        site.instruction,
        InsnList().apply {
            add(InsnNode(POP))
            add(InsnNode(ACONST_NULL))
        },
    )

    private fun isUnitInstance(insn: AbstractInsnNode?) =
        insn is FieldInsnNode && insn.opcode == GETSTATIC && insn.owner == "kotlin/Unit" && insn.name == "INSTANCE"

    private fun isEquivalent(value: AbstractInsnNode?) = value?.opcode == ACONST_NULL || isUnitInstance(value)

    private fun isCandidate(desc: String): Boolean {
        val returnType = Type.getReturnType(desc).descriptor
        // A suspend function returns Object (the ARETURN may carry COROUTINE_SUSPENDED) and takes a Continuation last.
        val suspends = Type.getArgumentTypes(desc).lastOrNull()?.descriptor == CONTINUATION
        return !suspends && !returnType.startsWith("[") && returnType !in SKIPPED_RETURN_TYPES
    }
}
