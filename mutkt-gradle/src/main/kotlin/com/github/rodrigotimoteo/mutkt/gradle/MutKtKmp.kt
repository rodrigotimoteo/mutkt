package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.plugin.KotlinTargetsContainer

/**
 * Registers the MutKt tasks for the JVM target the `target` DSL names, or the only one: its main compilation's classes
 * and sources (the common source sets included), and the Test task `testTask`, by default `<target>Test`. The check
 * runs once the build script declared the targets.
 */
internal fun Project.wireMultiplatform(extension: MutKtExtension) {
    // Loads KGP's classes now, so a class loader that cannot see them fails here, where the plugin explains it.
    val targets = (extensions.getByName("kotlin") as KotlinTargetsContainer).targets
    val target =
        providers.provider {
            val (jvm, others) = targets.partition { it.platformType == KotlinPlatformType.jvm }
            val name = chooseJvmTarget(jvm.map { it.name }, others.map { it.name }, extension.target.orNull)
            targets.getByName(name)
        }
    extension.testTask.convention(target.map { "${it.name}Test" })
    val test = providers.provider { testTask(extension.testTask.get()) }
    val main = target.map { it.compilation("main") }
    registerMutkt(MutKtTask::class.java, extension, test) { task ->
        task.classesDirs.from(main.map { it.output.classesDirs })
        task.testClassesDirs.from(test.map { it.testClassesDirs })
        task.testRuntimeClasspath.from(
            test.map { it.classpath },
            // Through the Test task, so it is created (and may add test dependencies) before the lookup resolves.
            missingPlatformLauncher(
                test.zip(
                    target,
                ) { _, jvm ->
                    configurations.getByName(
                        checkNotNull(jvm.compilation("test").runtimeDependencyConfigurationName),
                    )
                },
                extension.engines,
            ),
        )
        task.compileClasspath.from(main.map { it.compileDependencyFiles })
        task.sourceDirs.from(
            main.map { compilation ->
                compilation.allKotlinSourceSets.map { it.kotlin.sourceDirectories }
            },
        )
        task.testSourceDirs.from(
            target.map { jvm -> jvm.compilation("test").allKotlinSourceSets.map { it.kotlin.sourceDirectories } },
        )
    }
    afterEvaluate { target.get() }
}

private fun KotlinTarget.compilation(name: String): KotlinCompilation<*> = compilations.getByName(name)
