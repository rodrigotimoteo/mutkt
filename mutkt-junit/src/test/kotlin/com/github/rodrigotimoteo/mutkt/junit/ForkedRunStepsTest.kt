package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val LONG = 60.seconds

private const val ADDS_TEST = "class CalcTest { @Test fun adds() { assertEquals(5, Calc().add(2, 3)) } }"

@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedRunStepsTest {
    @TempDir
    lateinit var dir: Path

    private var executor: ForkedTestExecutor? = null

    @AfterEach
    fun closeExecutor() {
        executor?.close()
    }

    private fun pool() = ForkedTestExecutor(forkSettingsFor(dir, ADDS_TEST)).also { executor = it }

    @Test
    fun `a run on a new child reports its start and the child's steps, a run on the pooled child no start`() {
        val pool = pool()

        val first = pool.runTimed(mutantOf(), mutantBytes(CALC), LONG, null)
        val second = pool.runTimed(mutantOf(), mutantBytes(CALC), LONG, null)

        assertEquals(Outcome.Survived, first.outcome)
        assertTrue(first.steps.childStart.isPositive(), "${first.steps}")
        assertEquals(Duration.ZERO, second.steps.childStart)
        listOf(first.steps, second.steps).forEach {
            assertTrue(it.loader.isPositive() && it.discovery.isPositive(), "$it")
            assertTrue(it.execute >= Duration.ZERO, "$it")
        }
        assertEquals(1, pool.startedChildren)
    }

    @Test
    fun `an isolated run takes a new child, so it reports a start`() {
        val pool = pool()
        pool.runTimed(mutantOf(), mutantBytes(CALC), LONG, null)

        val isolated = pool.runTimed(mutantOf(), mutantBytes(CALC), LONG, null, isolated = true)

        assertTrue(isolated.steps.childStart.isPositive(), "${isolated.steps}")
        assertEquals(2, pool.startedChildren)
    }
}
