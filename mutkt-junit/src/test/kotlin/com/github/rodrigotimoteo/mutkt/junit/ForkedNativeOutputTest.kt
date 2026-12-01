package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

// Native code (a JNI library) writes to file descriptor 1 directly, past System.setOut.
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedNativeOutputTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `raw bytes on the child's stdout mid-run do not break the runs`() {
        // Not closed: that would close descriptor 1. The bytes read as a frame header of 5 then part of a payload.
        val test =
            """
            class CalcTest {
                @Test fun adds() {
                    java.io.FileOutputStream(java.io.FileDescriptor.out).write(byteArrayOf(0, 0, 0, 5, 1, 2, 3))
                    assertEquals(5, Calc().add(2, 3))
                }
            }
            """.trimIndent()
        ForkedTestExecutor(forkSettingsFor(dir, test)).use {
            assertEquals(Outcome.Survived, it.baseline(60.seconds).outcome)
            assertKilledBy("CalcTest.adds", it.run(mutantOf(), mutantBytes(), deadline))
            assertEquals(Outcome.Survived, it.run(mutantOf(), mutantBytes(CALC), deadline))
        }
    }
}
