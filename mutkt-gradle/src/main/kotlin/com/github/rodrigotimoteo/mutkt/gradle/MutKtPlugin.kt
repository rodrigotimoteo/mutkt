package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project

/** The `timeoutMs` a build that does not set it gets: a floor that grows with the tests, see the DSL docs. */
internal const val DEFAULT_TIMEOUT_MS = 60_000L

internal const val MULTIPLATFORM_PLUGIN = "org.jetbrains.kotlin.multiplatform"

/** Registers the `mutkt` extension and task: for one KMP JVM target, else one Android variant or the java plugin. */
public class MutKtPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val mutkt = project.extensions.create("mutkt", MutKtExtension::class.java)
        // The extension alone, so the script's mutkt { } block still evaluates.
        if (!project.hasSupportedGradle()) return
        // No convention: an unset timeoutMs is a default that follows the tests, an explicit 60000 a hard bound.
        mutkt.reports.console.convention(true)
        mutkt.testTask.convention("test")
        mutkt.since.convention(project.providers.gradleProperty("mutkt.since"))
        mutkt.failOnNewSurvivors.convention(false)
        mutkt.historyFile.convention(project.layout.buildDirectory.file("mutkt/history.json"))
        // A value rather than a convention, so add() extends it and set() replaces it, as on Android.
        mutkt.excludedClasses.add(GENERATED_SOURCES)

        // Only `java` creates source sets: a java-base-only project passes the check below but has no model.
        project.pluginManager.withPlugin("java") {
            // Kotlin Multiplatform applies java only for withJava(), and wires its JVM target itself.
            if (!project.pluginManager.hasPlugin(MULTIPLATFORM_PLUGIN)) {
                project.registerMutktModel(mutkt.testTask)
                project.registerMutktTask(mutkt)
            }
        }

        ANDROID_PLUGINS.forEach { id ->
            project.pluginManager.withPlugin(id) {
                // An older AGP lacks types the variant callbacks use, so nothing is wired on it.
                project.activate("the Android Gradle plugin") { if (hasSupportedAgp()) wireAndroid(mutkt) }
            }
        }
        project.pluginManager.withPlugin(MULTIPLATFORM_PLUGIN) {
            project.activate("the Kotlin Gradle plugin") { wireMultiplatform(mutkt) }
        }

        var jvmPluginApplied = false
        // The Kotlin JVM, Kotlin Multiplatform and Android plugins apply java-base too, so one hook covers all four.
        project.pluginManager.withPlugin("java-base") { jvmPluginApplied = true }
        // Plugin order is free, so the check can only run once the build script has been evaluated.
        project.afterEvaluate {
            if (!jvmPluginApplied) {
                throw GradleException(
                    "MutKt requires the Java, Kotlin JVM, Kotlin Multiplatform or Android plugin",
                )
            }
        }
    }

    // The wiring is a separate function, so AGP's or KGP's classes load only when their plugin is applied. MutKt's
    // class loader sees them only when the plugin is declared in the same or a parent plugins { } scope.
    private fun Project.activate(
        plugin: String,
        wire: Project.() -> Unit,
    ) = try {
        wire()
    } catch (missing: NoClassDefFoundError) {
        throw GradleException(
            "MutKt cannot load $plugin's classes: apply MutKt in the same plugins { } block as $plugin, or declare " +
                "$plugin in a parent project's block (for example in the root with apply false)",
            missing,
        )
    }

    private companion object {
        val ANDROID_PLUGINS = listOf("com.android.application", "com.android.library")
    }
}
