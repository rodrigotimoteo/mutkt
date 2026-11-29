package com.github.rodrigotimoteo.mutkt.junit

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedBaselineTraceTest {
    @TempDir
    lateinit var dir: Path

    private var executor: ForkedTestExecutor? = null

    @AfterEach
    fun closeExecutor() {
        executor?.close()
    }

    @Test
    fun `a red baseline brings back the stack trace of each failing class from the child`() {
        val test =
            "class ATest { @Test fun a() { fail<Unit>(\"a\") } } class BTest { @Test fun ok() {} } " +
                "class CTest { @Test fun c() { check(Calc().add(1, 1) == 3) { \"c\" } } }"
        val pool = ForkedTestExecutor(forkSettingsFor(dir, test)).also { executor = it }
        val traces = pool.baseline(60.seconds).traces
        assertEquals(setOf("ATest", "CTest"), traces.keys)
        assertTrue("\tat ATest.a(" in traces.getValue("ATest"), traces["ATest"])
        val c = traces.getValue("CTest")
        assertTrue(c.startsWith("java.lang.IllegalStateException: c\n"), c)
        assertTrue("\tat CTest.c(" in c, c)
        // The child keeps serving mutants after a traced baseline.
        assertKilledBy("ATest.a", pool.run(mutantOf(), mutantBytes(CALC), 60.seconds))
    }
}
