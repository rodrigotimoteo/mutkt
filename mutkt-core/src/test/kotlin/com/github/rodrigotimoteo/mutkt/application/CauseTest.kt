package com.github.rodrigotimoteo.mutkt.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CauseTest {
    @Test
    fun `the last stderr lines stay whole after the capped state, the output tail is dropped`() {
        val state = "Forked test JVM failed (exit code 3) while running a mutant: " + "x".repeat(300)
        val stderr = "a | " + "e".repeat(2000)
        val text = "$state. Last stderr: $stderr. Last output: /home/dev/secret\nmore"
        assertEquals("${state.take(200)}. Last stderr: $stderr", cause(text))
    }

    @Test
    fun `a message without stderr is cut at the output tail as before`() {
        assertEquals("exit code 7", cause("exit code 7. Last output: /home/dev/secret\nmore"))
    }

    @Test
    fun `a stderr block past the bound is cut`() {
        val text = "exit code 3. Last stderr: " + "e".repeat(10_000)
        assertEquals(
            "exit code 3. Last stderr: " + "e".repeat(2048),
            cause(text)?.replace(". Last stderr:  ", ". Last stderr: "),
        )
    }
}
