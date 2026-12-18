package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.Opcodes.ACC_STATIC
import org.objectweb.asm.Opcodes.ACONST_NULL
import org.objectweb.asm.Opcodes.ALOAD
import org.objectweb.asm.Opcodes.ARETURN
import org.objectweb.asm.Opcodes.ASTORE
import org.objectweb.asm.Opcodes.CHECKCAST
import org.objectweb.asm.Opcodes.DLOAD
import org.objectweb.asm.Opcodes.DRETURN
import org.objectweb.asm.Opcodes.FLOAD
import org.objectweb.asm.Opcodes.FRETURN
import org.objectweb.asm.Opcodes.GETFIELD
import org.objectweb.asm.Opcodes.GETSTATIC
import org.objectweb.asm.Opcodes.ICONST_0
import org.objectweb.asm.Opcodes.ILOAD
import org.objectweb.asm.Opcodes.INVOKEINTERFACE
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.ISTORE
import org.objectweb.asm.Opcodes.LLOAD
import org.objectweb.asm.Opcodes.LRETURN
import org.objectweb.asm.Opcodes.NOP
import org.objectweb.asm.Opcodes.PUTFIELD
import org.objectweb.asm.Opcodes.PUTSTATIC
import org.objectweb.asm.Opcodes.RETURN
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode

private const val SPILL_LENGTH = 3

private val DELEGATE_OPERATORS = setOf("getValue", "setValue")

// What the extracted accessor of a local delegated property is made of besides the operator call.
private val LOCAL_DELEGATE_OPS =
    setOf(
        NOP,
        ACONST_NULL,
        ICONST_0,
        ILOAD,
        LLOAD,
        FLOAD,
        DLOAD,
        ALOAD,
        ISTORE,
        ASTORE,
        CHECKCAST,
        IRETURN,
        LRETURN,
        FRETURN,
        DRETURN,
        ARETURN,
        RETURN,
    )

// An accessor kotlinc writes for a property, so it holds no logic of the user's: a getter or setter whose body only
// reads or writes the field named after it, an accessor of a delegated property (the only code reading its
// `$delegate` field), and the static `fn$lambda$N(delegate)` extracted for a local delegated property.
// A getter that returns another field or computes anything is the user's.
internal fun ClassNode.isPropertyAccessor(method: MethodNode): Boolean =
    isBackingFieldAccessor(method) ||
        readsDelegate(method) ||
        isLocalDelegateAccessor(method) ||
        forwardsToOuterField(method)

// The field of a companion property is private static in the outer class, so the companion's accessor is a single
// call of the outer's synthetic `access$getX$cp` or `access$setX$cp` (the accessor's own name between the markers).
private fun ClassNode.forwardsToOuterField(method: MethodNode): Boolean {
    val code = withoutNullChecks(method.instructions.filter { it.opcode >= 0 })
    val call = code.getOrNull(code.size - 2) as? MethodInsnNode ?: return false
    return call.opcode == INVOKESTATIC &&
        call.name == "access\$${method.name}\$cp" &&
        call.desc == method.desc &&
        name.startsWith("${call.owner}\$") &&
        code.last().opcode == Type.getReturnType(method.desc).getOpcode(IRETURN) &&
        code.dropLast(2).map(::loadOf) == parameterLoads(method.desc, firstSlot = 1)
}

private fun ClassNode.isBackingFieldAccessor(method: MethodNode): Boolean {
    val code = withoutNullChecks(method.instructions.filter { it.opcode >= 0 })
    val field = code.getOrNull(code.size - 2) as? FieldInsnNode ?: return false
    return field.owner == name &&
        when (field.opcode) {
            GETFIELD, GETSTATIC -> isGetterOf(method, field, code)
            PUTFIELD, PUTSTATIC -> isSetterOf(method, field, code)
            else -> false
        }
}

private fun isGetterOf(
    method: MethodNode,
    field: FieldInsnNode,
    code: List<AbstractInsnNode>,
) = Type.getArgumentTypes(method.desc).isEmpty() &&
    code.last().opcode == Type.getReturnType(method.desc).getOpcode(IRETURN) &&
    code.dropLast(2).map(::loadOf) == receiverLoads(field) &&
    accessesField(method.name, field.name, getter = true)

private fun isSetterOf(
    method: MethodNode,
    field: FieldInsnNode,
    code: List<AbstractInsnNode>,
) = Type.getArgumentTypes(method.desc).size == 1 &&
    code.last().opcode == RETURN &&
    code.dropLast(2).map(::loadOf) == receiverLoads(field) + parameterLoads(method.desc, firstSlot(method)) &&
    accessesField(method.name, field.name, getter = false)

private fun receiverLoads(field: FieldInsnNode) =
    if (field.opcode == GETFIELD || field.opcode == PUTFIELD) listOf(ALOAD to 0) else emptyList()

private fun firstSlot(method: MethodNode) = if (method.access and ACC_STATIC != 0) 0 else 1

// kotlinc names the accessors of `label` getLabel and setLabel, those of a Boolean `isOpen` isOpen and setOpen.
private fun accessesField(
    accessor: String,
    field: String,
    getter: Boolean,
): Boolean {
    val prefix = if (getter) "get" else "set"
    // A value class in the signature mangles the name to "getSize-<hash>", an internal property to "getSize$<module>".
    val name = accessor.substringBefore('-').substringBefore('$')
    val property = name.removePrefix(prefix)
    return when {
        getter && accessor.startsWith("is") -> name == field
        !accessor.startsWith(prefix) || property.isEmpty() -> false
        else -> field == property || field == property.replaceFirstChar(Char::lowercaseChar) || field == "is$property"
    }
}

// The accessor of `x` is the getX or setX that reads `x$delegate` and does nothing else. A method that reads the
// delegate and computes more, or reaches it through the private getter, is the user's.
private fun ClassNode.readsDelegate(method: MethodNode): Boolean {
    val code = method.instructions.filter { it.opcode >= 0 }
    val fields = code.filterIsInstance<FieldInsnNode>()
    val delegate = fields.singleOrNull { it.owner == name && it.name.endsWith("\$delegate") }
    val operator = code.filterIsInstance<MethodInsnNode>().singleOrNull { it.name in DELEGATE_OPERATORS }
    if (delegate == null || operator == null) return false
    val property = delegate.name.removeSuffix("\$delegate")
    return if (operator.name == "getValue") {
        val returnsValue = code.last().opcode == Type.getReturnType(method.desc).getOpcode(IRETURN)
        returnsValue && accessesField(method.name, property, getter = true)
    } else {
        code.last().opcode == RETURN && accessesField(method.name, property, getter = false)
    }
}

// The inlined getValue/setValue spills its receiver, the delegate, right at the start (a user lambda that reads
// `state.value` does not), and its call is the only one that is not boxing.
private fun isLocalDelegateAccessor(method: MethodNode): Boolean {
    val code = method.instructions.filter { it.opcode >= 0 }
    val calls = code.filterIsInstance<MethodInsnNode>().filterNot(::isConversion)
    val spill =
        code
            .take(SPILL_LENGTH)
            .filter { it.opcode != CHECKCAST }
            .map { it.opcode }
            .take(2) == listOf(ALOAD, ASTORE)
    return method.access and ACC_STATIC != 0 &&
        method.name.substringAfterLast("\$lambda\$", "").let { it.isNotEmpty() && it.all(Char::isDigit) } &&
        calls.singleOrNull()?.let {
            it.opcode == INVOKEINTERFACE &&
                it.name in DELEGATE_OPERATORS
        } == true &&
        spill &&
        code.filterNot { it is MethodInsnNode }.all { it.opcode in LOCAL_DELEGATE_OPS }
}
