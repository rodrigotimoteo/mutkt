package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Baseline
import com.github.rodrigotimoteo.mutkt.application.port.Instrumented
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestExecutionStopped
import com.github.rodrigotimoteo.mutkt.application.port.TestExecutor
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.application.port.TimedOutcome
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.junit.fork.ChildFailed
import com.github.rodrigotimoteo.mutkt.junit.fork.ChildProcess
import com.github.rodrigotimoteo.mutkt.junit.fork.ForkReply
import com.github.rodrigotimoteo.mutkt.junit.fork.ForkRequest
import com.github.rodrigotimoteo.mutkt.junit.fork.PreparationStalled
import com.github.rodrigotimoteo.mutkt.junit.fork.ProbedClasses
import com.github.rodrigotimoteo.mutkt.junit.fork.keepsChild
import com.github.rodrigotimoteo.mutkt.junit.fork.mayBeLeftover
import com.github.rodrigotimoteo.mutkt.junit.fork.newToken
import com.github.rodrigotimoteo.mutkt.junit.fork.writeClassFiles
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private const val MAX_START_FAILURES = 3
private const val MAX_STALLS = 3
private const val SHUTDOWN_WAIT_NANOS = 5_000_000_000L
private const val CLOSED = "ForkedTestExecutor is closed"
private const val TMPDIR = "java.io.tmpdir"

/**
 * Runs mutants in a pool of child JVMs (ADR 0008), at most `parallelism` at a time; each child serves one mutant
 * at a time and is reused. A child that times out is killed and replaced, which is what stops an endless loop.
 * A child that dies once the tests started is a kill by the mutant and is replaced (ADR 0002); one that dies
 * before (not for lack of memory), or cannot start, makes [run] throw with its exit code and last output lines.
 * [baseline] and [runIsolated] run on a new child, which then takes an idle one's place in the pool.
 * A child whose memory is past its limits after a run (a run's class loader stays reachable while a library thread or
 * static holds it) is replaced too. With Robolectric on the classpath no child is reused (see [hasRobolectric]).
 * A reused child that runs out of memory, cannot find a class (a leak, a stale loader), fails discovery, fails on its
 * own ([ForkReply.Failed]) or kills while an earlier run's loader is reachable ([ForkReply.Result.dirty]) is discarded,
 * and that mutant runs again on a fresh child, whose outcome counts.
 * [MAX_START_FAILURES] failed starts or [MAX_STALLS] runs with no Started within the preparation limit, each in a row,
 * stop the analysis ([TestExecutionStopped]): every later mutant would fail the same way. The stall count is shared by
 * all children and only a run that gets past preparation resets it; failed starts do not.
 * After 5 dirty first attempts in a row, none shorter than a child start, no child is reused ([DirtyStreak]).
 * [runTimed] adds the start of the child to the steps the child reports.
 * The first child's launch, and the launcher extensions, JDBC drivers and test classes a run skipped, go to [log] (see
 * [describeLaunch]); a null [log], when the build does not log at info level, skips describing them.
 */
public class ForkedTestExecutor(
    private val settings: ForkSettings,
    private val log: ((String) -> Unit)? = null,
) : TestExecutor,
    AutoCloseable {
    private val permits = Semaphore(settings.parallelism)
    private val idle = ConcurrentLinkedDeque<ChildProcess>()
    private val children = CopyOnWriteArrayList<ChildProcess>()
    private val started = AtomicInteger()
    private val failedStarts = AtomicInteger()
    private val stalls = AtomicInteger()
    private val stopped = AtomicReference<String>()
    private val tmpDirs = AtomicInteger()
    private val token = newToken()
    private val forkDir = lazy { createForkDir() }
    private val startup = lazy { writeStartupFile(forkDir.value, settings, projectClasspath, token) }
    private val launchLogged = AtomicBoolean()
    internal var dirtyStreak = DirtyStreak()

    private val shutdownHook = lazy { killOnShutdown(children, forkDir) }

    // Checked here so a missing engine fails before any child JVM starts.
    private val projectClasspath = projectClasspathFor(settings.engines, settings.classpath, settings.engineClasspath)
    private val lock = Any()

    @Volatile private var closed = false

    private val reusing get() = !robolectric && !dirtyStreak.exhausted

    internal val startedChildren: Int get() = started.get()
    internal val liveProcesses: List<Process> get() = children.map { it.process }.filter { it.isAlive }

    override fun run(
        mutant: Mutant,
        bytes: ByteArray,
        deadline: Duration,
        tests: List<TestId>?,
    ): Outcome = runTimed(mutant, bytes, deadline, tests).outcome

    override fun runIsolated(
        mutant: Mutant,
        bytes: ByteArray,
        deadline: Duration,
        tests: List<TestId>?,
    ): Outcome = runTimed(mutant, bytes, deadline, tests, isolated = true).outcome

    override fun runTimed(
        mutant: Mutant,
        bytes: ByteArray,
        deadline: Duration,
        tests: List<TestId>?,
        isolated: Boolean,
    ): TimedOutcome {
        val context = if (isolated) "rerunning tests" else "running a mutant"
        val reply = onChild(deadline, context, fresh = isolated) { ForkRequest.Run(mutant, bytes, it, tests) }
        if (!isolated) reply.skipped.forEach { log?.invoke(it) }
        return TimedOutcome(reply.outcome, reply.elapsedMillis.milliseconds, reply.steps)
    }

    override fun baseline(
        deadline: Duration,
        instrumented: Instrumented?,
    ): Baseline {
        // Under the startup directory, which close() deletes, and under the lock as in command().
        val probed =
            instrumented?.let {
                synchronized(lock) {
                    check(!closed) { CLOSED }
                    val dir = Files.createTempDirectory(startup.value.parent, "probed")
                    ProbedClasses(writeClassFiles(dir, it.classes))
                }
            }
        try {
            // Fresh: after a red probed baseline, a test that passes once per JVM would fail again in the same one.
            val result = onChild(deadline, "running the baseline", fresh = true) { ForkRequest.Baseline(it, probed) }
            val elapsed = result.elapsedMillis.milliseconds
            result.skipped.forEach { log?.invoke(it) }
            return Baseline(result.outcome, elapsed, result.coverage, result.failures, result.traces, result.aborted)
        } finally {
            probed?.dir?.toFile()?.deleteRecursively()
        }
    }

    private fun onChild(
        deadline: Duration,
        context: String,
        fresh: Boolean = false,
        request: (timeoutMillis: Long) -> ForkRequest,
    ): ForkReply.Result {
        require(deadline.isPositive()) { "Deadline must be positive, was $deadline" }
        check(!closed) { CLOSED }
        stopped.throwIfSet()
        val timeoutMillis = deadline.inWholeMilliseconds.coerceAtLeast(1)
        permits.acquire()
        try {
            check(!closed) { CLOSED }
            // A run that held the permit may have stopped the executor while this one waited.
            stopped.throwIfSet()
            // A fresh child takes an idle one's place; once reuse has stopped, every idle child goes.
            val dropped =
                when {
                    dirtyStreak.exhausted -> Int.MAX_VALUE
                    fresh -> 1
                    else -> 0
                }
            idle.pollAll().take(dropped).forEach(::discard)
            val pooled = if (dropped == 0) idle.pollLive(::discard) else null
            val first =
                try {
                    runOnChild(pooled, request(timeoutMillis), context, timeoutMillis)
                } catch (e: ChildFailed) {
                    // Like a leftover, a reused child's own failure may come from earlier runs: a fresh one decides.
                    if (pooled == null) throw e else null
                }
            if (pooled != null && first != null && dirtyStreak.record(first)) log?.invoke(ALWAYS_DIRTY)
            val outcome =
                first?.takeUnless { pooled != null && it.mayBeLeftover() }
                    ?: runOnChild(null, request(timeoutMillis), context, timeoutMillis)
            // A child that close() killed mid-run looks like a kill by the mutant.
            check(!closed) { CLOSED }
            return outcome
        } catch (e: IllegalStateException) {
            // close() kills busy children, which looks like a crash from here.
            throw if (closed) IllegalStateException(CLOSED, e) else e
        } finally {
            permits.release()
        }
    }

    private fun runOnChild(
        pooled: ChildProcess?,
        request: ForkRequest,
        context: String,
        timeoutMillis: Long,
    ): ForkReply.Result {
        val child = pooled ?: start().also { dirtyStreak.started(it.startTime.inWholeMilliseconds) }
        var reusable = false
        try {
            val outcome =
                try {
                    child.exchange(request, context, timeoutMillis, settings.graceMillis, settings.prepareMillis)
                } catch (e: PreparationStalled) {
                    if (stalls.incrementAndGet() < MAX_STALLS) throw e
                    stopped.stop(
                        "Forked test JVMs did not finish loading and discovering the tests within " +
                            "${settings.prepareMillis} ms for $MAX_STALLS mutants in a row, so the analysis stopped. " +
                            "Last child output: ${e.output}",
                    )
                }
            stalls.set(0)
            // A child that timed out may still be running the abandoned mutant thread; one that died is replaced.
            reusable = reusing && child.isAlive && !child.retiring && outcome.keepsChild(pooled != null)
            val start = if (pooled == null) child.startTime else Duration.ZERO
            return outcome.copy(steps = outcome.steps.copy(childStart = start))
        } finally {
            if (reusable) idle.push(child)
            // A close() that raced with the push may already have taken its snapshot.
            if (!reusable || closed) discard(child)
        }
    }

    // Only idle children get a Shutdown frame: a busy child's stream belongs to its running thread, so it is killed.
    override fun close() {
        synchronized(lock) { closed = true }
        try {
            val pooled = generateSequence { idle.poll() }.toList()
            pooled.forEach(ChildProcess::requestShutdown)
            val limit = System.nanoTime() + SHUTDOWN_WAIT_NANOS
            pooled.forEach { it.process.waitFor(maxOf(0, limit - System.nanoTime()), TimeUnit.NANOSECONDS) }
            children.toList().forEach(::discard)
        } finally {
            synchronized(lock) {
                if (shutdownHook.isInitialized()) removeShutdownHook(shutdownHook.value)
                forkDir.deleteIfCreated()
            }
        }
    }

    private fun start(): ChildProcess {
        check(!closed) { CLOSED }
        stopped.throwIfSet()
        val (command, tmpDir) = command()
        val child =
            try {
                ChildProcess.start(command, settings.environment, settings.workingDir, tmpDir, token)
            } catch (e: IllegalStateException) {
                if (failedStarts.incrementAndGet() < MAX_START_FAILURES) throw e
                stopped.stop(
                    "Forked test JVM failed to start $MAX_START_FAILURES times in a row, so the analysis stopped. " +
                        "Last failure: ${e.message}",
                )
            }
        failedStarts.set(0)
        started.incrementAndGet()
        children.add(child)
        if (closed) {
            discard(child)
            error(CLOSED)
        }
        return child
    }

    private fun discard(child: ChildProcess) {
        children.remove(child)
        idle.remove(child)
        child.kill()
    }

    // Under the lock so a close() cannot delete the startup directory just before it is (re)created.
    // Each child gets its own java.io.tmpdir: libraries (Robolectric natives, MockK, JUnit) leave files there that
    // only their shutdown hooks remove, and a killed child runs none; the child deletes it once it is gone.
    private fun command(): Pair<List<String>, Path?> =
        synchronized(lock) {
            check(!closed) { CLOSED }
            shutdownHook.value
            val tmpDir =
                if (userTmpDir) {
                    null
                } else {
                    Files.createDirectory(startup.value.resolveSibling("${tmpDirs.incrementAndGet()}"))
                }
            val jvmArgs =
                (if (robolectric) robolectricJvmArgs() else emptyList()) +
                    jvmLogArgs(settings.jvmArgs) + REPORT_OUT_OF_MEMORY +
                    kotestArgs +
                    listOfNotNull(tmpDir?.let { "-D$TMPDIR=$it" })
            val first = launchLogged.compareAndSet(false, true)
            if (first) log?.invoke(describeLaunch(settings, jvmArgs, classpath, projectClasspath, robolectric))
            listOf(settings.javaExecutable.toString()) + jvmArgs + mainArgs(classpath, startup.value) to tmpDir
        }

    private val userTmpDir = settings.jvmArgs.any { it.startsWith("-D$TMPDIR=") }

    private val robolectric by lazy { settings.classpath.any(::hasRobolectric) }

    // The class directories may stand on the classpath: the test classes are read once, the main classes not at all.
    private val kotestArgs by lazy {
        val dependencies = projectClasspath - setOf(settings.projectClassDir, settings.testClassDir)
        kotestProperties(dependencies, settings.testClassDir, settings.jvmArgs)
    }

    private val classpath by lazy { childClasspathFor(settings.engineClasspath, settings.classpath, settings.engines) }
}
