package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.TestId
import java.lang.reflect.Modifier

// @Nested classes run through their enclosing class; selecting them too would run them twice.
internal fun isRunnableRoot(type: Class<*>) =
    !type.isSynthetic &&
        !type.isAnonymousClass &&
        (type.enclosingClass == null || Modifier.isStatic(type.modifiers))

// A class that any entry names whole runs whole, else only its listed methods; classes keep their first position.
internal fun methodsByClass(tests: List<TestId>): Map<String, List<String>> =
    tests.groupBy { it.className }.mapValues { (_, tests) ->
        if (tests.any { it.isClass }) emptyList() else tests.mapNotNull { it.method }
    }

// A test class to run: all of it when [methods] (engine unique ids) is empty.
internal class Selected(
    val type: Class<*>,
    val methods: List<String>,
)
