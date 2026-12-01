package com.github.rodrigotimoteo.mutkt.asm.operators

import org.objectweb.asm.Opcodes.ALOAD
import org.objectweb.asm.Opcodes.ARETURN
import org.objectweb.asm.Opcodes.ASTORE
import org.objectweb.asm.Opcodes.ATHROW
import org.objectweb.asm.Opcodes.DLOAD
import org.objectweb.asm.Opcodes.DRETURN
import org.objectweb.asm.Opcodes.DSTORE
import org.objectweb.asm.Opcodes.FRETURN
import org.objectweb.asm.Opcodes.GOTO
import org.objectweb.asm.Opcodes.ILOAD
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.ISTORE
import org.objectweb.asm.Opcodes.JSR
import org.objectweb.asm.Opcodes.LLOAD
import org.objectweb.asm.Opcodes.LOOKUPSWITCH
import org.objectweb.asm.Opcodes.LRETURN
import org.objectweb.asm.Opcodes.LSTORE
import org.objectweb.asm.Opcodes.MONITOREXIT
import org.objectweb.asm.Opcodes.NOP
import org.objectweb.asm.Opcodes.RET
import org.objectweb.asm.Opcodes.RETURN
import org.objectweb.asm.Opcodes.TABLESWITCH
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.IincInsnNode
import org.objectweb.asm.tree.InsnList
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.VarInsnNode

// Instructions after which control never falls through to the next one.
private val ENDS =
    setOf(GOTO, ATHROW, IRETURN, LRETURN, FRETURN, DRETURN, ARETURN, RETURN, TABLESWITCH, LOOKUPSWITCH, RET)

private val WIDE = setOf(LLOAD, DLOAD, LSTORE, DSTORE)

/**
 * Finds the instruction that pushed a value, following [method] backwards along the only path that reaches the
 * value's use. Compilers put code between a returned value and its return: a finally body or a lock release after
 * the value is stored to a local (javac and kotlinc `try`/`finally`, kotlinc `synchronized`), a `MONITOREXIT`
 * above it (javac `synchronized`), or a `GOTO` to the return (kotlinc `synchronized` and `try` expressions).
 */
internal class ReturnedValues(
    method: MethodNode,
) {
    private val instructions: InsnList = method.instructions

    private val entries = jumpEntries(method)

    /**
     * The instruction that pushed the value on top of the stack right before [insn]; null when paths merge on the
     * way, the value is a parameter, or code the walk does not follow (a `DUP`, a stack shuffle) moved it.
     */
    fun pusher(insn: AbstractInsnNode): AbstractInsnNode? {
        val previous = before(insn) ?: return null
        return when {
            previous.opcode in ILOAD..ALOAD -> storeOf(previous as VarInsnNode)?.let(::pusher)
            // javac's synchronized block loads and releases the lock above the value.
            previous.opcode == MONITOREXIT -> before(previous)?.takeIf { it.opcode == ALOAD }?.let(::pusher)
            else -> previous
        }
    }

    // The last write of the loaded slots on the path to [load], when it is a store of exactly those slots.
    private fun storeOf(load: VarInsnNode): AbstractInsnNode? {
        val slots = slots(load)
        return generateSequence(before(load), ::before)
            .firstOrNull { insn -> written(insn).any { it in slots } }
            ?.takeIf { it.opcode in ISTORE..ASTORE && slots(it as VarInsnNode) == slots }
    }

    private fun written(insn: AbstractInsnNode): IntRange =
        when {
            insn is VarInsnNode && insn.opcode in ISTORE..ASTORE -> slots(insn)
            insn is IincInsnNode -> insn.`var`..insn.`var`
            else -> IntRange.EMPTY
        }

    // A long or double takes two slots.
    private fun slots(insn: VarInsnNode) = insn.`var` until insn.`var` + if (insn.opcode in WIDE) 2 else 1

    // The instruction that runs right before [insn] on every path to it, past labels, line numbers, frames, NOPs
    // and a forward GOTO that is the only way into a label; null where paths merge, after a subroutine call or
    // return, or at the method start.
    private fun before(insn: AbstractInsnNode): AbstractInsnNode? {
        val previous = insn.previous ?: return null
        return when {
            previous is LabelNode && previous in entries -> soleGoto(previous)?.let(::before)
            previous.opcode < 0 || previous.opcode == NOP -> before(previous)
            // A subroutine (pre-Java 6 finally) may write any local; the walk does not enter it.
            previous.opcode == JSR || previous.opcode == RET -> null
            else -> previous
        }
    }

    // Forward only, so the walk always moves towards the method start and ends.
    private fun soleGoto(label: LabelNode): AbstractInsnNode? =
        entries
            .getValue(label)
            .singleOrNull()
            ?.takeIf { it.opcode == GOTO && instructions.indexOf(it) < instructions.indexOf(label) }
            ?.takeUnless { fallsInto(label) }

    private fun fallsInto(label: LabelNode) =
        generateSequence(label.previous) { it.previous }.firstOrNull { it.opcode >= 0 }?.opcode !in ENDS
}
