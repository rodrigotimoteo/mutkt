package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.SiteFilter
import org.objectweb.asm.Opcodes.ATHROW
import org.objectweb.asm.Opcodes.GETSTATIC
import org.objectweb.asm.Opcodes.IFEQ
import org.objectweb.asm.Opcodes.IFNE
import org.objectweb.asm.Opcodes.NEW
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TypeInsnNode

private const val ASSERTION_ERROR = "java/lang/AssertionError"

/**
 * The guard of an assertion and the block that throws its AssertionError: `GETSTATIC kotlin/_Assertions.ENABLED; IFEQ`
 * (Kotlin's `assert`, inlined with the caller's lines) or `GETSTATIC X.$assertionsDisabled; IFNE` (Java's `assert`,
 * kotlinc with `-Xassertions=jvm`), then, before the guard's target, the code after the last jump to that target up
 * to the `ATHROW`: the message and the error. Flipping the guard is unobservable with assertions off, and the message
 * runs only when the assertion fails. The asserted condition stays: test JVMs run with assertions on.
 */
internal object AssertionGuardFilter : SiteFilter {
    override val rule = "assertion guards"

    override fun noise(
        className: String,
        method: MethodNode,
    ): Set<AbstractInsnNode> =
        method.instructions
            .filter { it.opcode == GETSTATIC && it is FieldInsnNode && it.desc == "Z" }
            .mapNotNull { guardOf(it as FieldInsnNode) }
            .flatMapTo(HashSet()) { listOf(it) + throwBlock(method, it) }
}

private fun guardOf(read: FieldInsnNode): JumpInsnNode? {
    val opcode =
        when {
            read.owner == "kotlin/_Assertions" && read.name == "ENABLED" -> IFEQ
            read.name == "\$assertionsDisabled" -> IFNE
            else -> return null
        }
    return (realAfter(read) as? JumpInsnNode)?.takeIf { it.opcode == opcode }
}

// The guarded code is the condition (its jumps to the target mean "holds"), then the throw block.
private fun throwBlock(
    method: MethodNode,
    guard: JumpInsnNode,
): List<AbstractInsnNode> {
    val insns = method.instructions
    val end = insns.indexOf(guard.label)
    val start = insns.indexOf(guard)
    if (end <= start) return emptyList()
    val guarded = (start + 1 until end).map(insns::get)
    val lastExit = guarded.indexOfLast { it is JumpInsnNode && it.label == guard.label }
    val block = guarded.drop(lastExit + 1)
    val throws = block.any { it.opcode == NEW && (it as TypeInsnNode).desc == ASSERTION_ERROR }
    return if (throws && block.lastOrNull { it.opcode >= 0 }?.opcode == ATHROW) block else emptyList()
}
