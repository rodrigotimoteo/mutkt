package com.github.rodrigotimoteo.mutkt.junit

import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType

// No class can declare a method with a dot in its name, so the lookup always misses.
private const val NO_SUCH_METHOD = "mutkt.link"

// Links (verifies) [type] without initializing it or loading the types its members name. Reflection (declaredMethods)
// also loads every parameter and return type, so a compileOnly type absent at runtime failed it with
// NoClassDefFoundError although the class runs. Resolving a member links its class first.
internal fun link(type: Class<*>) {
    try {
        MethodHandles
            .privateLookupIn(type, MethodHandles.lookup())
            .findStatic(type, NO_SUCH_METHOD, MethodType.methodType(Void.TYPE))
    } catch (_: NoSuchMethodException) {
        // Linked: the class verified and only the member is missing.
    } catch (e: IllegalAccessException) {
        // A class that fails to link surfaces here, its LinkageError as the cause. Without a cause (a java.* type
        // privateLookupIn refuses) it is rethrown as is; linked classes are always project classes in an open module.
        throw e.cause as? LinkageError ?: e
    }
}
