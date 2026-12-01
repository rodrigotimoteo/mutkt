package com.github.rodrigotimoteo.mutkt.junit

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

// The child's stdout carries the protocol frames, so JVM log output must go to stderr.
class JvmLogArgsTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `the JVM's warnings go to stderr before the build's arguments`() {
        assertEquals(
            listOf("-Xlog:disable", "-Xlog:all=warning,cds=off:stderr", "-Xmx1g"),
            logToStderr(listOf("-Xmx1g")),
        )
    }

    @Test
    fun `a build's log to stdout goes to stderr`() {
        val args =
            listOf(
                "-Xlog",
                "-Xlog:gc",
                "-Xlog:gc:stdout",
                "-Xlog:gc::uptime",
                "-Xlog:gc*=debug:#0:tags:foldmultilines=true",
            )
        val expected =
            listOf(
                "-Xlog:all:stderr",
                "-Xlog:gc:stderr",
                "-Xlog:gc:stderr",
                "-Xlog:gc:stderr:uptime",
                "-Xlog:gc*=debug:stderr:tags:foldmultilines=true",
            )
        assertEquals(expected, logToStderr(args).drop(2))
    }

    @Test
    fun `other outputs and log options stay as they are`() {
        val args =
            listOf("-Xlog:gc:file=C:\\gc.log", "-Xlog:gc:stderr", "-Xlog:disable", "-Xlog:async", "-Xlogfoo", "-Dlog=x")
        assertEquals(args, logToStderr(args).drop(2))
    }

    @Test
    @Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    fun `a child the build asks to log GC still answers`() {
        val settings = forkSettingsFor(dir, "class CalcTest { @Test fun adds() = assertEquals(3, Calc().add(1, 2)) }")
        ForkedTestExecutor(settings.copy(jvmArgs = listOf("-Xlog:gc*", "-Xlog:safepoint::uptime"))).use {
            assertKilledBy("CalcTest.adds", it.run(mutantOf(), mutantBytes(), deadline))
        }
    }
}
