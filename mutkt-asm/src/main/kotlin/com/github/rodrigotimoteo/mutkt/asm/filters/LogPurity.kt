package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.LogFunctions
import org.objectweb.asm.Opcodes.ACONST_NULL
import org.objectweb.asm.Opcodes.ALOAD
import org.objectweb.asm.Opcodes.ANEWARRAY
import org.objectweb.asm.Opcodes.ASTORE
import org.objectweb.asm.Opcodes.BIPUSH
import org.objectweb.asm.Opcodes.DCMPG
import org.objectweb.asm.Opcodes.DCONST_1
import org.objectweb.asm.Opcodes.DNEG
import org.objectweb.asm.Opcodes.DREM
import org.objectweb.asm.Opcodes.DUP
import org.objectweb.asm.Opcodes.GETFIELD
import org.objectweb.asm.Opcodes.GETSTATIC
import org.objectweb.asm.Opcodes.I2L
import org.objectweb.asm.Opcodes.I2S
import org.objectweb.asm.Opcodes.IADD
import org.objectweb.asm.Opcodes.IASTORE
import org.objectweb.asm.Opcodes.IDIV
import org.objectweb.asm.Opcodes.ILOAD
import org.objectweb.asm.Opcodes.INEG
import org.objectweb.asm.Opcodes.INSTANCEOF
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Opcodes.IREM
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.ISHL
import org.objectweb.asm.Opcodes.LCMP
import org.objectweb.asm.Opcodes.LDC
import org.objectweb.asm.Opcodes.LDIV
import org.objectweb.asm.Opcodes.LREM
import org.objectweb.asm.Opcodes.LXOR
import org.objectweb.asm.Opcodes.NEW
import org.objectweb.asm.Opcodes.NEWARRAY
import org.objectweb.asm.Opcodes.POP
import org.objectweb.asm.Opcodes.RETURN
import org.objectweb.asm.Opcodes.SASTORE
import org.objectweb.asm.Opcodes.SIPUSH
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.IincInsnNode
import org.objectweb.asm.tree.InvokeDynamicInsnNode
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TypeInsnNode
import org.objectweb.asm.tree.VarInsnNode

internal const val LAMBDA_FACTORY = "java/lang/invoke/LambdaMetafactory"
private const val CONCAT_FACTORY = "java/lang/invoke/StringConcatFactory"
private const val BUILDER = "java/lang/StringBuilder"
private const val TO_STRING = "()Ljava/lang/String;"

// Division and remainder throw on zero, so they are left out.
private val BINARY = (IADD..DREM) + (ISHL..LXOR) + (LCMP..DCMPG) - setOf(IDIV, LDIV, IREM, LREM)
private val UNARY = (INEG..DNEG) + (I2L..I2S)
private val BUILDER_METHODS = setOf("<init>", "append", "toString")
private val VALUE_METHODS = setOf("valueOf", "toString")
private val VALUE_OWNERS =
    listOf(
        "String",
        "Integer",
        "Long",
        "Double",
        "Float",
        "Boolean",
        "Short",
        "Byte",
        "Character",
    ).map { "java/lang/$it" }

// kotlinc's way for a class to read a private property's field; the accessor of a custom getter has no `$p`.
private fun isFieldAccessor(name: String) = name.startsWith("access\$get") && name.endsWith("\$p")

// A value on the simulated stack: made by the code itself (a new builder or array), read from a local or a field, or
// anything else.
private enum class Tag { FRESH, LOADED, OTHER }

/**
 * Whether code only builds the values a log call takes and makes listed calls, so that running it or not changes
 * nothing but the log. Allowed: constants, loads, field reads, arithmetic but division, comparisons, jumps inside the
 * code, kotlinc's accessor for a private property's field, string concatenation (`invokedynamic`, or a
 * `StringBuilder` the code creates), `valueOf` and `toString` of the boxes and `String`, `toString()` of a loaded
 * value, new arrays the code fills (varargs), and listed calls.
 * Nothing else: no other call, cast, `throw`, store to a field, to a variable, or to an element of an array the code
 * did not create (a new array may go to a temporary local, kotlinc's varargs spill).
 * [ownLocals] also allows stores to locals and returns, for a whole lambda, whose locals are its own. Where the code
 * has jumps the stack is not followed, so there a builder, an array store and `toString()` are not accepted.
 */
internal class LogPurity(
    private val functions: LogFunctions,
) {
    fun isPure(
        method: MethodNode,
        region: List<AbstractInsnNode>,
        end: LabelNode?,
        ownLocals: Boolean,
    ): Boolean {
        val code = region.filter { it.opcode >= 0 }
        val tracked = code.none { it is JumpInsnNode }
        val walk = Walk(functions, region.toSet(), end, ownLocals, tracked) { isTemporary(method, region, it) }
        return code.all(walk::accepts)
    }

    // Needs debug info: without the variable table nothing says that the slot is not a variable.
    private fun isTemporary(
        method: MethodNode,
        region: List<AbstractInsnNode>,
        slot: Int,
    ): Boolean {
        val variables = method.localVariables.orEmpty()
        val from = method.instructions.indexOf(region.first())
        val to = method.instructions.indexOf(region.last())
        return variables.isNotEmpty() &&
            variables.none {
                it.index == slot &&
                    method.instructions.indexOf(it.start) <= to &&
                    method.instructions.indexOf(it.end) >= from
            }
    }
}

private class Walk(
    private val functions: LogFunctions,
    private val inside: Set<AbstractInsnNode>,
    private val end: LabelNode?,
    private val ownLocals: Boolean,
    private val tracked: Boolean,
    private val isTemporary: (Int) -> Boolean,
) {
    private val stack = ArrayList<Tag>()
    private val locals = HashMap<Int, Tag>()

    private fun pop(count: Int = 1): Tag {
        var last = Tag.OTHER
        repeat(count) { last = if (tracked) stack.removeLastOrNull() ?: Tag.OTHER else Tag.OTHER }
        return last
    }

    private fun push(tag: Tag = Tag.OTHER) {
        if (tracked) stack += tag
    }

    fun accepts(insn: AbstractInsnNode): Boolean =
        when (insn) {
            is MethodInsnNode -> call(insn)
            is InvokeDynamicInsnNode -> indy(insn)
            is JumpInsnNode -> insn.label === end || insn.label in inside
            is TypeInsnNode -> type(insn)
            is FieldInsnNode -> field(insn)
            is VarInsnNode -> variable(insn)
            is IincInsnNode -> ownLocals
            else -> plain(insn.opcode)
        }

    // Outside a whole lambda only a new array may be stored, to a slot no variable of the method uses there: kotlinc
    // spills a varargs array to a temporary.
    private fun variable(insn: VarInsnNode): Boolean {
        if (insn.opcode in ILOAD..ALOAD) {
            push(if (insn.opcode == ALOAD) locals[insn.`var`] ?: Tag.LOADED else Tag.OTHER)
            return true
        }
        val tag = pop()
        locals[insn.`var`] = tag
        return ownLocals || insn.opcode == ASTORE && tag == Tag.FRESH && isTemporary(insn.`var`)
    }

    private fun field(insn: FieldInsnNode): Boolean {
        if (insn.opcode == GETFIELD) pop()
        push(Tag.LOADED)
        return insn.opcode == GETFIELD || insn.opcode == GETSTATIC
    }

    private fun type(insn: TypeInsnNode): Boolean {
        when (insn.opcode) {
            NEW -> push(Tag.FRESH)
            ANEWARRAY -> pop().also { push(Tag.FRESH) }
            INSTANCEOF -> pop().also { push() }
        }
        return insn.opcode == NEW && insn.desc == BUILDER || insn.opcode == ANEWARRAY || insn.opcode == INSTANCEOF
    }

    private fun indy(insn: InvokeDynamicInsnNode): Boolean {
        pop(Type.getArgumentTypes(insn.desc).size)
        push()
        return insn.bsm.owner == LAMBDA_FACTORY || insn.bsm.owner == CONCAT_FACTORY
    }

    // The receiver of an instance call sits below its arguments.
    private fun call(insn: MethodInsnNode): Boolean {
        pop(Type.getArgumentTypes(insn.desc).size)
        val receiver = if (insn.opcode == INVOKESTATIC) Tag.OTHER else pop()
        if (Type.getReturnType(insn.desc) != Type.VOID_TYPE) {
            push(if (insn.owner == BUILDER && insn.name == "append") receiver else Tag.OTHER)
        }
        return when {
            functions.isLog(insn.owner, insn.name) -> true
            insn.owner == BUILDER -> receiver == Tag.FRESH && insn.name in BUILDER_METHODS
            insn.opcode == INVOKESTATIC ->
                isFieldAccessor(insn.name) || insn.owner in VALUE_OWNERS && insn.name in VALUE_METHODS
            else -> insn.name == "toString" && insn.desc == TO_STRING && receiver == Tag.LOADED
        }
    }

    private fun step(
        pops: Int,
        result: Tag?,
    ): Boolean {
        pop(pops)
        result?.let(::push)
        return true
    }

    private fun plain(op: Int): Boolean =
        when (op) {
            in ACONST_NULL..DCONST_1, BIPUSH, SIPUSH, LDC -> step(0, Tag.OTHER)
            // Only the array a vararg call is built from: the one the code itself created.
            in IASTORE..SASTORE -> pop(2).let { pop() == Tag.FRESH }
            POP -> step(1, null)
            DUP -> step(0, stack.lastOrNull().takeIf { tracked } ?: Tag.OTHER)
            NEWARRAY -> step(1, Tag.FRESH)
            in BINARY -> step(2, Tag.OTHER)
            in UNARY -> step(1, Tag.OTHER)
            in IRETURN..RETURN -> ownLocals
            else -> false
        }
}
