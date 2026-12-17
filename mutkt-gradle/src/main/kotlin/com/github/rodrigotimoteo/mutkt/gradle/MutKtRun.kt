package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.AnalysisConfig
import com.github.rodrigotimoteo.mutkt.application.ClassFilters
import com.github.rodrigotimoteo.mutkt.application.Exclusion
import com.github.rodrigotimoteo.mutkt.application.Glob
import com.github.rodrigotimoteo.mutkt.application.RunMutationAnalysis
import com.github.rodrigotimoteo.mutkt.application.RunTimings
import com.github.rodrigotimoteo.mutkt.application.Survivor
import com.github.rodrigotimoteo.mutkt.application.parseExclusions
import com.github.rodrigotimoteo.mutkt.application.port.ClassSource
import com.github.rodrigotimoteo.mutkt.application.port.ReportWriter
import com.github.rodrigotimoteo.mutkt.application.port.TestExecutionStopped
import com.github.rodrigotimoteo.mutkt.asm.AsmCoverageInstrumenter
import com.github.rodrigotimoteo.mutkt.asm.AsmMutantGenerator
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.junit.ForkSettings
import com.github.rodrigotimoteo.mutkt.junit.ForkedTestExecutor
import com.github.rodrigotimoteo.mutkt.junit.PROBE_REGISTRY
import com.github.rodrigotimoteo.mutkt.report.ConsoleReportWriter
import com.github.rodrigotimoteo.mutkt.report.FileSourceLookup
import com.github.rodrigotimoteo.mutkt.report.GithubAnnotationWriter
import com.github.rodrigotimoteo.mutkt.report.MarkdownReportWriter
import com.github.rodrigotimoteo.mutkt.report.SarifReportWriter
import com.github.rodrigotimoteo.mutkt.report.StrykerReportWriter
import org.gradle.api.GradleException
import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource
import kotlin.time.measureTimedValue

/** The files of the reports directory a run writes, besides the timings and baseline failures. */
internal val REPORT_FILES =
    listOf("mutkt.txt", "mutation-report.json", "mutation-report.html", "mutation-report.sarif", "mutation-report.md")

internal fun MutKtTask.runAnalysis(): AnalysisResult {
    checkTestJava()
    checkRunLimits(this)
    checkEnginesRegistered()
    val (staged, staging) = TimeSource.Monotonic.measureTimedValue { stageClasses() }
    val (production, tests, projectClasses) = staged
    logStaging(projectClasses, tests)
    val classDirs = classesDirs.files + testClassesDirs.files + projectSupportClassesDirs.files
    // Class directories reach the child through the staged copies, so only jars and resource directories remain.
    val dependencies = testRuntimeClasspath.files.filterNot { it in classDirs }.map(File::toPath)
    val testShapes = testClassShapes(DirectoryClassSource(tests.dir).classes())
    val leftOut = testClassesLeftOut(tests.dir)
    checkTestSelection(testShapes, leftOut)
    val config = analysisConfig(DirectoryClassSource(production.dir))
    val history = historyReuse(production, projectClasses, testShapes, dependencies, config)
    val texts = ReportTexts()
    val lookup = FileSourceLookup(sourceDirs.files.map(File::toPath))
    val writer = reportWriter(texts, testShapes, lookup)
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
                    RunMutationAnalysis(source, generator, instrumenter, executor, writer, config, history, lookup)
                        .runLogged(logger, { generator.skippedClasses }) { texts.timings = it }
                } catch (e: TestExecutionStopped) {
                    throw GradleException(e.message.orEmpty(), e)
                } catch (e: IllegalStateException) {
                    throw analysisFailure(e, testShapes, leftOut)
                }
            }
        }
    return texts.result(report, staging) { survivorsOf(report, production::classBytes) }
}

// Null without --info: describing the first test JVM's launch scans the classpath, which a normal run should not pay.
private val MutKtTask.infoLog get() = { line: String -> logger.info(line) }.takeIf { logger.isInfoEnabled }

// Where the test JVMs' classes come from, to compare with the test task's classpath.
private fun MutKtTask.logStaging(
    projectClasses: Staged,
    tests: Staged,
) {
    leftOutLines().forEach(logger::info)
    logger.info(
        "MutKt test JVMs load the main classes of {} from {} and the test classes of {} from {}, each copy where " +
            "the test runtime classpath has those classes (first when it has none); the other entries keep their order",
        classesDirs.files,
        projectClasses.dir,
        testClassesDirs.files,
        tests.dir,
    )
}

private fun Staged.classBytes(name: String): ByteArray? =
    dir.resolve("${name.replace('.', '/')}.class").takeIf(Files::exists)?.let(Files::readAllBytes)

// What the report writers fill during a run.
private class ReportTexts {
    val summary = StringBuilder()
    val json = StringBuilder()
    val html = StringBuilder()
    val sarif = StringBuilder()
    val markdown = StringBuilder()
    val annotations = StringBuilder()
    var timings: RunTimings? = null
    var rendering = Duration.ZERO

    fun result(
        report: MutationReport,
        staging: Duration,
        survivors: () -> List<Survivor>,
    ): AnalysisResult {
        val ran = report.ran()
        return AnalysisResult(
            summary.toString(),
            report.score,
            ran.size,
            ran.count { it.status == MutantStatus.ERROR },
            report.cappedBelowTests(),
            report.nothingReachedWarning(),
            json.toString(),
            html.toString(),
            sarif.toString(),
            markdown.toString(),
            annotations.toString(),
            checkNotNull(timings) { "The run ended without its timings" },
            staging,
            rendering,
            survivors,
        )
    }
}

private fun MutKtTask.reportWriter(
    texts: ReportTexts,
    tests: TestClassShapes,
    lookup: FileSourceLookup,
): ReportWriter {
    val paths = repositoryPaths(lookup, Path.of(repositoryRoot.get()))
    val writers =
        listOf(
            ConsoleReportWriter(texts.summary, lookup, excludedTestClasses(tests)),
            StrykerReportWriter(texts.json, texts.html, lookup),
            SarifReportWriter(texts.sarif, BuildInfo.read().version, paths),
            MarkdownReportWriter(texts.markdown, lookup),
            GithubAnnotationWriter(texts.annotations, paths),
        )
    return object : ReportWriter {
        override fun write(report: MutationReport) {
            val rendering = TimeSource.Monotonic.markNow()
            writers.forEach { it.write(report) }
            texts.rendering = rendering.elapsedNow()
        }
    }
}

private fun MutKtTask.generator(loader: ClassLoader) =
    try {
        AsmMutantGenerator(operators.get(), { logger.warn(it) }, logFunctions.get()) { name -> loader.classBytes(name) }
    } catch (e: IllegalArgumentException) {
        throw GradleException(e.message.orEmpty(), e)
    }

private fun ClassLoader.classBytes(name: String): ByteArray? =
    getResourceAsStream("$name.class")?.use { it.readBytes() }

private fun MutKtTask.analysisConfig(source: ClassSource): AnalysisConfig {
    // A replay names its mutants, so nothing else narrows the run (and git is not needed).
    val replay = mutantIds(onlyMutants.orNull)
    return AnalysisConfig(
        ClassFilters(
            includes = targetClasses.get().map(::Glob),
            excludes = classExcludes(source),
            excludedMethods = excludedMethods.get().toSet(),
            maxMutantsPerClass = maxMutantsPerClass.orNull,
        ),
        timeoutSetting(),
        threads.orNull ?: Runtime.getRuntime().availableProcessors(),
        if (replay.isEmpty()) sinceChanges() else null,
        sampleRatio().takeIf { replay.isEmpty() },
        timeBudgetMinutes.orNull?.minutes,
        runInfo(),
        replay,
        exclusions(),
    )
}

private fun MutKtTask.exclusions(): List<Exclusion> =
    try {
        exclusionsFile.orNull
            ?.asFile
            ?.takeIf(File::isFile)
            ?.let { parseExclusions(it.readText()) }
            .orEmpty()
    } catch (e: IllegalArgumentException) {
        throw GradleException(e.message.orEmpty(), e)
    }

// Each generated class is excluded by its exact name, which escapes '$' like any other literal.
private fun MutKtTask.classExcludes(source: ClassSource): List<Glob> {
    val entries = excludedClasses.get()
    val globs = entries.filter { it != GENERATED_SOURCES }.map(::Glob)
    if (GENERATED_SOURCES !in entries) return globs
    val build = generatedSourcesDir.get().asFile.toPath()
    // The antlr and jooq plugins write to build/generated-src, next to build/generated.
    val roots = listOf(build, build.resolveSibling("generated-src"))
    val main = sourceDirs.files.map(File::toPath).filterNot { dir -> roots.any(dir::startsWith) }
    val generated = generatedClasses(source.classes(), roots, main) { logger.warn(it) }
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
    // Only what the test task sets or changes (see taskEnvironment): a child starts from the daemon's environment.
    environment = testEnvironment.get(),
    workingDir = Path.of(testWorkingDir.get()),
    projectClassDir = production.dir,
    testClassDir = tests.dir,
    classpath = classpath,
    parallelism = parallelism,
    engineClasspath = engineClasspath(File(temporaryDir, "platform")),
    engines = selectedEngines(),
    includeTags = includeTags.get().toList(),
    excludeTags = excludeTags.get().toList(),
    includeTests = includeTests.get(),
    excludeTests = excludeTests.get() + leftOut.sorted(),
    testNameFilter = testNameFilter(),
    // Tools that map a code source back to sources (strikt's filepeek) only know Gradle's output directories.
    // A test class named like a main class wins, as it does in the child's loader.
    codeSources = production.origins + tests.origins,
)
