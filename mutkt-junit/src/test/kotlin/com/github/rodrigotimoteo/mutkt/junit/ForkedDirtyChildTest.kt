package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

// An earlier run's class loader that is still reachable is visible to a test that looks through the heap, so a reused
// child must not decide a kill while it holds one.
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedDirtyChildTest {
    @TempDir
    lateinit var dir: Path

    private var executor: ForkedTestExecutor? = null

    @AfterEach
    fun closeExecutor() {
        executor?.close()
    }

    private fun pool(
        test: String,
        jvmArgs: List<String> = emptyList(),
    ) = ForkedTestExecutor(forkSettingsFor(dir, test).copy(jvmArgs = jvmArgs)).also { executor = it }

    private fun ForkedTestExecutor.runMutant() = run(mutantOf(), mutantBytes(), 60.seconds)

    // The first run in a child pins its loader in a JVM-wide static, where a later run finds it.
    private val pins =
        "val first = System.getProperties().getOrPut(\"mutkt.first\") { javaClass.classLoader }; "

    @Test
    fun `a kill from an earlier run's pinned classes is rerun on a fresh child and the dirty one discarded`() {
        // Weak on purpose: only the pinned loader can fail it, never the mutant.
        val test =
            "class CalcTest { @Test fun adds() { Calc().add(2, 3); ${pins}assertSame(javaClass.classLoader, first) } }"
        val pool = pool(test)
        assertEquals(Outcome.Survived, pool.runMutant())
        val dirty = pool.liveProcesses.single()

        assertEquals(Outcome.Survived, pool.runMutant())
        assertFalse(dirty.isAlive)
        assertEquals(2, pool.startedChildren)
        assertEquals(1, pool.liveProcesses.size)
    }

    // Only a soft reference holds the loader, as kotlin-reflect's class cache does: the child clears it first.
    @Test
    fun `a kill in a reused child whose earlier loader only a soft reference holds is not rerun`() {
        val soft = "System.getProperties().put(\"soft\", java.lang.ref.SoftReference(javaClass.classLoader)); "
        val test = "class CalcTest { @Test fun adds() { ${soft}assertEquals(5, Calc().add(2, 3)) } }"
        val pool = pool(test, INTERPRETED)
        repeat(3) { assertKilledBy("CalcTest.adds", pool.runMutant()) }
        assertEquals(1, pool.startedChildren)
    }

    @Test
    fun `a survivor in a dirty child is not rerun`() {
        val pool = pool("class CalcTest { @Test fun adds() { Calc().add(2, 3); $pins} }")
        repeat(2) { assertEquals(Outcome.Survived, pool.runMutant()) }
        assertEquals(1, pool.startedChildren)
    }

    @Test
    fun `a kill in a reused child that holds no earlier loader is not rerun`() {
        val pool = pool("class CalcTest { @Test fun adds() { assertEquals(5, Calc().add(2, 3)) } }", INTERPRETED)
        repeat(3) { assertKilledBy("CalcTest.adds", pool.runMutant()) }
        assertEquals(1, pool.startedChildren)
    }
}
