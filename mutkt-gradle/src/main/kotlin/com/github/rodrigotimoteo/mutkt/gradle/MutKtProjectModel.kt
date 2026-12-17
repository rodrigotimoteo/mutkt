package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.Project
import org.gradle.api.file.FileCollection
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.testing.Test
import org.gradle.jvm.tasks.Jar
import java.io.File

/** Lazy views of the project's source sets and of the Test task `testTask` names; they follow later changes. */
@Suppress("LongParameterList")
internal class MutKtProjectModel(
    val mainClasses: FileCollection,
    val mainSources: FileCollection,
    val testSources: FileCollection,
    val testClasses: FileCollection,
    val supportClasses: FileCollection,
    val testRuntimeClasspath: FileCollection,
    val mainCompileClasspath: FileCollection,
)

private const val MODEL_KEY = "mutkt.projectModel"

/** The model, or null while the java plugin is absent. */
internal fun Project.mutktModel(): MutKtProjectModel? =
    extensions.extraProperties.let { if (it.has(MODEL_KEY)) it.get(MODEL_KEY) as MutKtProjectModel else null }

internal fun Project.registerMutktModel(testTaskName: Provider<String>) {
    val sourceSets = extensions.getByType(JavaPluginExtension::class.java).sourceSets
    val main = sourceSets.named("main")
    // Not tasks.named(...).map { }: a mapped task provider would make mutkt depend on (and run) the test task.
    val testTask = providers.provider { testTask(testTaskName.get()) }
    extensions.extraProperties.set(
        MODEL_KEY,
        MutKtProjectModel(
            mainClasses = files(main.map { it.output.classesDirs }),
            mainSources = files(main.map { it.allSource.sourceDirectories - it.resources.sourceDirectories }),
            testSources = files(providers.provider { testSources(sourceSets, testTask.get()) }),
            testClasses = files(providers.provider { testTask.get().testClassesDirs }),
            supportClasses = files(providers.provider { supportClasses(sourceSets, testTask.get()) }),
            // The task's own classpath: builds may append entries to it that the source set never sees.
            testRuntimeClasspath = files(providers.provider { testTask.get().classpath }),
            mainCompileClasspath = files(main.map { it.compileClasspath }),
        ),
    )
}

// The sources of the source sets the Test task takes its test classes from.
private fun Project.testSources(
    sourceSets: SourceSetContainer,
    test: Test,
): FileCollection {
    val tests = test.testClassesDirs.files
    val owned = sourceSets.filter { set -> set.output.classesDirs.any { it in tests } }
    return files(owned.map { it.allSource.sourceDirectories - it.resources.sourceDirectories })
}

// Classes of the source sets other than main and the Test task's own that the tests load (java-test-fixtures,
// shared test code), as a directory or as the source set's jar. Resolving the classpath only names its files.
private fun Project.supportClasses(
    sourceSets: SourceSetContainer,
    test: Test,
): FileCollection {
    val entries = test.classpath.files
    val tests = test.testClassesDirs.files
    val loaded =
        sourceSets
            .filter { set -> set.name != SourceSet.MAIN_SOURCE_SET_NAME && set.output.classesDirs.none { it in tests } }
            .filter { set ->
                set.output.classesDirs.any { it in entries } || jarOf(set)?.let { it in entries } == true
            }
    return files(loaded.map { it.output.classesDirs })
}

// A source set's jar (testFixturesJar, for instance) packs its classesDirs, so those directories stand in for it.
private fun Project.jarOf(set: SourceSet): File? =
    tasks
        .withType(Jar::class.java)
        .findByName(set.jarTaskName)
        ?.archiveFile
        ?.get()
        ?.asFile
