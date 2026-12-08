package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test

/** The Test task [name] of this project; fails naming the project's Test tasks when [name] is not one of them. */
internal fun Project.testTask(name: String): Test {
    val tests = tasks.withType(Test::class.java)
    if (name in tests.names) return tasks.named(name, Test::class.java).get()
    val problem =
        if (name in tasks.names) {
            "testTask '$name' in project '$path' is not a Test task"
        } else {
            "cannot find testTask '$name' in project '$path'"
        }
    throw GradleException("MutKt $problem; its Test tasks: ${tests.names.sorted().joinToString().ifEmpty { "none" }}")
}

/** AGP's name for [variant]'s unit-test task (computeTaskName("test") on the unit-test component): a convention. */
internal fun unitTestTaskName(variant: String): String = "test${variant.replaceFirstChar(Char::uppercaseChar)}UnitTest"

/** Why [testTask] cannot test [wanted], when it is the unit-test task of another of [variants]; else null. */
internal fun otherVariantTestTask(
    testTask: String,
    wanted: String,
    variants: Collection<String>,
): String? =
    variants.firstOrNull { it != wanted && unitTestTaskName(it) == testTask }?.let { other ->
        "MutKt testTask '$testTask' runs the unit tests of variant '$other', but variant is '$wanted': " +
            "set variant = '$other' or testTask = '${unitTestTaskName(wanted)}'"
    }

// What the variant DSL defaults to when its build type is the only debug one.
internal const val DEFAULT_VARIANT = "debug"

/**
 * Why no variant can be tested, null when there is one: [explicit] is the `variant` DSL, unset it is the only one of
 * [debugVariants]. [variants] maps each variant to whether it has unit tests.
 */
internal fun variantProblem(
    explicit: String?,
    debugVariants: List<String>,
    variants: Map<String, Boolean>,
): String? {
    val wanted = explicit ?: debugVariants.singleOrNull()
    val problem =
        when {
            wanted == null && debugVariants.isEmpty() -> "MutKt found no variant of the debug build type"
            wanted == null -> "MutKt found several debug variants (${debugVariants.sorted().joinToString()})"
            variants[wanted] == null -> "MutKt cannot find variant '$wanted'"
            variants[wanted] == false -> "MutKt variant '$wanted' has no unit tests"
            else -> return null
        }
    val choices = variants.filterValues { it }.keys.sorted()
    val example = choices.firstOrNull { it in debugVariants } ?: choices.firstOrNull() ?: DEFAULT_VARIANT
    return "$problem; variants with unit tests: ${choices.joinToString().ifEmpty { "none" }}. " +
        "Choose one in the build script, for example mutkt { variant = \"$example\" }"
}
