package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.TestId
import java.lang.reflect.Modifier

// @Nested classes run through their enclosing class; selecting them too would run them twice.
internal fun isRunnableRoot(type: Class<*>) =
    !type.isSynthetic &&
        !type.isAnonymousClass &&
        (type.enclosingClass == null || Modifier.isStatic(type.modifiers))

// Under useJUnit() the Test task never loads a class without tests. Vintage does, and fails the whole discovery when
// such a class has a method it cannot list (a Robolectric shadow naming a hidden framework type).
internal fun brokenHelpers(
    engines: List<String>,
    classes: Map<String, ByteArray>,
): (Class<*>) -> Boolean {
    val vintageOnly = engines == listOf(VINTAGE_ENGINE)
    return { type -> vintageOnly && isBrokenHelper(type, classes) }
}

internal fun selectRoots(
    selected: Map<String, List<String>>,
    loader: ClassLoader,
    isBroken: (Class<*>) -> Boolean,
    onSkipped: (String) -> Unit,
): List<Selected> {
    val (broken, roots) =
        selected
            .map { (name, methods) -> Selected(loader.loadClass(name), methods) }
            .filter { isRunnableRoot(it.type) }
            .partition { isBroken(it.type) }
    if (broken.isNotEmpty()) {
        val names = broken.joinToString { it.type.name }
        onSkipped("Skipped classes without JUnit 4 tests whose methods cannot be listed: $names")
    }
    return roots
}

private fun isBrokenHelper(
    type: Class<*>,
    classes: Map<String, ByteArray>,
) = !listsMethods(type) && hierarchy(type).none { isJUnit4Test(it, classes) }

private fun hierarchy(type: Class<*>) = generateSequence<Class<*>>(type) { it.superclass }

private fun listsMethods(type: Class<*>) =
    try {
        type.methods
        hierarchy(type).forEach { it.declaredMethods }
        true
    } catch (_: LinkageError) {
        false
    }

// Reflection cannot say which methods such a class has, so its constant pool is searched for the annotations and the
// return type of a static suite().
private fun isJUnit4Test(
    type: Class<*>,
    classes: Map<String, ByteArray>,
): Boolean {
    val file = type.name.replace('.', '/') + ".class"
    val bytes = classes[type.name] ?: type.classLoader?.getResourceAsStream(file)?.use { it.readBytes() }
    val text = bytes?.toString(Charsets.ISO_8859_1).orEmpty()
    return type.name == "junit.framework.TestCase" || JUNIT4_MARKERS.any { it in text }
}

private val JUNIT4_MARKERS = listOf("Lorg/junit/Test;", "Lorg/junit/runner/RunWith;", "Ljunit/framework/Test;")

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
