package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.report.cappedFailure
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.CompileClasspath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.LocalState
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import javax.inject.Inject

/**
 * Runs the mutation analysis in the Gradle daemon; the tests run in child JVMs (ADR 0008, no Worker API).
 * Everything the action reads is a declared input or its local state (the result history), so it never touches the
 * project at execution time.
 */
@DisableCachingByDefault(because = "The result is a console report; tests run in forked JVMs")
public abstract class MutKtTask : DefaultTask() {
    /** Compiled main classes to mutate. */
    @get:Classpath
    public abstract val classesDirs: ConfigurableFileCollection

    /** Compiled test classes. */
    @get:Classpath
    public abstract val testClassesDirs: ConfigurableFileCollection

    /** Compiled classes of the other source sets on the `test` task's classpath (test fixtures, shared test code). */
    @get:Classpath
    public abstract val projectSupportClassesDirs: ConfigurableFileCollection

    /** The `test` task's classpath; its class directories are replaced by the collections above. */
    @get:Classpath
    public abstract val testRuntimeClasspath: ConfigurableFileCollection

    /** The main compile classpath, read only for supertypes of types absent at runtime (`compileOnly`). */
    @get:CompileClasspath
    public abstract val compileClasspath: ConfigurableFileCollection

    /** Source roots, read for survivor snippets only. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    public abstract val sourceDirs: ConfigurableFileCollection

    /**
     * `build/generated` (and `build/generated-src` beside it), searched for the sources of classes to skip (see
     * [MutKtExtension.excludedClasses]). Not an input: the classes compiled from it are, and declaring it would claim
     * other tasks' outputs without a dependency.
     */
    @get:Internal
    public abstract val generatedSourcesDir: DirectoryProperty

    /** See [MutKtExtension.targetClasses]. */
    @get:Input
    public abstract val targetClasses: ListProperty<String>

    /** See [MutKtExtension.excludedClasses]. */
    @get:Input
    public abstract val excludedClasses: ListProperty<String>

    /** See [MutKtExtension.excludedMethods]. */
    @get:Input
    public abstract val excludedMethods: ListProperty<String>

    /** See [MutKtExtension.threads]. */
    @get:Input
    @get:Optional
    public abstract val threads: Property<Int>

    /** See [MutKtExtension.timeoutMs]. */
    @get:Input
    @get:Optional
    public abstract val timeoutMs: Property<Long>

    /** See [MutKtExtension.maxMutantsPerClass]. */
    @get:Input
    @get:Optional
    public abstract val maxMutantsPerClass: Property<Int>

    /** See [MutKtExtension.samplePercent]. */
    @get:Input
    @get:Optional
    public abstract val samplePercent: Property<Int>

    /** See [MutKtExtension.timeBudgetMinutes]. */
    @get:Input
    @get:Optional
    public abstract val timeBudgetMinutes: Property<Int>

    /** See [MutKtExtension.operators]. */
    @get:Input
    public abstract val operators: SetProperty<String>

    /** See [MutKtExtension.logFunctions]. */
    @get:Input
    public abstract val logFunctions: SetProperty<String>

    /** See [MutKtExtension.engines]. */
    @get:Input
    public abstract val engines: SetProperty<String>

    /** See [MutKtExtension.includeTags]. */
    @get:Input
    public abstract val includeTags: SetProperty<String>

    /** See [MutKtExtension.excludeTags]. */
    @get:Input
    public abstract val excludeTags: SetProperty<String>

    /** See [MutKtExtension.includeTests]. */
    @get:Input
    public abstract val includeTests: ListProperty<String>

    /** See [MutKtExtension.excludeTests]. */
    @get:Input
    public abstract val excludeTests: ListProperty<String>

    /** See [MutKtExtension.since]. */
    @get:Input
    @get:Optional
    public abstract val since: Property<String>

    /** The project directory, where git runs for [since]. */
    @get:Internal
    public abstract val projectDirectory: DirectoryProperty

    /** See [MutKtExtension.failBelowScore]. */
    @get:Input
    @get:Optional
    public abstract val failBelowScore: Property<Int>

    /** See [MutKtExtension.failOnNewSurvivors]. */
    @get:Input
    public abstract val failOnNewSurvivors: Property<Boolean>

    /** The committed survivor baseline, read only with [failOnNewSurvivors]; a missing file accepts no survivor. */
    @get:InputFiles
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    public abstract val survivorBaseline: RegularFileProperty

    /** Set on `mutktUpdateBaseline` only: receives this run's survivors as the new baseline. */
    @get:OutputFile
    @get:Optional
    public abstract val updatedSurvivorBaseline: RegularFileProperty

    /** Whether the summary is logged. */
    @get:Input
    public abstract val consoleReport: Property<Boolean>

    /** JVM arguments of the project's `test` task, system properties included. */
    @get:Input
    public abstract val testJvmArgs: ListProperty<String>

    /** Working directory of the `test` task. */
    @get:Input
    public abstract val testWorkingDir: Property<String>

    /** Environment of the `test` task; not an input, like the task's own, and its values may be secrets. */
    @get:Internal
    public abstract val testEnvironment: MapProperty<String, String>

    /** The `java` executable of the `test` task's launcher. */
    @get:Input
    public abstract val testJavaExecutable: Property<String>

    /** Vendor and full version of that Java runtime, which the result history is only valid for. */
    @get:Input
    public abstract val testJavaRuntime: Property<String>

    /** Language version of that Java runtime; the child JVMs need 17 or newer. */
    @get:Input
    public abstract val testJavaVersion: Property<Int>

    /** Include patterns of the `test` task's `filter` (`includeTestsMatching`). */
    @get:Input
    public abstract val testIncludePatterns: SetProperty<String>

    /** Exclude patterns of the `test` task's `filter` (`excludeTestsMatching`). */
    @get:Input
    public abstract val testExcludePatterns: SetProperty<String>

    /** The `test` task's `filter.failOnNoMatchingTests`. */
    @get:Input
    public abstract val testFailOnNoMatchingTests: Property<Boolean>

    /** The `test` task's `include` class-file patterns. */
    @get:Input
    public abstract val testClassIncludes: SetProperty<String>

    /** The `test` task's `exclude` class-file patterns. */
    @get:Input
    public abstract val testClassExcludes: SetProperty<String>

    @get:Inject
    internal abstract val objects: ObjectFactory

    /** See [MutKtExtension.historyFile]. Local state rather than an output, so no build cache ever restores it. */
    @get:LocalState
    public abstract val historyFile: RegularFileProperty

    /** Directory the SARIF and annotation paths are relative to: `GITHUB_WORKSPACE` when set, else the project. */
    @get:Input
    public abstract val repositoryRoot: Property<String>

    /** Whether survivors are logged as GitHub Actions annotations (`GITHUB_ACTIONS=true`). */
    @get:Internal
    public abstract val githubAnnotations: Property<Boolean>

    /**
     * Receives `mutkt.txt` (the console summary), `mutation-report.json`, `mutation-report.html`,
     * `mutation-report.sarif` and `mutation-report.md`, or [BASELINE_FAILURES] when the tests fail on the original
     * classes.
     */
    @get:OutputDirectory
    public abstract val reportsDir: DirectoryProperty

    /**
     * Runs the analysis, writes and logs the summary, then applies the score threshold and the survivor baseline; a
     * module without test classes gets none of it.
     */
    @TaskAction
    public fun analyse() {
        // Read first so a corrupt baseline fails before the run.
        val baselineFile = survivorBaseline.orNull?.asFile?.takeIf { failOnNewSurvivors.get() }
        val accepted = baselineFile?.let { it.path to readSurvivorBaseline(it) }
        val dir = reportsDir.get().asFile.also(File::mkdirs)
        val names =
            listOf(
                "mutkt.txt",
                "mutation-report.json",
                "mutation-report.html",
                "mutation-report.sarif",
                "mutation-report.md",
            )
        val reports = names.map { File(dir, it) }
        // A run that fails before writing (a red baseline) must not leave the last run's reports looking current.
        reports.forEach(File::delete)
        File(dir, BASELINE_FAILURES).delete()
        // As the Test task skips such a module, so the plugin can be applied to every subproject.
        if (testClassesDirs.asFileTree.matching { it.include("**/*.class") }.isEmpty) {
            logger.lifecycle("No test classes, nothing to analyse")
            return
        }
        val result = runAnalysis()
        val texts = listOf(result.summary, result.json, result.html, result.sarif, result.markdown)
        reports.zip(texts).forEach { (file, text) -> file.writeText(text) }
        if (consoleReport.get()) logger.lifecycle(result.summary.trimEnd())
        if (githubAnnotations.get()) result.annotations.lines().forEach { if (it.isNotEmpty()) logger.warn(it) }
        val update = updatedSurvivorBaseline.orNull?.asFile
        val survivors = if (update != null || accepted != null) result.survivors() else emptyList()
        update?.let { file ->
            writeSurvivorBaseline(file, survivors)
            logger.lifecycle("Accepted ${survivors.size} survivors in ${file.path}")
        }
        val newSurvivors = accepted?.let { (path, baseline) -> newSurvivorsFailure(baseline, survivors, path) }
        failure(result, reports.first().path, newSurvivors)?.let { throw GradleException(it) }
    }

    // Why the build fails, null when it passes; [newSurvivors] is the survivor baseline's failure, when it fails.
    private fun failure(
        result: AnalysisResult,
        reportPath: String,
        newSurvivors: String?,
    ): String? {
        // Every mutant that ran ended in ERROR, so the tests never ran against one: not a clean build.
        if (result.ran > 0 && result.errors == result.ran) {
            return result.cappedBelowTests?.let(::cappedFailure)
                ?: "All ${result.ran} mutants ended in ERROR: none loaded or ran, see the report"
        }
        if (result.score == null) {
            val note = if (failBelowScore.isPresent) "; failBelowScore is not applied" else ""
            logger.warn("No mutants were generated or scored, so there is no mutation score$note")
        }
        // Both gates are named when both fail, so one fix does not reveal the other.
        val gates = listOfNotNull(thresholdFailure(result.score, failBelowScore.orNull, reportPath), newSurvivors)
        return gates.joinToString("\n").ifEmpty { null }
    }
}
