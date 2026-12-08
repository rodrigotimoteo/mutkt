package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.Project
import org.gradle.api.plugins.JavaPlugin
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskCollection
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.testing.Test
import java.nio.file.Paths

/** Registers the MutKt tasks for a project with the java plugin, reading the JVM settings of its `testTask`. */
internal fun Project.registerMutktTask(extension: MutKtExtension) {
    val model = checkNotNull(mutktModel()) { "The MutKt model exists once the java plugin is applied" }
    // A plain provider rather than a mapped task provider, which would make mutkt depend on (and run) the tests.
    val test = providers.provider { testTask(extension.testTask.get()) }
    registerMutkt(MutKtTask::class.java, extension, test) { task ->
        task.classesDirs.from(model.mainClasses)
        task.testClassesDirs.from(model.testClasses)
        task.projectSupportClassesDirs.from(model.supportClasses)
        task.testRuntimeClasspath.from(
            model.testRuntimeClasspath,
            missingPlatformLauncher(
                test.map { configurations.getByName(JavaPlugin.TEST_RUNTIME_CLASSPATH_CONFIGURATION_NAME) },
                extension.engines,
            ),
        )
        task.compileClasspath.from(model.mainCompileClasspath)
        task.sourceDirs.from(model.mainSources)
    }
}

/**
 * Registers `mutkt`, deliberately not attached to `check`, and `mutktUpdateBaseline`, which runs the same analysis and
 * writes its survivors to the project's [SURVIVOR_BASELINE], with the DSL values and the JVM settings of [test];
 * [inputs] sets the classes, classpaths and sources. [test] must not be a mapped task provider, which would make
 * them depend on (and run) the tests. Read lazily, later changes are seen and the tasks keep no project reference.
 */
internal fun <T : MutKtTask> Project.registerMutkt(
    type: Class<T>,
    extension: MutKtExtension,
    test: Provider<Test>,
    inputs: (T) -> Unit,
): List<TaskProvider<T>> {
    val baseline = layout.projectDirectory.file(SURVIVOR_BASELINE)
    val update =
        tasks.register("mutktUpdateBaseline", type) { task ->
            configureMutkt(task, extension, test, inputs)
            task.description = "Runs mutation testing and accepts every survivor in $SURVIVOR_BASELINE"
            task.failOnNewSurvivors.set(false)
            // Accepting the survivors is the point, so the score gate does not block the update.
            task.failBelowScore.set(null as Int?)
            task.updatedSurvivorBaseline.set(baseline)
        }
    val mutkt =
        tasks.register("mutkt", type) { task ->
            configureMutkt(task, extension, test, inputs)
            task.failOnNewSurvivors.set(extension.failOnNewSurvivors)
            // An input only when the gate reads it, so editing the file does not rerun an ungated task.
            task.survivorBaseline.set(extension.failOnNewSurvivors.map { on -> baseline.takeIf { on } })
            // Run together, the update writes the baseline this task reads.
            task.mustRunAfter(update)
        }
    return listOf(mutkt, update)
}

/** The committed survivor baseline, in the project directory. */
internal const val SURVIVOR_BASELINE: String = "mutkt-baseline.json"

private fun <T : MutKtTask> Project.configureMutkt(
    task: T,
    extension: MutKtExtension,
    test: Provider<Test>,
    inputs: (T) -> Unit,
) {
    task.group = "verification"
    task.description = "Runs mutation testing against the compiled classes"
    inputs(task)
    task.targetClasses.set(extension.targetClasses)
    task.excludedClasses.set(extension.excludedClasses)
    task.excludedMethods.set(extension.excludedMethods)
    task.threads.set(extension.threads)
    task.timeoutMs.set(extension.timeoutMs)
    task.maxMutantsPerClass.set(extension.maxMutantsPerClass)
    task.samplePercent.set(extension.samplePercent)
    task.timeBudgetMinutes.set(extension.timeBudgetMinutes)
    task.operators.set(extension.operators)
    task.logFunctions.set(extension.logFunctions)
    task.engines.set(extension.engines)
    task.includeTags.set(extension.includeTags)
    task.excludeTags.set(extension.excludeTags)
    task.includeTests.set(extension.includeTests)
    task.excludeTests.set(extension.excludeTests)
    task.failBelowScore.set(extension.failBelowScore)
    task.since.set(extension.since)
    task.onlyMutants.set(providers.gradleProperty(REPLAY_PROPERTY))
    task.projectDirectory.set(layout.projectDirectory)
    // What changed is in git, not in the task's inputs.
    val since = task.since
    task.outputs.upToDateWhen { !since.isPresent }
    task.consoleReport.set(extension.reports.console)
    task.readTestSettings(test)
    // What the tests need (generated resources, a local repository) is built first; Test tasks among the
    // declared dependencies would run tests, which mutkt replaces.
    task.dependsOn(test.map { tests -> listOf(tests.inputs.files, withoutTestTasks(tests.dependsOn)) })
    task.historyFile.set(extension.historyFile)
    task.generatedSourcesDir.set(layout.buildDirectory.dir("generated"))
    task.reportsDir.set(layout.buildDirectory.dir("reports/mutkt"))
    task.repositoryRoot.set(
        providers.environmentVariable("GITHUB_WORKSPACE").orElse(layout.projectDirectory.asFile.absolutePath),
    )
    task.githubAnnotations.set(providers.environmentVariable("GITHUB_ACTIONS").map { it == "true" }.orElse(false))
}

// Reading Test.taskDependencies from the build logic is not allowed with isolated projects, so what it holds is
// handed to Gradle to resolve: the declared dependencies and the producers of the task's inputs. Only declared
// dependencies are filtered, without reading another project: a Test task is dropped when it is a Test, a provider
// or a name or path (':lib:test', by its last segment) of one of this project's Test tasks, also in nested lists. A
// TaskCollection, a Callable or a Closure is kept whole, and so is a Test task that only produces an input.
private fun Project.withoutTestTasks(declared: Collection<*>): List<Any> {
    val testTasks = tasks.withType(Test::class.java).names

    fun isTest(item: Any) =
        when (item) {
            is Test -> true
            is TaskProvider<*> -> item.name in testTasks
            is String -> item.substringAfterLast(':') in testTasks
            else -> false
        }

    fun keep(items: Collection<*>): List<Any> =
        items.filterNotNull().mapNotNull {
            when {
                isTest(it) -> null
                it is Collection<*> && it !is TaskCollection<*> -> keep(it)
                else -> it
            }
        }
    return keep(declared)
}

// The test task's JVM settings, read lazily.
private fun MutKtTask.readTestSettings(test: Provider<Test>) {
    // Coverage agents would record the mutant runs and rewrite their data files; other agents, such as a
    // mocking library's, stay because the tests may not run without them.
    testJvmArgs.set(test.map { withTestWorkerHeap(it.allJvmArgs).filterNot(::isCoverageAgent) })
    testWorkingDir.set(test.map { it.workingDir.absolutePath })
    testEnvironment.set(
        test.map { tests ->
            // Not System.getenv: Gradle tracks each variable read through it as a configuration-cache input.
            val daemon = ProcessBuilder().environment()
            taskEnvironment(tests.environment, daemon::get)
        },
    )
    testIncludePatterns.set(test.map { it.filter.includePatterns })
    testExcludePatterns.set(test.map { it.filter.excludePatterns })
    testFailOnNoMatchingTests.set(test.map { it.filter.isFailOnNoMatchingTests })
    testClassIncludes.set(test.map { it.includes })
    testClassExcludes.set(test.map { it.excludes })
    testJavaExecutable.set(
        test.map {
            it.javaLauncher.orNull
                ?.executablePath
                ?.asFile
                ?.absolutePath ?: currentJava()
        },
    )
    testJavaRuntime.set(
        test.map { tests ->
            tests.javaLauncher.orNull
                ?.metadata
                ?.let { "${it.vendor} ${it.javaRuntimeVersion}" } ?: currentJavaRuntime()
        },
    )
    testJavaVersion.set(
        test.map {
            it.javaLauncher.orNull
                ?.metadata
                ?.languageVersion
                ?.asInt() ?: Runtime.version().feature()
        },
    )
}

/**
 * [jvmArgs] plus the heap Gradle gives its test workers when the task sets none: `allJvmArgs` omits that implicit
 * `-Xmx512m`, which would leave the children the JVM default (a quarter of the machine's memory). Gradle's worker
 * command line (checked on 8.11 and 9.9 by the heap build test) is the task's `jvmArgs` first, then its own managed
 * `-Xmx` (the default included), so the default goes last and wins over a later-ignored `-XX:MaxHeapSize` in
 * `jvmArgs`; only an `-Xmx` suppresses it, as in Gradle.
 */
internal fun withTestWorkerHeap(jvmArgs: List<String>): List<String> =
    if (jvmArgs.any { it.startsWith("-Xmx") }) jvmArgs else jvmArgs + TEST_WORKER_HEAP

private const val TEST_WORKER_HEAP = "-Xmx512m"

/**
 * What [environment] (the test task's, a copy of the configuring daemon's plus its own entries) sets or changes
 * against the [daemon]'s variables, each value as the task passes it: its string. The children inherit the rest when
 * they start, so a configuration-cache entry holds neither the daemon's variables (secrets among them) nor an old
 * daemon's values. A variable the task removes stays set.
 */
internal fun taskEnvironment(
    environment: Map<String, Any?>,
    daemon: (String) -> String?,
): Map<String, String> =
    environment.mapValues { (_, value) -> "$value" }.filter { (name, value) -> daemon(name) != value }

// JaCoCo's jacocoagent.jar, Kover's kover-jvm-agent and the IntelliJ coverage agent Kover used.
private val COVERAGE_AGENT = Regex("jacoco|kover|intellij-coverage", RegexOption.IGNORE_CASE)

// The jar path ends at the ".jar" that the options' '=' or the argument's end follows; a directory may hold '='.
private val AGENT_JAR = Regex("""^-javaagent:(.*?\.jar)(?:=|$)""", RegexOption.IGNORE_CASE)

private fun isCoverageAgent(arg: String): Boolean {
    val jar = AGENT_JAR.find(arg)?.groupValues?.get(1) ?: return false
    return COVERAGE_AGENT.containsMatchIn(jar.substringAfterLast('/').substringAfterLast('\\'))
}

private fun currentJavaRuntime(): String =
    "${System.getProperty("java.vendor")} ${System.getProperty("java.runtime.version")}"

private fun currentJava(): String = Paths.get(System.getProperty("java.home"), "bin", "java").toString()
