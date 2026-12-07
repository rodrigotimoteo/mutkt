package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.ClassInfo
import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.Site
import com.github.rodrigotimoteo.mutkt.asm.filters.INVOKE_SUSPEND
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
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.MethodInsnNode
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
        val erased = method.name + method.desc == INVOKE_SUSPEND
        return method.instructions
            .filter { it.opcode == ARETURN }
            // An already null value gives an equivalent mutant. A lambda or suspend block typed Object returns
            // Unit.INSTANCE; callers never read a Unit result. The block's own type is erased, so only a value
            // that cannot be null (a constant, a boxed or new object, a non-null Kotlin callee) rules it out.
            .filterNot { isEquivalent(values.pusher(it), erased, cls) }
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

    private fun isEquivalent(
        value: AbstractInsnNode?,
        erased: Boolean,
        cls: ClassInfo,
    ) = value?.opcode == ACONST_NULL || isUnitInstance(value) || erased && isNonNull(value, cls)

    private fun isNonNull(
        insn: AbstractInsnNode?,
        cls: ClassInfo,
    ) = when (insn) {
        is LdcInsnNode -> true
        is MethodInsnNode ->
            insn.name == "<init>" ||
                (insn.name == "valueOf" && insn.owner.startsWith("java/lang/")) ||
                insn.owner == "kotlin/coroutines/jvm/internal/Boxing" ||
                cls.returnsNonNull(insn.owner, insn.name, insn.desc)
        else -> false
    }

    private fun isCandidate(desc: String): Boolean {
        val returnType = Type.getReturnType(desc).descriptor
        // A suspend function returns Object (the ARETURN may carry COROUTINE_SUSPENDED) and takes a Continuation last.
        val suspends = Type.getArgumentTypes(desc).lastOrNull()?.descriptor == CONTINUATION
        return !suspends && !returnType.startsWith("[") && returnType !in SKIPPED_RETURN_TYPES
    }
}
