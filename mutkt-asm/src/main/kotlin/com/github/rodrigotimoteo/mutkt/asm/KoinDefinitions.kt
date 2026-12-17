package com.github.rodrigotimoteo.mutkt.asm

import org.objectweb.asm.Opcodes.ACC_PRIVATE
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodNode

// Koin's Definition<T> is `Scope.(ParametersHolder) -> T`, the lambda of single, factory, scoped, viewModel and worker.
// The registration functions are inline, so the call is gone from the caller; the lambda's own parameter types stay.
private const val DEFINITION_PARAMS = "Lorg/koin/core/scope/Scope;Lorg/koin/core/parameter/ParametersHolder;"

// kotlinc 2 writes the lambda as a private `$lambda` method (captured values come before the parameters), kotlinc 1.x
// as the `invoke` of a Lambda subclass.
internal fun ClassNode.isKoinDefinition(method: MethodNode) =
    method.desc.substringBefore(')').endsWith(DEFINITION_PARAMS) &&
        if (superName == "kotlin/jvm/internal/Lambda") {
            method.name == "invoke"
        } else {
            method.access and ACC_PRIVATE != 0 && "\$lambda" in method.name
        }
