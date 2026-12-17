package com.github.rodrigotimoteo.mutkt.junit

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

private const val SOFT_CLEARED = "-XX:SoftRefLRUPolicyMSPerMB=0"

class JvmLogArgsTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `the JVM's CDS warnings are off, before the build's arguments`() {
        assertEquals(
            listOf("-Xlog:disable", "-Xlog:all=warning,cds=off:stderr", SOFT_CLEARED, "-Xlog:gc:stdout", "-Xmx1g"),
            jvmLogArgs(listOf("-Xlog:gc:stdout", "-Xmx1g")),
        )
    }

    // The last of two settings wins, so the build's own value must come after MutKt's.
    @Test
    fun `soft references are cleared at the first collection, unless the build sets its own policy`() {
        val args = jvmLogArgs(listOf("-XX:SoftRefLRUPolicyMSPerMB=1000", "-Xmx1g"))
        assertEquals(listOf(SOFT_CLEARED, "-XX:SoftRefLRUPolicyMSPerMB=1000", "-Xmx1g"), args.drop(2))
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
