package com.github.rodrigotimoteo.mutkt.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TestWorkerHeapTest {
    @Test
    fun `adds Gradle's default test worker heap when the arguments set none`() {
        assertEquals(listOf("-Xmx512m", "-Dsample=1"), withTestWorkerHeap(listOf("-Dsample=1")))
    }

    @Test
    fun `keeps the heap the task sets`() {
        val args = listOf("-Xms64m", "-Xmx256m")

        assertEquals(args, withTestWorkerHeap(args))
    }
}
