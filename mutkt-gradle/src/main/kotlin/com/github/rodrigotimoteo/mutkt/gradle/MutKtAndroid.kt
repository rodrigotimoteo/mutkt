package com.github.rodrigotimoteo.mutkt.gradle

import com.android.build.api.artifact.ScopedArtifact
import com.android.build.api.variant.AndroidComponentsExtension
import com.android.build.api.variant.HasUnitTest
import com.android.build.api.variant.ScopedArtifacts
import com.android.build.api.variant.UnitTest
import com.android.build.api.variant.Variant
import com.android.build.api.variant.VariantBuilder
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test

/**
 * Does nothing in a Kotlin Multiplatform module, whose JVM target gets the tasks (see [wireMultiplatform]). Otherwise
 * registers the MutKt tasks for the variant the `variant` DSL names, or, when it is unset, the only variant of the
 * debug build type, reading the classes from AGP and the tests from `testTask`, by default the variant's unit-test
 * task; fails the build, once AGP created its variants, unless that variant has unit tests.
 */
internal fun Project.wireAndroid(extension: MutKtExtension) {
    // Kotlin Multiplatform may be applied after AGP, so it is looked up again once the script has been evaluated.
    val multiplatform = { pluginManager.hasPlugin(MULTIPLATFORM_PLUGIN) }
    // A value rather than a convention, so add() extends the defaults and set() replaces them.
    extension.excludedClasses.addAll(
        providers.provider { if (multiplatform()) emptyList() else ANDROID_GENERATED_CLASSES },
    )
    // The variant in use, for the testTask default once AGP created the variants.
    val chosen = objects.property(String::class.java)
    // Applied after AGP, Kotlin Multiplatform replaces this convention with its own.
    if (!multiplatform()) extension.testTask.convention(extension.variant.orElse(chosen).map(::unitTestTaskName))
    val components = extensions.getByType(AndroidComponentsExtension::class.java)
    // Variant name to whether it has a unit-test component.
    val variants = mutableMapOf<String, Boolean>()
    // Every beforeVariants callback, the build's own too, ran before the first onVariants, so enable is final then and
    // only the variants AGP goes on to create count.
    val debugBuilders = mutableListOf<VariantBuilder>()

    fun debugVariants() = debugBuilders.filter { it.enable }.map { it.name }
    components.beforeVariants(components.selector().all()) { builder: VariantBuilder ->
        if (builder.buildType == DEBUG_BUILD_TYPE) debugBuilders += builder
    }
    components.onVariants(components.selector().all()) { variant: Variant ->
        if (multiplatform()) return@onVariants
        val unitTest = (variant as? HasUnitTest)?.unitTest
        variants[variant.name] = unitTest != null
        val explicit = extension.variant.orNull
        if (unitTest != null && variant.name == (explicit ?: debugVariants().singleOrNull())) {
            chosen.set(variant.name)
            registerAndroidMutkt(
                extension,
                variant,
                unitTest,
                picked =
                    explicit == null && variant.name != DEFAULT_VARIANT,
            )
        }
    }
    // Registered after AGP's own afterEvaluate, which runs the onVariants callbacks.
    afterEvaluate {
        if (multiplatform()) return@afterEvaluate
        variantProblem(extension.variant.orNull, debugVariants(), variants)?.let { problem ->
            throw GradleException(problem)
        }
        // Another variant's tests would run against classes they were not compiled with.
        otherVariantTestTask(extension.testTask.get(), chosen.get(), variants.keys)?.let { message ->
            throw GradleException(message)
        }
    }
}

private const val DEBUG_BUILD_TYPE = "debug"

private fun Project.registerAndroidMutkt(
    extension: MutKtExtension,
    variant: Variant,
    unitTest: UnitTest,
    picked: Boolean,
) {
    val test = providers.provider { testTask(extension.testTask.get()) }
    val sources = listOfNotNull(variant.sources.java?.all, variant.sources.kotlin?.all)
    val mutkt =
        registerMutkt(MutKtAndroidTask::class.java, extension, test) { task ->
            task.classesDirs.from(task.classJars, task.classDirectories)
            task.testClassesDirs.from(test.map { it.testClassesDirs })
            task.testRuntimeClasspath.from(
                test.map { it.classpath },
                // Through the Test task, so it is created (and may add test dependencies) before the lookup resolves.
                missingPlatformLauncher(test.map { unitTest.runtimeConfiguration }, extension.engines, android = true),
            )
            task.compileClasspath.from(variant.compileClasspath)
            task.sourceDirs.from(sources)
            task.testSourceDirs.from(listOfNotNull(unitTest.sources.java?.all, unitTest.sources.kotlin?.all))
            task.buildDirectory.set(layout.buildDirectory)
            task.variant.set(variant.name)
            if (picked) {
                val name = variant.name
                val note = "MutKt tests variant $name, the only debug variant; set `variant` to choose another"
                task.doFirst { it.logger.lifecycle(note) }
            }
        }
    // mutkt leaves Test tasks out of the graph; a baseline failure reports whether one of this project's was in it. Not
    // graph.allTasks, which isolated projects forbid: it lists the tasks of other projects too. The names are read when
    // the graph is ready: AGP may register unit-test tasks after this callback.
    val prefix = path.removeSuffix(":")
    gradle.taskGraph.whenReady { graph ->
        val tests = tasks.withType(Test::class.java).names.any { graph.hasTask("$prefix:$it") }
        mutkt.forEach { task -> task.configure { it.testTaskInGraph.set(tests) } }
    }
    mutkt.forEach { task ->
        variant.artifacts
            .forScope(ScopedArtifacts.Scope.PROJECT)
            .use(task)
            .toGet(ScopedArtifact.CLASSES, MutKtAndroidTask::classJars, MutKtAndroidTask::classDirectories)
    }
}
