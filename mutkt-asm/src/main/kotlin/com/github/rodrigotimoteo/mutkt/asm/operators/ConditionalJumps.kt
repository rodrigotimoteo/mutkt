package com.github.rodrigotimoteo.mutkt.asm.operators

import org.objectweb.asm.Opcodes.IFEQ
import org.objectweb.asm.Opcodes.IFNONNULL
import org.objectweb.asm.Opcodes.IFNULL
import org.objectweb.asm.Opcodes.IF_ACMPNE
import org.objectweb.asm.Opcodes.IF_ICMPEQ
import org.objectweb.asm.tree.JumpInsnNode

/** True for the jumps that test the stack (`IFEQ` to `IF_ACMPNE`, `IFNULL`, `IFNONNULL`), not `GOTO` or `JSR`. */
internal fun JumpInsnNode.isConditional(): Boolean =
    opcode in IFEQ..IF_ACMPNE || opcode == IFNULL || opcode == IFNONNULL

/** Values the jump pops: two for the `IF_ICMP*` and `IF_ACMP*` comparisons, else one. */
internal fun JumpInsnNode.operands(): Int = if (opcode in IF_ICMPEQ..IF_ACMPNE) 2 else 1
