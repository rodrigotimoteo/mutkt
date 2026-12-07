package com.github.rodrigotimoteo.mutkt.gradle

import com.android.build.api.artifact.ScopedArtifact
import com.android.build.api.variant.AndroidComponentsExtension
import com.android.build.api.variant.HasUnitTest
import com.android.build.api.variant.ScopedArtifacts
import com.android.build.api.variant.UnitTest
import com.android.build.api.variant.Variant
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test

/**
 * Does nothing in a Kotlin Multiplatform module, whose JVM target gets the tasks (see [wireMultiplatform]). Otherwise
 * registers the MutKt tasks for the variant the `variant` DSL names, reading the classes from AGP and the tests from
 * `testTask`, by default the variant's unit-test task; fails the build, once AGP created its variants, unless that
 * variant has unit tests.
 */
internal fun Project.wireAndroid(extension: MutKtExtension) {
    // Kotlin Multiplatform may be applied after AGP, so it is looked up again once the script has been evaluated.
    val multiplatform = { pluginManager.hasPlugin(MULTIPLATFORM_PLUGIN) }
    // A value rather than a convention, so add() extends the defaults and set() replaces them.
    extension.excludedClasses.addAll(
        providers.provider { if (multiplatform()) emptyList() else ANDROID_GENERATED_CLASSES },
    )
    // Applied after AGP, Kotlin Multiplatform replaces this convention with its own.
    if (!multiplatform()) extension.testTask.convention(extension.variant.map(::unitTestTaskName))
    val components = extensions.getByType(AndroidComponentsExtension::class.java)
    // Variant name to whether it has a unit-test component.
    val variants = mutableMapOf<String, Boolean>()
    components.onVariants(components.selector().all()) { variant: Variant ->
        if (multiplatform()) return@onVariants
        val unitTest = (variant as? HasUnitTest)?.unitTest
        variants[variant.name] = unitTest != null
        if (unitTest != null && variant.name == extension.variant.get()) {
            registerAndroidMutkt(extension, variant, unitTest)
        }
    }
    // Registered after AGP's own afterEvaluate, which runs the onVariants callbacks.
    afterEvaluate {
        if (multiplatform()) return@afterEvaluate
        val wanted = extension.variant.get()
        val problem =
            when (variants[wanted]) {
                null -> "MutKt cannot find variant '$wanted'"
                false -> "MutKt variant '$wanted' has no unit tests"
                true -> null
            }
        val choices = variants.filterValues { hasUnitTest -> hasUnitTest }.keys.sorted()
        if (problem != null) {
            throw GradleException("$problem; variants with unit tests: ${choices.joinToString().ifEmpty { "none" }}")
        }
        // Another variant's tests would run against classes they were not compiled with.
        otherVariantTestTask(extension.testTask.get(), wanted, variants.keys)?.let { message ->
            throw GradleException(message)
        }
    }
}

private fun Project.registerAndroidMutkt(
    extension: MutKtExtension,
    variant: Variant,
    unitTest: UnitTest,
) {
    val test = providers.provider { testTask(extension.testTask.get()) }
    val sources = listOfNotNull(variant.sources.java?.all, variant.sources.kotlin?.all)
    val tasks =
        registerMutkt(MutKtAndroidTask::class.java, extension, test) { task ->
            task.classesDirs.from(task.classJars, task.classDirectories)
            task.testClassesDirs.from(test.map { it.testClassesDirs })
            task.testRuntimeClasspath.from(
                test.map { it.classpath },
                // Through the Test task, so it is created (and may add test dependencies) before the lookup resolves.
                missingPlatformLauncher(test.map { unitTest.runtimeConfiguration }, extension.engines),
            )
            task.compileClasspath.from(variant.compileClasspath)
            task.sourceDirs.from(sources)
            task.buildDirectory.set(layout.buildDirectory)
            task.variant.set(variant.name)
        }
    // mutkt leaves Test tasks out of the graph; a baseline failure reports whether any was in it.
    gradle.taskGraph.whenReady { graph ->
        val tests = graph.allTasks.any { it is Test }
        graph.allTasks.filterIsInstance<MutKtAndroidTask>().forEach { it.testTaskInGraph.set(tests) }
    }
    tasks.forEach { task ->
        variant.artifacts
            .forScope(ScopedArtifacts.Scope.PROJECT)
            .use(task)
            .toGet(ScopedArtifact.CLASSES, MutKtAndroidTask::classJars, MutKtAndroidTask::classDirectories)
    }
}
