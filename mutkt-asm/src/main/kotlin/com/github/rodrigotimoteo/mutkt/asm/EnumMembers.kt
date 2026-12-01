package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.Opcodes.ACC_ENUM
import org.objectweb.asm.Opcodes.ALOAD
import org.objectweb.asm.Opcodes.ARETURN
import org.objectweb.asm.Opcodes.CHECKCAST
import org.objectweb.asm.Opcodes.GETSTATIC
import org.objectweb.asm.Opcodes.INVOKESTATIC
import org.objectweb.asm.Opcodes.INVOKEVIRTUAL
import org.objectweb.asm.Opcodes.LDC
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TypeInsnNode
import org.objectweb.asm.tree.VarInsnNode

private const val OBJECT = "java/lang/Object"

/**
 * True for the values() and valueOf(String) javac and kotlinc generate in an enum class, and kotlinc's getEntries().
 * Neither compiler accepts a user declaration of these; the body is compared so another compiler's member stays.
 */
internal fun ClassNode.isGeneratedEnumMember(method: MethodNode) =
    access and ACC_ENUM != 0 &&
        generatedEnumBodies()[method.name + method.desc] ==
        method.instructions.filter { it.opcode >= 0 }.map { it.shape() }

private fun ClassNode.generatedEnumBodies(): Map<String, List<String>> {
    val array = "[L$name;"
    return mapOf(
        "values()$array" to
            listOf(
                "$GETSTATIC $name.\$VALUES$array",
                "$INVOKEVIRTUAL $OBJECT.clone()L$OBJECT;",
                "$CHECKCAST $array",
                "$ARETURN",
            ),
        "valueOf(Ljava/lang/String;)L$name;" to
            listOf(
                "$LDC L$name;",
                "$ALOAD 0",
                "$INVOKESTATIC java/lang/Enum.valueOf(Ljava/lang/Class;Ljava/lang/String;)Ljava/lang/Enum;",
                "$CHECKCAST $name",
                "$ARETURN",
            ),
        "getEntries()Lkotlin/enums/EnumEntries;" to
            listOf("$GETSTATIC $name.\$ENTRIESLkotlin/enums/EnumEntries;", "$ARETURN"),
    )
}

// javac calls clone() on the array type, kotlinc on Object.
private fun AbstractInsnNode.shape(): String =
    when (this) {
        is FieldInsnNode -> "$opcode $owner.$name$desc"
        is MethodInsnNode -> "$opcode ${if (owner.startsWith('[')) OBJECT else owner}.$name$desc"
        is TypeInsnNode -> "$opcode $desc"
        is LdcInsnNode -> "$opcode $cst"
        is VarInsnNode -> "$opcode ${`var`}"
        else -> "$opcode"
    }
