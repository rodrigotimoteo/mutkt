package com.github.rodrigotimoteo.mutkt.junit

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class JvmLogArgsTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `the JVM's CDS warnings are off, before the build's arguments`() {
        assertEquals(
            listOf("-Xlog:disable", "-Xlog:all=warning,cds=off:stderr", "-Xlog:gc:stdout", "-Xmx1g"),
            jvmLogArgs(listOf("-Xlog:gc:stdout", "-Xmx1g")),
        )
    }

    // Frames do not travel on stdout, so JVM output there is only log output.
    @Test
    @Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    fun `a child the build asks to log GC to stdout still answers`() {
        val settings = forkSettingsFor(dir, "class CalcTest { @Test fun adds() = assertEquals(3, Calc().add(1, 2)) }")
        val jvmArgs = listOf("-verbose:gc", "-Xlog:gc*:stdout", "-Xlog:safepoint::uptime")
        ForkedTestExecutor(settings.copy(jvmArgs = jvmArgs)).use {
            assertKilledBy("CalcTest.adds", it.run(mutantOf(), mutantBytes(), deadline))
        }
    }
}
