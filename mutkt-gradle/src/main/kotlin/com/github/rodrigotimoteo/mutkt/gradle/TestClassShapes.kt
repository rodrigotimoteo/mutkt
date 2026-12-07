package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.ClassFilters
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
 * [specEngines] maps the classes that only the engine of a spec library or JUnit 4 discovers to that engine's id.
 * [jupiter] are the classes that run a Jupiter test method, their own or an inherited one.
 */
internal data class TestClassShapes(
    val classes: List<ClassFile>,
    val supertypes: Map<String, Set<String>>,
    val helpers: Set<String>,
    val nested: Set<String>,
    val specEngines: Map<String, String> = emptyMap(),
    val jupiter: Set<String> = emptySet(),
)

internal fun testClassShapes(classes: List<ClassFile>): TestClassShapes {
    val nodes = classes.associate { it.name to ClassNode().also { node -> ClassReader(it.bytes).accept(node, SKIP) } }
    val supertypes =
        nodes.mapValues { (_, node) ->
            (listOfNotNull(node.superName) + node.interfaces.orEmpty()).map { it.replace('/', '.') }.toSet()
        }
    val tested = declaringOrInheriting(supertypes, declaring(nodes, TEST_ANNOTATIONS))
    // A class's own InnerClasses entry without ACC_STATIC: the child never selects it on its own.
    val nested =
        nodes
            .filterValues { node ->
                node.innerClasses.orEmpty().any { it.name == node.name && it.access and Opcodes.ACC_STATIC == 0 }
            }.keys
    // An abstract class runs on its own never, only through its subclasses.
    val concrete = nodes.filterValues { it.access and Opcodes.ACC_ABSTRACT == 0 }.keys
    val jupiter = concrete intersect declaringOrInheriting(supertypes, declaring(nodes, JUPITER_ANNOTATIONS))
    val specs = specEngines(nodes, supertypes, concrete)
    return TestClassShapes(classes, supertypes, nodes.keys - tested, nested, specs, jupiter)
}

private fun specEngines(
    nodes: Map<String, ClassNode>,
    supertypes: Map<String, Set<String>>,
    concrete: Set<String>,
): Map<String, String> {
    val junit4 = declaring(nodes, setOf(JUNIT4_TEST))

    // A test class inherits the engine of its superclass in the test sources, or of the library one it extends.
    fun engineOf(name: String): String? =
        if (name in junit4) {
            VINTAGE_ENGINE
        } else {
            supertypes[name].orEmpty().firstNotNullOfOrNull { superName ->
                SPEC_SUPERTYPES.entries.firstOrNull { superName.startsWith(it.key) }?.value
                    ?: superName.takeIf { it in nodes }?.let(::engineOf)
            }
        }
    return concrete.mapNotNull { name -> engineOf(name)?.let { name to it } }.toMap()
}

// The [declaring] classes and the test classes below them. A hierarchy has no cycles, so the walk ends at classes
// outside the test sources.
private fun declaringOrInheriting(
    supertypes: Map<String, Set<String>>,
    declaring: Set<String>,
): Set<String> {
    fun reaches(name: String): Boolean =
        name in declaring || supertypes[name].orEmpty().any { it in supertypes && reaches(it) }
    return supertypes.keys.filter(::reaches).toSet()
}

private fun declaring(
    nodes: Map<String, ClassNode>,
    annotations: Set<String>,
): Set<String> =
    nodes
        .filterValues { node ->
            node.methods.any { method -> method.visibleAnnotations.orEmpty().any { it.desc in annotations } }
        }.keys

/** The test classes that can run on their own, helpers included: a Kotest spec has no Jupiter test annotation. */
internal val TestClassShapes.runnable: Set<String> get() = supertypes.keys - nested

/** How many test classes [filter] leaves out, not counting helpers and [nested] classes. */
internal fun TestClassShapes.excludedBy(filter: ClassFilters): Int =
    supertypes.keys.count { it !in helpers && it !in nested && !filter.acceptsClass(it) }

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

private const val JUNIT4_TEST = "Lorg/junit/Test;"

// Jupiter's test method annotations; a custom meta-annotation is missed, which only makes that class a helper.
private val JUPITER_ANNOTATIONS =
    setOf(
        "Lorg/junit/jupiter/api/Test;",
        "Lorg/junit/jupiter/api/RepeatedTest;",
        "Lorg/junit/jupiter/api/TestFactory;",
        "Lorg/junit/jupiter/api/TestTemplate;",
        "Lorg/junit/jupiter/params/ParameterizedTest;",
    )

private val TEST_ANNOTATIONS = JUPITER_ANNOTATIONS + JUNIT4_TEST

// Spec libraries whose classes carry no test annotation, by the package or class prefix of their base classes.
private val SPEC_SUPERTYPES =
    mapOf(
        "io.kotest.core.spec." to "kotest",
        "org.spekframework.spek2.Spek" to "spek2",
        "spock.lang.Specification" to "spock",
    )
