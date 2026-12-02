package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project

/** The `timeoutMs` a build that does not set it gets: a floor that grows with the tests, see the DSL docs. */
internal const val DEFAULT_TIMEOUT_MS = 60_000L

/** Registers the `mutkt` extension and the `mutkt` task, for the java plugin or for one Android variant. */
public class MutKtPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val mutkt = project.extensions.create("mutkt", MutKtExtension::class.java)
        // No convention: an unset timeoutMs is a default that follows the tests, an explicit 60000 a hard bound.
        mutkt.engines.convention(DEFAULT_ENGINES)
        mutkt.reports.console.convention(true)
        mutkt.variant.convention("debug")
        mutkt.testTask.convention("test")
        mutkt.since.convention(project.providers.gradleProperty("mutkt.since"))
        mutkt.failOnNewSurvivors.convention(false)
        mutkt.historyFile.convention(project.layout.buildDirectory.file("mutkt/history.json"))
        // A value rather than a convention, so add() extends it and set() replaces it, as on Android.
        mutkt.excludedClasses.add(GENERATED_SOURCES)

        // Only `java` creates source sets: a java-base-only project passes the check below but has no model.
        project.pluginManager.withPlugin("java") {
            project.registerMutktModel(mutkt.testTask)
            project.registerMutktTask(mutkt)
        }

        ANDROID_PLUGINS.forEach { id -> project.pluginManager.withPlugin(id) { project.activateAndroid(mutkt) } }

        var jvmPluginApplied = false
        // The Kotlin JVM and Android plugins apply java-base too, so one hook covers all three.
        project.pluginManager.withPlugin("java-base") { jvmPluginApplied = true }
        // Plugin order is free, so the check can only run once the build script has been evaluated.
        project.afterEvaluate {
            if (!jvmPluginApplied) throw GradleException("MutKt requires the Java, Kotlin JVM or Android plugin")
        }
    }

    // A separate function, so AGP's classes load only when an Android plugin is applied. MutKt's class loader sees
    // them only when AGP is declared in the same or a parent plugins { } scope.
    private fun Project.activateAndroid(mutkt: MutKtExtension) =
        try {
            wireAndroid(mutkt)
        } catch (missing: NoClassDefFoundError) {
            throw GradleException(
                "MutKt cannot load the Android Gradle plugin's classes: declare the Android Gradle plugin in " +
                    "the same plugins { } block as MutKt or in a parent project's " +
                    "(for example in the root with apply false)",
                missing,
            )
        }

    private companion object {
        val ANDROID_PLUGINS = listOf("com.android.application", "com.android.library")
    }
}
