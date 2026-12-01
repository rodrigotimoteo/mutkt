package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.ClassFilters
import com.github.rodrigotimoteo.mutkt.application.Glob
import com.github.rodrigotimoteo.mutkt.application.TestNameFilter
import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import org.gradle.api.GradleException
import org.gradle.api.file.FileTree
import org.objectweb.asm.ClassReader
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.ClassNode
import java.nio.file.Path

/**
 * The compiled test [classes] with what the result history needs from them: each one's direct superclass and
 * interfaces ([supertypes], binary names), and the [helpers], classes that neither declare a JUnit test method nor
 * inherit one from a test-source supertype. No coverage can name a helper, so a change to one must drop the whole
 * history. [nested] are the classes that only run through their enclosing class (inner, local and anonymous).
 */
internal data class TestClassShapes(
    val classes: List<ClassFile>,
    val supertypes: Map<String, Set<String>>,
    val helpers: Set<String>,
    val nested: Set<String>,
)

internal fun testClassShapes(classes: List<ClassFile>): TestClassShapes {
    val nodes = classes.associate { it.name to ClassNode().also { node -> ClassReader(it.bytes).accept(node, SKIP) } }
    val supertypes =
        nodes.mapValues { (_, node) ->
            (listOfNotNull(node.superName) + node.interfaces.orEmpty()).map { it.replace('/', '.') }.toSet()
        }
    val declaring =
        nodes
            .filterValues { node ->
                node.methods.any { method -> method.visibleAnnotations.orEmpty().any { it.desc in TEST_ANNOTATIONS } }
            }.keys

    // A class hierarchy has no cycles, so the walk ends at classes outside the test sources.
    fun runsTests(name: String): Boolean =
        name in declaring || supertypes[name].orEmpty().any { it in nodes && runsTests(it) }
    // A class's own InnerClasses entry without ACC_STATIC: the child never selects it on its own.
    val nested =
        nodes
            .filterValues { node ->
                node.innerClasses.orEmpty().any { it.name == node.name && it.access and Opcodes.ACC_STATIC == 0 }
            }.keys
    return TestClassShapes(classes, supertypes, nodes.keys.filterNot(::runsTests).toSet(), nested)
}

/** The test classes that can run on their own, helpers included: a Kotest spec has no Jupiter test annotation. */
internal val TestClassShapes.runnable: Set<String> get() = supertypes.keys - nested

/** How many test classes [filter] leaves out, not counting helpers and [nested] classes. */
internal fun TestClassShapes.excludedBy(filter: ClassFilters): Int =
    supertypes.keys.count { it !in helpers && it !in nested && !filter.acceptsClass(it) }

/** How many of the test classes in [shapes] the task's includeTests and excludeTests leave out. */
internal fun MutKtTask.excludedTestClasses(shapes: TestClassShapes): Int =
    shapes.excludedBy(ClassFilters(includeTests.get().map(::Glob), excludeTests.get().map(::Glob)))

/** The filter of the Test task MutKt reads. */
internal fun MutKtTask.testNameFilter(): TestNameFilter =
    TestNameFilter(testIncludePatterns.get().toList(), testExcludePatterns.get().toList())

/**
 * Fails, as the Test task would, when its include patterns can match no test class outside [leftOut] (the classes its
 * class-file patterns leave out) and it fails on that.
 */
internal fun MutKtTask.checkTestFilterMatches(
    shapes: TestClassShapes,
    leftOut: Set<String>,
) {
    val filter = testNameFilter()
    if (filter.includes.isEmpty() || !testFailOnNoMatchingTests.get()) return
    // Helpers and nested classes count: a Kotest spec declares no JUnit test method, a pattern may name a nested class.
    if (shapes.supertypes.keys.any { it !in leftOut && filter.mayIncludeClass(it) }) return
    throw GradleException(
        "No test class matches the include patterns ${filter.includes} of the Test task's filter " +
            "(filter.includeTestsMatching); fix them or set filter.failOnNoMatchingTests = false",
    )
}

/**
 * The binary names of the classes in [dir] that the Test task's `include` and `exclude` class-file patterns leave out,
 * matched as Gradle matches them when it scans for test classes.
 */
internal fun MutKtTask.testClassesLeftOut(dir: Path): Set<String> {
    val includes = testClassIncludes.get()
    val excludes = testClassExcludes.get()
    if (includes.isEmpty() && excludes.isEmpty()) return emptySet()
    val all = objects.fileTree().from(dir)
    val kept = all.matching { it.include(includes).exclude(excludes) }
    return all.classNames() - kept.classNames()
}

private fun FileTree.classNames(): Set<String> =
    buildSet {
        visit { file ->
            val path = file.relativePath.pathString
            if (!file.isDirectory && path.endsWith(".class")) add(path.removeSuffix(".class").replace('/', '.'))
        }
    }

private const val SKIP = ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES

// Jupiter's test method annotations (a custom meta-annotation is missed, which only makes that class a helper) and
// JUnit 4's.
private val TEST_ANNOTATIONS =
    setOf(
        "Lorg/junit/jupiter/api/Test;",
        "Lorg/junit/jupiter/api/RepeatedTest;",
        "Lorg/junit/jupiter/api/TestFactory;",
        "Lorg/junit/jupiter/api/TestTemplate;",
        "Lorg/junit/jupiter/params/ParameterizedTest;",
        "Lorg/junit/Test;",
    )
