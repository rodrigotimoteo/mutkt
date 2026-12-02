package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.ClassInfo
import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.Site
import com.github.rodrigotimoteo.mutkt.asm.filters.realAfter
import com.github.rodrigotimoteo.mutkt.asm.filters.realBefore
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.objectweb.asm.Opcodes.IADD
import org.objectweb.asm.Opcodes.IDIV
import org.objectweb.asm.Opcodes.IFEQ
import org.objectweb.asm.Opcodes.IFGE
import org.objectweb.asm.Opcodes.IFGT
import org.objectweb.asm.Opcodes.IFLE
import org.objectweb.asm.Opcodes.IFLT
import org.objectweb.asm.Opcodes.IF_ICMPEQ
import org.objectweb.asm.Opcodes.IF_ICMPLE
import org.objectweb.asm.Opcodes.IF_ICMPLT
import org.objectweb.asm.Opcodes.IF_ICMPNE
import org.objectweb.asm.Opcodes.IMUL
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Opcodes.IREM
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.ISTORE
import org.objectweb.asm.Opcodes.ISUB
import org.objectweb.asm.Opcodes.LADD
import org.objectweb.asm.Opcodes.LCMP
import org.objectweb.asm.Opcodes.LDIV
import org.objectweb.asm.Opcodes.LMUL
import org.objectweb.asm.Opcodes.LREM
import org.objectweb.asm.Opcodes.LRETURN
import org.objectweb.asm.Opcodes.LSTORE
import org.objectweb.asm.Opcodes.LSUB
import org.objectweb.asm.Opcodes.PUTFIELD
import org.objectweb.asm.Opcodes.PUTSTATIC
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.LocalVariableNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.VarInsnNode

// Kotlin's own plumbing (reified markers, intrinsics) takes operation codes, not program numbers.
private const val PLUMBING = "kotlin/jvm/internal/"
private const val SUSPEND_TAIL = "Lkotlin/coroutines/Continuation;)Ljava/lang/Object;"

private val NUMBER_TYPES = setOf(Type.INT, Type.SHORT, Type.BYTE, Type.LONG)
private val INT_LOCALS = setOf("I", "S", "B")

// Consumers that take a number whatever its value: arithmetic, a long's store, return or comparison, an ordering test.
private val NUMERIC_CONSUMERS =
    setOf(IADD, LADD, ISUB, LSUB, IMUL, LMUL, IDIV, LDIV, IREM, LREM, LCMP, LSTORE, LRETURN) +
        (IF_ICMPLT..IF_ICMPLE)

// `a > c` has the boundary mutant `a >= c`, which is `a > c - 1`: the shift that repeats it is not a site. The key
// is the jump that skips the body, since kotlinc negates the condition.
private val BOUNDARY_SHIFT = mapOf(IFLT to 1, IFGE to 1, IFGT to -1, IFLE to -1)

private class Shift(
    val site: Site,
    val replacement: AbstractInsnNode,
)

/**
 * Shifts an int or long constant by one (`5` to `6` and `4`) where it is a program number: a call argument, the
 * value stored to a field or local, a returned value, an operand of arithmetic or of an ordering comparison.
 * Booleans (a 0 or 1 that a parameter, field, return or local declares as Boolean), chars, array sizes and indexes,
 * bit masks and shifts, switch keys and the state machine's `label` are not sites.
 */
internal object ConstantsOperator : Operator {
    override val id = OperatorId("constants")

    override fun sites(
        method: MethodNode,
        cls: ClassInfo,
    ): List<Site> = shifts(method).map { it.site }

    override fun apply(
        method: MethodNode,
        site: Site,
    ) = method.instructions.set(site.instruction, shifts(method).single { it.site == site }.replacement)
}

private fun shifts(method: MethodNode): List<Shift> =
    method.instructions.flatMap { insn ->
        val value = numberOf(insn)
        val popper = value?.let { popperOf(insn) }
        if (value != null && popper != null && counts(method, insn, popper, value)) {
            listOf(1, -1).filterNot { repeatsBoundary(popper, it) }.map { shift(insn, value, it) }
        } else {
            emptyList()
        }
    }

private fun shift(
    insn: AbstractInsnNode,
    value: Number,
    delta: Int,
): Shift {
    val shifted: Number = if (value is Long) value + delta else value.toInt() + delta
    val suffix = if (value is Long) "L" else ""
    return Shift(Site(insn, "$value$suffix -> $shifted$suffix"), numberInsn(shifted))
}

private fun counts(
    method: MethodNode,
    constant: AbstractInsnNode,
    popper: Popper,
    value: Number,
) = !isLabelMask(constant) && isProgramNumber(method, popper, value)

// kotlinc's continuation prologue combines the state machine's `label` with Int.MIN_VALUE.
private fun isLabelMask(constant: AbstractInsnNode): Boolean {
    val label = realBefore(constant) as? FieldInsnNode
    return numberOf(constant) == Int.MIN_VALUE && label?.name == "label" && label.desc == "I"
}

// A Boolean is the int 0 or 1, so such a constant counts only where its consumer shows a number.
private fun isProgramNumber(
    method: MethodNode,
    popper: Popper,
    value: Number,
): Boolean {
    val insn = popper.insn
    val maybeBoolean = value == 0 || value == 1
    return when {
        insn.opcode in NUMERIC_CONSUMERS -> true
        insn is MethodInsnNode -> takesNumber(insn, popper.operand)
        insn is FieldInsnNode -> storesNumber(method, insn)
        insn.opcode == ISTORE -> !maybeBoolean || isIntLocal(method, insn as VarInsnNode)
        insn.opcode == IRETURN -> Type.getReturnType(method.desc).sort in NUMBER_TYPES
        insn.opcode == IF_ICMPEQ || insn.opcode == IF_ICMPNE -> !maybeBoolean
        else -> false
    }
}

private fun takesNumber(
    call: MethodInsnNode,
    operand: Int,
): Boolean {
    val receiver = if (call.opcode == INVOKESTATIC) 0 else 1
    val parameter = Type.getArgumentTypes(call.desc).getOrNull(operand - receiver)
    return parameter != null && parameter.sort in NUMBER_TYPES && !call.owner.startsWith(PLUMBING)
}

// A suspend function's continuation keeps its state in an int field `label`, which only the compiler may set.
private fun storesNumber(
    method: MethodNode,
    field: FieldInsnNode,
): Boolean {
    val isLabel =
        field.name == "label" && (method.name == "invokeSuspend" || method.desc.endsWith(SUSPEND_TAIL))
    return (field.opcode == PUTFIELD || field.opcode == PUTSTATIC) &&
        Type.getType(field.desc).sort in NUMBER_TYPES &&
        !isLabel
}

// The declared type of the local a store writes, from the variable table: kotlinc's `$i$` markers and the locals of
// code without debug info have no number type to show.
private fun isIntLocal(
    method: MethodNode,
    store: VarInsnNode,
): Boolean {
    val local =
        method.localVariables
            .orEmpty()
            .filter { it.holds(method, store) }
            .minByOrNull { method.instructions.indexOf(it.end) }
    return local != null && local.desc in INT_LOCALS && !local.name.startsWith("\$i\$")
}

// The variable's range holds the store, or starts right after it (the first store of a declaration).
private fun LocalVariableNode.holds(
    method: MethodNode,
    store: VarInsnNode,
): Boolean {
    val at = method.instructions.indexOf(store)
    val startsAfterStore =
        generateSequence(store.next) { it.next }.takeWhile { it !== start }.none { it.opcode >= 0 }
    return index == store.`var` &&
        method.instructions.indexOf(end) > at &&
        (method.instructions.indexOf(start) <= at || startsAfterStore)
}

private fun repeatsBoundary(
    popper: Popper,
    delta: Int,
): Boolean {
    val jump =
        when (popper.insn.opcode) {
            in IF_ICMPEQ..IF_ICMPLE -> popper.insn.opcode - IF_ICMPEQ + IFEQ
            LCMP -> realAfter(popper.insn)?.opcode
            else -> null
        }
    return popper.operand == 1 && jump?.let(BOUNDARY_SHIFT::get) == delta
}
