package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import org.junit.platform.engine.TestExecutionResult
import org.junit.platform.engine.UniqueId
import org.junit.platform.engine.support.descriptor.ClassSource
import org.junit.platform.engine.support.descriptor.MethodSource
import org.junit.platform.launcher.TestExecutionListener
import org.junit.platform.launcher.TestIdentifier
import org.junit.platform.launcher.TestPlan
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds

// The first FAILED result is kept: the executor stops after the class that has it, so this is the first observed
// failure, not every test that could kill the mutant.
// Only FAILED counts: aborted (assumptions) and skipped (@Disabled) are not kills. The aborted ones are counted, as
// they checked nothing.
// Only a [traced] listener (the baseline's) keeps that failure's stack trace.
internal class OutcomeListener(
    private val traced: Boolean = false,
) : TestExecutionListener {
    private val startedTests = ConcurrentHashMap.newKeySet<String>()
    val started: Int get() = startedTests.size
    var killedBy: String? = null
        private set
    var cause: String? = null
        private set
    var kind: KillKind = KillKind.EXCEPTION
        private set
    var trace: String? = null
        private set
    var aborted = 0
        private set
    private var plan: TestPlan? = null

    // A mutant can make a class unloadable (a mutated Class.forName name), but so can a reused JVM's stale loader.
    var missingClass: Boolean = false
        private set

    override fun testPlanExecutionStarted(testPlan: TestPlan) {
        plan = testPlan
    }

    // From the first test starting to the last finishing as the launcher reports them, zero when none ran.
    val testSpan: Duration
        get() = synchronized(this) { lastFinish?.let { maxOf(0L, it - firstStart).nanoseconds } ?: Duration.ZERO }
    private var firstStart = 0L
    private var lastFinish: Long? = null

    override fun executionStarted(id: TestIdentifier) {
        if (!id.isTest) return
        synchronized(this) {
            if (startedTests.isEmpty()) firstStart = System.nanoTime()
            startedTests += id.uniqueId
        }
    }

    override fun executionFinished(
        id: TestIdentifier,
        result: TestExecutionResult,
    ) {
        if (id.isTest) {
            // Tests can finish in any order when the engine runs them in parallel.
            synchronized(this) { lastFinish = maxOf(lastFinish ?: Long.MIN_VALUE, System.nanoTime()) }
        }
        // A class whose assumption fails starts none of its tests (@BeforeAll) or has run them all (@AfterAll), and a
        // template has none in the plan yet: what was cut short counts as one at least.
        if (result.status == TestExecutionResult.Status.ABORTED) {
            val below = plan?.getDescendants(id).orEmpty()
            aborted += maxOf(1, below.count { it.isTest && it.uniqueId !in startedTests })
        }
        if (result.status == TestExecutionResult.Status.FAILED && killedBy == null) {
            killedBy = label(name(id))
            cause = result.throwable.map { describe(it) }.orElse(null)
            kind = kindOf(result.throwable.orElse(null))
            missingClass = chain(result.throwable.orElse(null)).any { it is ClassNotFoundException }
            if (traced) trace = result.throwable.map { it.boundedTrace() }.orElse(null)
        }
    }

    // AssertionError is a bootstrap class, so the test loader's subclasses (opentest4j, kotlin.test, AssertJ, Truth,
    // Kotest, Mockito verification) all match it. Wrappers (an ExecutionException from a future) hide it in the cause
    // chain, which is walked to a bound because a chain can loop.
    private fun kindOf(throwable: Throwable?): KillKind =
        if (chain(throwable).any { it is AssertionError }) {
            KillKind.ASSERTION
        } else {
            KillKind.EXCEPTION
        }

    private fun chain(throwable: Throwable?) = generateSequence(throwable) { it.cause }.take(MAX_CAUSE_DEPTH)

    private fun name(id: TestIdentifier): String =
        when (val source = id.source.orElse(null)) {
            is MethodSource -> "${source.className}.${source.methodName}${invocation(id)}"
            is ClassSource -> source.className
            else -> id.displayName
        }

    // Invocations of a parameterized or dynamic test share the method source: the segment (#2) tells them apart even
    // when custom display names repeat, and the display name keeps the label readable.
    private fun invocation(id: TestIdentifier): String {
        val segment = UniqueId.parse(id.uniqueId).lastSegment
        return if (segment.type in INVOCATION_SEGMENTS) "[${segment.value}] ${cut(id.displayName, MAX_DISPLAY)}" else ""
    }

    // The label ends up in reports: one line, bounded. Only the display name is cut (in invocation), so the
    // [#n] segment survives; this cut is a last resort for an extreme class or method name.
    private fun label(name: String) = cut(name, MAX_LABEL)

    // The cause is shown in a baseline error: one line, and the ellipsis marks a cut.
    private fun describe(throwable: Throwable) = cut(throwable.toString(), MAX_CAUSE)

    private fun cut(
        text: String,
        max: Int,
    ): String {
        val line = text.replace(WHITESPACE, " ").trim()
        return if (line.length <= max) line else line.take(max - 1) + "…"
    }
}

// The outcome of a run without a failure. The baseline counts its aborted tests apart (an empty [aborted] here) and
// passes no [planned], as its outcome only says whether the suite is green. A mutant run that had tests [planned] and
// started none had them all skipped or disabled.
internal fun unfailed(
    started: Int,
    aborted: Map<String, Int>,
    planned: Boolean,
): Outcome =
    when {
        aborted.isNotEmpty() || started == 0 && planned -> Outcome.Aborted(aborted.toMap(), started > 0)
        started == 0 -> Outcome.NoTests
        else -> Outcome.Survived
    }

private val INVOCATION_SEGMENTS = setOf("test-template-invocation", "dynamic-test")

private val WHITESPACE = Regex("\\s+")

private const val MAX_LABEL = 200

private const val MAX_DISPLAY = 100

private const val MAX_CAUSE = 200

private const val MAX_CAUSE_DEPTH = 32
