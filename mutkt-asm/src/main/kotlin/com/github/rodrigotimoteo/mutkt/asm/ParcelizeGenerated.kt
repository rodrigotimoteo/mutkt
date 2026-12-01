package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.Opcodes.ACC_FINAL
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodNode

private val PARCELIZE = setOf("Lkotlinx/parcelize/Parcelize;", "Lkotlinx/android/parcel/Parcelize;")

// The kotlin-parcelize plugin's X$Creator has no line numbers; a hand-written creator (an object or companion) has.
internal fun ClassNode.isParcelizeCreator() =
    name.endsWith("\$Creator") &&
        "android/os/Parcelable\$Creator" in interfaces.orEmpty() &&
        methods.none { it.hasLines() }

// The plugin gives writeToParcel and describeContents the lines where the class starts and ends. It rejects a
// writeToParcel the user declares in a @Parcelize class; a describeContents the user overrides is not final.
internal fun ClassNode.isParcelizeMember(method: MethodNode) =
    invisibleAnnotations.orEmpty().any { it.desc in PARCELIZE } &&
        when (method.name + method.desc) {
            "writeToParcel(Landroid/os/Parcel;I)V" -> true
            "describeContents()I" -> method.access and ACC_FINAL != 0
            else -> false
        }
