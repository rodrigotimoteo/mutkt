package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

// A child's system loader sees no engine, so the launcher only finds one through the project loader.
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedContextLoaderTest {
    @TempDir
    lateinit var dir: Path

    private var executor: ForkedTestExecutor? = null

    @AfterEach
    fun closeExecutor() {
        executor?.close()
    }

    @Test
    fun `a test class that clears the context class loader leaves the next test class and run working`() {
        val pool = ForkedTestExecutor(forkSettingsFor(dir, "$CLEARS\n$CALC_TEST")).also { executor = it }

        assertKilledBy("CalcTest.adds", pool.run(mutantOf(), mutantBytes(), 60.seconds))
        assertEquals(Outcome.Survived, pool.run(mutantOf(), mutantBytes(CALC), 60.seconds))
        assertEquals(Outcome.Survived, pool.baseline(60.seconds, null).outcome)
        assertEquals(1, pool.startedChildren)
    }

    private companion object {
        // Sorted before CalcTest, so it runs first.
        const val CLEARS =
            "class AClearsLoaderTest { @Test fun clears() { Thread.currentThread().contextClassLoader = null } }"
        const val CALC_TEST = "class CalcTest { @Test fun adds() { assertEquals(5, Calc().add(2, 3)) } }"
    }
}
