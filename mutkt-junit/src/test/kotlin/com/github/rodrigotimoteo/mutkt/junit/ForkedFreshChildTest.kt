package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.time.Duration.Companion.seconds

// Children that are dirty on every reuse cost a rerun per kill (ADR 0008): after 5 in a row each run gets its own.
@Timeout(value = 240, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedFreshChildTest {
    @TempDir
    lateinit var dir: Path

    private var executor: ForkedTestExecutor? = null
    private val lines = CopyOnWriteArrayList<String>()
    private val notices get() = lines.filter { it == ALWAYS_DIRTY }
    private val executionsFile get() = dir.resolve("executions")
    private val executions get() = if (executionsFile.exists()) executionsFile.readText().length else 0

    @AfterEach
    fun closeExecutor() {
        executor?.close()
    }

    // Each execution appends to a file. The pin keeps this run's class loader reachable, as a library thread would, so
    // every reuse reads dirty. A child start counts as free, so that a run is never shorter than a start (that rule is
    // in DirtyStreakTest).
    private fun pool(parallelism: Int = 1): ForkedTestExecutor {
        val pin = "System.getProperties().getOrPut(\"mutkt.first\") { javaClass.classLoader }"
        val test =
            "class CalcTest { @Test fun adds() { java.io.File(\"$executionsFile\").appendText(\"x\"); " +
                "$pin; assertEquals(5, Calc().add(2, 3)) } }"
        val settings = forkSettingsFor(dir, test, parallelism = parallelism).copy(jvmArgs = INTERPRETED)
        return ForkedTestExecutor(settings, lines::add).also {
            it.dirtyStreak = DirtyStreak { 0 }
            executor = it
        }
    }

    private fun ForkedTestExecutor.kill() = run(mutantOf(), mutantBytes(), 60.seconds)

    private fun ForkedTestExecutor.survive() = run(mutantOf(), mutantBytes(CALC), 60.seconds)

    @Test
    fun `after 5 dirty runs in a row each run gets a fresh child and its kill is not rerun`() {
        val pool = pool()
        repeat(6) { assertKilledBy("CalcTest.adds", pool.kill()) }
        // The first run is clean and kept; each of the next 5 is dirty, killed, and rerun on a fresh child.
        assertEquals(11, executions)
        assertEquals(6, pool.startedChildren)
        assertEquals(listOf(ALWAYS_DIRTY), notices)

        repeat(2) { assertKilledBy("CalcTest.adds", pool.kill()) }
        assertEquals(13, executions)
        assertEquals(8, pool.startedChildren)
        assertTrue(pool.liveProcesses.isEmpty(), "every child is discarded after its run")
        assertEquals(listOf(ALWAYS_DIRTY), notices)
    }

    @Test
    fun `a survivor is never rerun, before or after the switch`() {
        val pool = pool()
        repeat(9) { assertEquals(Outcome.Survived, pool.survive()) }
        assertEquals(9, executions)
        assertEquals(listOf(ALWAYS_DIRTY), notices)
        // Reused until the fifth dirty attempt (run 6), then one fresh child per run (runs 7 to 9).
        assertEquals(4, pool.startedChildren)
    }

    @Test
    fun `parallel runs across the switch each report one result and leave no child behind`() {
        val parallelism = 3
        val runs = 18
        val pool = pool(parallelism)
        val threads = Executors.newFixedThreadPool(parallelism)
        try {
            val futures = (1..runs).map { threads.submit<Outcome> { pool.kill() } }
            var mostAlive = 0
            while (!futures.all { it.isDone }) {
                mostAlive = maxOf(mostAlive, pool.liveProcesses.size)
                Thread.sleep(50)
            }
            val results = futures.map { it.get() }
            assertEquals(runs, results.size)
            results.forEach { assertKilledBy("CalcTest.adds", it) }
            assertEquals(listOf(ALWAYS_DIRTY), notices)
            assertTrue(mostAlive <= parallelism, "$mostAlive children alive at once")
            // One child per run at most, plus a rerun for each of the runs that ran before the switch.
            assertTrue(pool.startedChildren <= 2 * runs, "${pool.startedChildren} children started")
            assertTrue(pool.liveProcesses.isEmpty(), "children left alive")
        } finally {
            threads.shutdownNow()
        }
    }
}
