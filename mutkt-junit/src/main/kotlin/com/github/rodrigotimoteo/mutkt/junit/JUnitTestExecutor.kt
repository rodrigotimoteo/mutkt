package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.ClassFilters
import com.github.rodrigotimoteo.mutkt.application.TestNameFilter
import com.github.rodrigotimoteo.mutkt.application.port.Baseline
import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.Coverage
import com.github.rodrigotimoteo.mutkt.application.port.Instrumented
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestExecutor
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.application.port.TimedOutcome
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.junit.fork.EarlierLoaders
import org.junit.platform.launcher.core.LauncherConfig
import org.junit.platform.launcher.core.LauncherFactory
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds

internal const val JUPITER_ENGINE = "junit-jupiter"

/**
 * Runs the project's tests of the selected [engines] (JUnit tag expressions in [includeTags] and [excludeTags]
 * narrow them; no include tags means all) of the test classes [testFilter] accepts, and of those the tests the Test
 * task's filter [testNameFilter] accepts (class patterns pick classes, method patterns tests), in a fresh class loader
 * per run that defines the project's classes (from memory, the mutant included) and the [classpath], so dependencies
 * resolve project classes but nothing outlives a run.
 * [codeSources] maps binary class names to the location their code source reports (where Gradle built them).
 *
 * Each run executes on its own daemon thread and the deadline starts once the tests are discovered.
 * A baseline on instrumented classes reads their probes after each test class (see [CoverageListener]).
 * A mutant run stops at its first failing test class; a baseline runs them all and keeps the first failure of each.
 * A test class that fails discovery kills the mutant (see [discover] for what counts); a baseline throws instead.
 * A test class shadows the project class of the same name: the tests load it, so that class is never probed or mutated.
 * Loading, linking and discovery are unbounded here: only a forked child limits them (ForkSettings.prepareMillis).
 * On timeout the thread is interrupted and abandoned: an uninterruptible loop keeps burning a core and its
 * class loader stays in memory until the JVM exits. Only a forked JVM can kill it for real (ROD-104).
 * A mutant that ignores interrupts is likewise abandoned but keeps running.
 */
@Suppress("LongParameterList")
public class JUnitTestExecutor(
    projectClasses: List<ClassFile>,
    testClasses: List<ClassFile>,
    classpath: List<Path>,
    engines: List<String> = listOf(JUPITER_ENGINE),
    includeTags: List<String> = emptyList(),
    excludeTags: List<String> = emptyList(),
    codeSources: Map<String, Path> = emptyMap(),
    testFilter: ClassFilters = ClassFilters(),
    testNameFilter: TestNameFilter = TestNameFilter(),
) : TestExecutor,
    AutoCloseable {
    init {
        require(engines.isNotEmpty()) { "The 'engines' setting must not be empty" }
    }

    private val classes = (projectClasses + testClasses).associate { it.name to it.bytes }

    // Classes the filter leaves out still load (as helpers of other tests); they are just never run.
    private val testNameSet = testClasses.map { it.name }.toSet()
    private val testNames =
        testNameSet.filter { testFilter.acceptsClass(it) && testNameFilter.mayIncludeClass(it) }.sorted()
    private val filters = discoveryFilters(engines, includeTags, excludeTags, testNameFilter)
    private val isBroken = brokenHelpers(engines, classes)

    private val classpath = classpath.toList()
    private val codeSources = codeSources.toMap()
    private val drivers = JdbcDrivers(this.classpath, classes.keys)
    internal val earlierLoaders = EarlierLoaders()

    @Volatile private var closed = false

    override fun run(
        mutant: Mutant,
        bytes: ByteArray,
        deadline: Duration,
        tests: List<TestId>?,
    ): Outcome = run(mutant, bytes, deadline, tests) {}.outcome

    // Each run already gets its own class loader; JVM-wide state is shared by every run of an in-process executor.
    override fun runIsolated(
        mutant: Mutant,
        bytes: ByteArray,
        deadline: Duration,
        tests: List<TestId>?,
    ): Outcome = run(mutant, bytes, deadline, tests)

    override fun baseline(
        deadline: Duration,
        instrumented: Instrumented?,
    ): Baseline = baseline(deadline, instrumented) {}

    // [onExecuting] runs once on the worker when the tests are discovered and the deadline is about to start; it is
    // skipped when the mutant or a test class fails to link or discovery fails. The fork protocol reports it as
    // Started. [onSkipped] gets
    // a JDBC driver that cannot load (see [JdbcDrivers]).
    internal fun run(
        mutant: Mutant,
        bytes: ByteArray,
        deadline: Duration,
        tests: List<TestId>?,
        onSkipped: (String) -> Unit = {},
        onExecuting: () -> Unit,
    ): TimedOutcome {
        tests?.forEach { require(it.className in testNameSet) { "No test class ${it.className}" } }
        if (mutant.className in testNameSet) return TimedOutcome(Outcome.NoTests, Duration.ZERO)
        val loaded = classes + (mutant.className to bytes)
        val request = Request(mutant.id.toString(), loaded, mutant.className, tests, onDriverFailed = onSkipped)
        return launch(request, deadline, onExecuting).let { TimedOutcome(it.outcome, it.elapsed) }
    }

    // [onSkipped] gets each launcher extension and JDBC driver that cannot load, and the classes left unselected.
    internal fun baseline(
        deadline: Duration,
        instrumented: Instrumented?,
        onSkipped: (String) -> Unit = {},
        onExecuting: () -> Unit,
    ): Baseline {
        val probed = instrumented?.classes?.filterNot { it.name in testNameSet }
        val loaded = classes + probed.orEmpty().associate { it.name to it.bytes }
        val request =
            Request(
                "the baseline",
                loaded,
                probed = probed?.map { it.name },
                everyClass = true,
                onSkipped = onSkipped,
                onDriverFailed = onSkipped,
            )
        return launch(request, deadline, onExecuting)
    }

    private fun launch(
        request: Request,
        deadline: Duration,
        onExecuting: () -> Unit,
    ): Baseline {
        require(deadline.isPositive()) { "Deadline must be positive, was $deadline" }
        check(!closed) { "JUnitTestExecutor is closed, cannot run ${request.label}" }
        val loaded = request.loaded + drivers.forRun()
        return projectLoader(classpath, JUnitTestExecutor::class.java.classLoader, loaded, codeSources).use { loader ->
            earlierLoaders.add(loader)
            val started = CountDownLatch(1)
            val task =
                FutureTask {
                    // Launcher and engines discover and load through the context loader.
                    Thread.currentThread().contextClassLoader = loader
                    try {
                        execute(request, loader) {
                            onExecuting()
                            started.countDown()
                        }
                    } finally {
                        started.countDown()
                    }
                }
            exposeToSystemLoader(loader)
            Thread(task, "mutkt-mutant-${request.label.hashCode()}").apply { isDaemon = true }.start()
            try {
                // Loading, linking and discovery happen before the latch, so they are not charged to the deadline.
                started.await()
                val start = System.nanoTime()
                val executed =
                    try {
                        task.get(deadline.inWholeNanoseconds, TimeUnit.NANOSECONDS)
                    } catch (_: TimeoutException) {
                        // Failures before the timeout still tell why the suite is red.
                        Executed(Outcome.Timeout, failures = request.failures.toList(), traces = request.traces.toMap())
                    }
                executed.baseline((System.nanoTime() - start).nanoseconds)
            } catch (e: ExecutionException) {
                throw e.cause ?: e
            } finally {
                // No-op when finished; otherwise (timeout, caller interrupted) interrupts the worker and abandons it.
                task.cancel(true)
                exposeToSystemLoader(null)
            }
        }
    }

    override fun close() {
        closed = true
    }

    // The coverage is null unless the request has probed classes.
    private fun execute(
        request: Request,
        loader: MutantClassLoader,
        executing: () -> Unit,
    ): Executed {
        // A mutant or test class that cannot link is a broken input, not a kill.
        // Linking the mutant surfaces VerifyError before any test touches it.
        val selected = request.tests?.let(::methodsByClass) ?: testNames.associateWith { emptyList() }
        val types =
            try {
                request.linked?.let { link(loader.loadClass(it)) }
                selectRoots(selected, loader, isBroken, request.onSkipped)
            } catch (e: LinkageError) {
                return Executed(Outcome.LoadError(e.toString()))
            }
        val coverage = request.probed?.let { CoverageListener(ProbeReader(it)) }
        val outcome =
            try {
                drivers.open(loader, request.onDriverFailed).use {
                    runTests(types, executing, coverage, request, loader)
                }
            } catch (e: TestDiscoveryFailed) {
                // The baseline, which replaces no class, discovered these on the original classes: the mutant did it.
                if (request.linked == null) throw e
                e.kill()
            }
        val aborted = request.aborted.toMap()
        return Executed(outcome, coverage?.coverage(), request.failures.toList(), request.traces.toMap(), aborted)
    }

    private fun runTests(
        types: List<Selected>,
        executing: () -> Unit,
        coverage: CoverageListener?,
        request: Request,
        loader: ClassLoader,
    ): Outcome {
        // A new launcher per run: nothing is cached between runs, and engines must be found via this loader.
        val launcher = withContextLoader(loader) { LauncherFactory.create(launcherConfigOrDefault(request.onSkipped)) }
        // Discovery runs project code (display name generators, orderers): a stall there is not a detection.
        val plans = types.map { discover(launcher, discoveryRequest(it, filters), it.type, loader) }
        executing()
        var testsStarted = 0
        val failures = request.failures
        // An abandoned (interrupted) worker must not run the remaining classes against a closed loader.
        for ((selected, plan) in types.zip(plans).asSequence().takeWhile { !Thread.currentThread().isInterrupted }) {
            val listener = OutcomeListener(request.everyClass && request.traces.size < MAX_TRACED_CLASSES)
            coverage?.testClass = selected.type.name
            coverage?.methodLevel = methodsIndependent(selected.type, selected.type.classLoader)
            withContextLoader(loader) {
                if (coverage == null) launcher.execute(plan, listener) else launcher.execute(plan, listener, coverage)
            }
            coverage?.keepSelectable { unselectable(launcher, it, filters, loader) }
            testsStarted += listener.started
            if (listener.aborted > 0) request.aborted[selected.type.name] = listener.aborted
            listener.killedBy?.let {
                failures +=
                    Outcome.Killed(it, listener.kind, listener.cause, TestId(selected.type.name), listener.missingClass)
                listener.trace?.let { trace -> request.traces[selected.type.name] = trace }
                if (!request.everyClass) return failures.single()
            }
        }
        val mutantRun = !request.everyClass
        val aborted = if (mutantRun) request.aborted else emptyMap()
        return failures.firstOrNull()
            ?: unfailed(testsStarted, aborted, mutantRun && plans.any { it.containsTests() })
    }

    // [linked] is the mutated class, linked before the tests run; null when nothing is replaced. [tests] are the tests
    // to run, in order (all when null); the probes of [probed] are read, and only when it is not null. [everyClass]
    // goes on past a failing test class; [failures] collects the first failure of each, read on timeout too, and
    // [traces] their stack traces by test class. [onSkipped] extensions, classes; [onDriverFailed] drivers.
    private data class Request(
        val label: String,
        val loaded: Map<String, ByteArray>,
        val linked: String? = null,
        val tests: List<TestId>? = null,
        val probed: List<String>? = null,
        val everyClass: Boolean = false,
        val failures: MutableList<Outcome.Killed> = CopyOnWriteArrayList(),
        val traces: MutableMap<String, String> = ConcurrentHashMap(),
        val aborted: MutableMap<String, Int> = ConcurrentHashMap(),
        val onSkipped: (String) -> Unit = {},
        val onDriverFailed: (String) -> Unit = {},
    )

    private data class Executed(
        val outcome: Outcome,
        val coverage: Coverage? = null,
        val failures: List<Outcome.Killed> = emptyList(),
        val traces: Map<String, String> = emptyMap(),
        val aborted: Map<String, Int> = emptyMap(),
    ) {
        fun baseline(elapsed: Duration) = Baseline(outcome, elapsed, coverage, failures, traces, aborted)
    }
}

// A Platform before 1.8 lacks the extension API launcherConfig uses (NoClassDefFoundError, NoSuchMethodError): it
// registers its extensions itself, failing on one that cannot load, as before. Kept out of LauncherExtensions.kt so
// that its class failing to link is caught here.
private fun launcherConfigOrDefault(onSkipped: (String) -> Unit): LauncherConfig =
    try {
        launcherConfig(Thread.currentThread().contextClassLoader, onSkipped)
    } catch (_: LinkageError) {
        LauncherConfig.builder().enableTestEngineAutoRegistration(true).build()
    }
