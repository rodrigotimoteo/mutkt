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
