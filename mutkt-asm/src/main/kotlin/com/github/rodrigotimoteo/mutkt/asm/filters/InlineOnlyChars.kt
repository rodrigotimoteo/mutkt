package com.github.rodrigotimoteo.mutkt.asm.filters

import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.MethodNode

private const val MAX_CHAR = 65535

/** The range check of `Char(code)`, which throws for a code outside 0..65535. */
internal fun charRangeChecks(method: MethodNode): List<AbstractInsnNode> =
    method.instructions.filter { it.opcode == Opcodes.IFLT }.flatMap { jump ->
        val head = following(jump, Opcodes.ILOAD, Opcodes.LDC, Opcodes.IF_ICMPLE, Opcodes.NEW)
        val isChar = head != null && (head[1] as LdcInsnNode).cst == MAX_CHAR
        val thrown =
            head?.takeIf { isChar }?.let {
                generateSequence(
                    it.last(),
                ) { insn -> realAfter(insn) }.take(SEARCH_WINDOW).toList()
            }
        val end = thrown?.indexOfFirst { it.opcode == Opcodes.ATHROW } ?: -1
        val body = thrown?.take(end + 1).orEmpty()
        if (end >= 0 &&
            body.any { (it as? LdcInsnNode)?.cst == "Invalid Char code: " }
        ) {
            listOf(jump) + head.orEmpty() + body
        } else {
            emptyList()
        }
    }
