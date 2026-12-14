package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.ClassInfo
import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.Site
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.objectweb.asm.Opcodes.IFNONNULL
import org.objectweb.asm.Opcodes.IFNULL
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

private const val INTRINSICS = "kotlin/jvm/internal/Intrinsics"

// Only the lateinit throw: removing checkNotNull (`!!`, non-null casts) or checkNotNullExpressionValue (platform-type
// results) shows only to a test that passes null there, and a later dereference mostly throws anyway.
// checkNotNullParameter is equivalent unless Java or reflection passes null. Current compilers do not emit
// throwNpe/throwJavaNpe, and a throw cannot be dropped without a replacement value.
private const val LATEINIT_THROW = "throwUninitializedPropertyAccessException"

/**
 * Kotlin null handling (Kotlin classes only): flips `IFNULL`/`IFNONNULL` (`?.`, `?:`, `== null`) and removes the
 * uninitialized-access throw of a `lateinit` read, leaving its argument popped.
 */
internal object NullSafetyOperator : Operator {
    override val id = OperatorId("null-safety")

    override fun sites(
        method: MethodNode,
        cls: ClassInfo,
    ): List<Site> =
        // A null check in a Java class is the author's, not one the Kotlin compiler inserted.
        if (!cls.isKotlin) {
            emptyList()
        } else {
            method.instructions.mapNotNull { insn ->
                when {
                    insn.opcode == IFNULL -> Site(insn, "ifnull -> ifnonnull")
                    insn.opcode == IFNONNULL -> Site(insn, "ifnonnull -> ifnull")
                    insn is MethodInsnNode && insn.owner == INTRINSICS && insn.name == LATEINIT_THROW ->
                        Site(insn, insn.describe("remove"))
                    else -> null
                }
            }
        }

    override fun apply(
        method: MethodNode,
        site: Site,
    ) {
        when (val insn = site.instruction) {
            is JumpInsnNode -> insn.opcode = if (insn.opcode == IFNULL) IFNONNULL else IFNULL
            else -> method.replaceCall(insn as MethodInsnNode, null)
        }
    }
}
