package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.AnalysisConfig
import com.github.rodrigotimoteo.mutkt.application.ClassFilters
import com.github.rodrigotimoteo.mutkt.application.Glob
import com.github.rodrigotimoteo.mutkt.application.RunMutationAnalysis
import com.github.rodrigotimoteo.mutkt.application.Survivor
import com.github.rodrigotimoteo.mutkt.application.port.ClassSource
import com.github.rodrigotimoteo.mutkt.application.port.ReportWriter
import com.github.rodrigotimoteo.mutkt.application.port.TestExecutionStopped
import com.github.rodrigotimoteo.mutkt.asm.AsmCoverageInstrumenter
import com.github.rodrigotimoteo.mutkt.asm.AsmMutantGenerator
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import com.github.rodrigotimoteo.mutkt.junit.ForkSettings
import com.github.rodrigotimoteo.mutkt.junit.ForkedTestExecutor
import com.github.rodrigotimoteo.mutkt.junit.PROBE_REGISTRY
import com.github.rodrigotimoteo.mutkt.report.ConsoleReportWriter
import com.github.rodrigotimoteo.mutkt.report.FileSourceLookup
import com.github.rodrigotimoteo.mutkt.report.GithubAnnotationWriter
import com.github.rodrigotimoteo.mutkt.report.SarifReportWriter
import com.github.rodrigotimoteo.mutkt.report.StrykerReportWriter
import com.github.rodrigotimoteo.mutkt.report.deadlineWarning
import org.gradle.api.GradleException
import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration.Companion.milliseconds

internal fun MutKtTask.runAnalysis(): AnalysisResult {
    checkTestJava()
    checkThresholdRange(failBelowScore.orNull)
    val production = stage(classesDirs.files, File(temporaryDir, "classes"))
    val tests = stage(testClassesDirs.files, File(temporaryDir, "test-classes"))
    val projectClasses = projectClasses(production)
    logStaging(projectClasses, tests)
    val classDirs = classesDirs.files + testClassesDirs.files + projectSupportClassesDirs.files
    // Class directories reach the child through the staged copies, so only jars and resource directories remain.
    val dependencies = testRuntimeClasspath.files.filterNot { it in classDirs }.map(File::toPath)
    val testShapes = testClassShapes(DirectoryClassSource(tests.dir).classes())
    val leftOut = testClassesLeftOut(tests.dir)
    checkTestFilterMatches(testShapes, leftOut)
    // A module without tests (the plugin applied to every subproject) reports NO_COVERAGE rather than failing.
    val config =
        analysisConfig(DirectoryClassSource(production.dir)).copy(hasTestClasses = testShapes.runnable.isNotEmpty())
    val history = historyReuse(production, projectClasses, testShapes, dependencies, config)
    val texts = ReportTexts()
    val writer = reportWriter(texts, testShapes)
    // The generator resolves supertypes of the analysed classes, including the ones the filters left out. The compile
    // classpath comes last, so runtime versions win and compileOnly types still resolve for frame computation.
    val compileOnly = compileClasspath.files.map(File::toPath)
    val urls = (listOf(production.dir) + dependencies + compileOnly).map { it.toUri().toURL() }.toTypedArray()
    val report =
        URLClassLoader(urls, null).use { loader ->
            // Built first so an unknown operator id fails before any child JVM could start.
            val generator = generator(loader)
            val instrumenter = AsmCoverageInstrumenter(PROBE_REGISTRY) { name -> loader.classBytes(name) }
            val source = DirectoryClassSource(production.dir)
            val classpath = testClasspath(production, projectClasses, tests)
            val settings = forkSettings(projectClasses, tests, classpath, config.parallelism, leftOut)
            ForkedTestExecutor(settings, infoLog).use { executor ->
                try {
                    RunMutationAnalysis(source, generator, instrumenter, executor, writer, config, history)
                        // Logged as soon as the baseline ends so a long run shows the hint before its mutants.
                        .run(onDeadlineCap = { logger.warn(deadlineWarning(it)) }, onWarning = { logger.warn(it) })
                } catch (e: TestExecutionStopped) {
                    throw GradleException(e.message.orEmpty(), e)
                } catch (e: IllegalStateException) {
                    throw analysisFailure(e, testShapes)
                }
            }
        }
    return texts.result(report) { survivorsOf(report, production::classBytes) }
}

// Null without --info: describing the first test JVM's launch scans the classpath, which a normal run should not pay.
private val MutKtTask.infoLog get() = { line: String -> logger.info(line) }.takeIf { logger.isInfoEnabled }

// Where the test JVMs' classes come from, to compare with the test task's classpath.
private fun MutKtTask.logStaging(
    projectClasses: Staged,
    tests: Staged,
) = logger.info(
    "MutKt test JVMs load the main classes of {} from {} and the test classes of {} from {}, each copy where the " +
        "test runtime classpath has those classes (first when it has none); the other entries keep their order",
    classesDirs.files,
    projectClasses.dir,
    testClassesDirs.files,
    tests.dir,
)

private fun Staged.classBytes(name: String): ByteArray? =
    dir.resolve("${name.replace('.', '/')}.class").takeIf(Files::exists)?.let(Files::readAllBytes)

// What the report writers fill during a run.
private class ReportTexts {
    val summary = StringBuilder()
    val json = StringBuilder()
    val html = StringBuilder()
    val sarif = StringBuilder()
    val annotations = StringBuilder()

    fun result(
        report: MutationReport,
        survivors: () -> List<Survivor>,
    ) = AnalysisResult(
        summary.toString(),
        report.score,
        report.results.size,
        report.results.count { it.status == MutantStatus.ERROR },
        json.toString(),
        html.toString(),
        sarif.toString(),
        annotations.toString(),
        survivors,
    )
}

private fun MutKtTask.reportWriter(
    texts: ReportTexts,
    tests: TestClassShapes,
): ReportWriter {
    val lookup = FileSourceLookup(sourceDirs.files.map(File::toPath))
    val paths = repositoryPaths(lookup, Path.of(repositoryRoot.get()))
    // Read from the plugin jar's manifest; classes run from a directory (the plugin's own tests) have no version.
    val version = MutKtTask::class.java.`package`?.implementationVersion
    val writers =
        listOf(
            ConsoleReportWriter(texts.summary, lookup, excludedTestClasses(tests)),
            StrykerReportWriter(texts.json, texts.html, lookup),
            SarifReportWriter(texts.sarif, version, paths),
            GithubAnnotationWriter(texts.annotations, paths),
        )
    return object : ReportWriter {
        override fun write(report: MutationReport) = writers.forEach { it.write(report) }
    }
}

private fun MutKtTask.generator(loader: ClassLoader) =
    try {
        AsmMutantGenerator(operators.get(), { logger.warn(it) }) { name -> loader.classBytes(name) }
    } catch (e: IllegalArgumentException) {
        throw GradleException(e.message.orEmpty(), e)
    }

private fun ClassLoader.classBytes(name: String): ByteArray? =
    getResourceAsStream("$name.class")?.use { it.readBytes() }

private fun MutKtTask.analysisConfig(source: ClassSource) =
    AnalysisConfig(
        ClassFilters(
            includes = targetClasses.get().map(::Glob),
            excludes = classExcludes(source),
            excludedMethods = excludedMethods.get().toSet(),
            maxMutantsPerClass = maxMutantsPerClass.orNull,
        ),
        // A convention cannot tell an explicit 60000 from none, so the value decides; both mean the same deadline.
        TimeoutSetting(timeoutMs.get().milliseconds, isDefault = timeoutMs.get() == DEFAULT_TIMEOUT_MS),
        threads.orNull ?: Runtime.getRuntime().availableProcessors(),
    )

// Each generated class is excluded by its exact name, which escapes '$' like any other literal.
private fun MutKtTask.classExcludes(source: ClassSource): List<Glob> {
    val entries = excludedClasses.get()
    val globs = entries.filter { it != GENERATED_SOURCES }.map(::Glob)
    if (GENERATED_SOURCES !in entries) return globs
    val root = generatedSourcesDir.get().asFile.toPath()
    val main = sourceDirs.files.map(File::toPath).filterNot { it.startsWith(root) }
    val generated = generatedClasses(source.classes(), root, main)
    if (generated.isNotEmpty()) logger.info("MutKt skips ${generated.size} classes compiled from generated sources")
    return globs + generated.sorted().map(::Glob)
}

internal fun MutKtTask.forkSettings(
    production: Staged,
    tests: Staged,
    classpath: List<Path>,
    parallelism: Int,
    // Test classes the Test task's class-file patterns leave out; each is excluded by its exact name.
    leftOut: Set<String>,
) = ForkSettings(
    javaExecutable = Path.of(testJavaExecutable.get()),
    jvmArgs = testJvmArgs.get(),
    // The child inherits the daemon's environment; the test task's own entries are deliberately not forwarded.
    environment = emptyMap(),
    workingDir = Path.of(testWorkingDir.get()),
    projectClassDir = production.dir,
    testClassDir = tests.dir,
    classpath = classpath,
    parallelism = parallelism,
    engineClasspath = engineClasspath(File(temporaryDir, "platform")),
    engines = engines.get().toList(),
    includeTags = includeTags.get().toList(),
    excludeTags = excludeTags.get().toList(),
    includeTests = includeTests.get(),
    excludeTests = excludeTests.get() + leftOut.sorted(),
    testNameFilter = testNameFilter(),
    // Tools that map a code source back to sources (strikt's filepeek) only know Gradle's output directories.
    // A test class named like a main class wins, as it does in the child's loader.
    codeSources = production.origins + tests.origins,
)

// Support classes from the base loader would call the original classes (or none: the main jar may be missing),
// so the child JVMs load them next to the main classes; only the main classes are mutated.
private fun MutKtTask.projectClasses(production: Staged): Staged {
    val support = projectSupportClassesDirs.files
    if (support.isEmpty()) return production
    checkNoSharedClasses(classesDirs.files, support)
    return stage(classesDirs.files + support, File(temporaryDir, "project-classes"))
}
