package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.ClassInfo
import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.Site
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.objectweb.asm.Opcodes.ACONST_NULL
import org.objectweb.asm.Opcodes.ANEWARRAY
import org.objectweb.asm.Opcodes.ARETURN
import org.objectweb.asm.Opcodes.ICONST_0
import org.objectweb.asm.Opcodes.NEWARRAY
import org.objectweb.asm.Opcodes.POP
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.InsnList
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.IntInsnNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TypeInsnNode

private const val STRING = "Ljava/lang/String;"

private val UNSIGNED_ARRAYS = setOf("kotlin/UByteArray", "kotlin/UShortArray", "kotlin/UIntArray", "kotlin/ULongArray")

/** Replaces a returned array, List, Set, Map or Collection with an empty one, and a non-null String with "". */
internal object EmptyReturnsOperator : Operator {
    override val id = OperatorId("empty-returns")

    override fun sites(
        method: MethodNode,
        cls: ClassInfo,
    ): List<Site> {
        val string = isNonNullString(method, cls)
        if (!string && !hasEmptyValue(method.returned)) return emptyList()
        val values = ReturnedValues(method)
        return method.instructions
            .filter { it.opcode == ARETURN }
            .filterNot { returnsEmptyAlready(it, values) }
            // A non-null String method returns null only after a throw (a lateinit getter's): unreachable.
            .filterNot { string && values.pusher(it)?.opcode == ACONST_NULL }
            .map { Site(it, if (string) "areturn -> \"\"" else "areturn -> empty") }
    }

    // The original ARETURN stays and returns the pushed empty value.
    override fun apply(
        method: MethodNode,
        site: Site,
    ) = method.instructions.insertBefore(
        site.instruction,
        InsnList().apply {
            add(InsnNode(POP))
            add(if (returnsString(method)) InsnList().apply { add(LdcInsnNode("")) } else emptyValue(method.returned))
        },
    )

    // A nullable or unknown String return is null-returns' site; "" is the Kotlin-meaningful mutant of a non-null one.
    // A name with '-' is mangled for a value class: its String may be a value class's underlying value, whose
    // init block "" would bypass.
    private fun isNonNullString(
        method: MethodNode,
        cls: ClassInfo,
    ) = returnsString(method) && cls.declaresNonNull(method) && '-' !in method.name

    private fun returnsString(method: MethodNode) = method.returned == STRING

    private val MethodNode.returned get() = Type.getReturnType(desc).descriptor

    private fun returnsEmptyAlready(
        ret: AbstractInsnNode,
        values: ReturnedValues,
    ): Boolean =
        when (val pusher = values.pusher(ret)) {
            is MethodInsnNode -> pusher.isEmptyFactoryCall() || wrapsEmpty(pusher, values)
            is TypeInsnNode -> pusher.opcode == ANEWARRAY && values.pusher(pusher)?.opcode == ICONST_0
            is IntInsnNode -> pusher.opcode == NEWARRAY && values.pusher(pusher)?.opcode == ICONST_0
            is LdcInsnNode -> pusher.cst == ""
            else -> false
        }

    // A value class is erased to its underlying value, so its `constructor-impl` call returns what it takes: an
    // unsigned array of size 0 (`UByteArray(0)`), or a wrapped value that is itself already empty.
    private fun wrapsEmpty(
        call: MethodInsnNode,
        values: ReturnedValues,
    ): Boolean {
        val argument = Type.getArgumentTypes(call.desc).singleOrNull()
        return when {
            call.name != "constructor-impl" || argument == null -> false
            argument == Type.INT_TYPE -> call.owner in UNSIGNED_ARRAYS && values.pusher(call)?.opcode == ICONST_0
            else -> argument == Type.getReturnType(call.desc) && returnsEmptyAlready(call, values)
        }
    }
}
