package com.github.rodrigotimoteo.mutkt.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TestWorkerHeapTest {
    @Test
    fun `adds Gradle's default test worker heap after the arguments when they set none`() {
        assertEquals(listOf("-Dsample=1", "-Xmx512m"), withTestWorkerHeap(listOf("-Dsample=1")))
    }

    @Test
    fun `keeps the heap the task sets`() {
        val args = listOf("-Xms64m", "-Xmx256m")

        assertEquals(args, withTestWorkerHeap(args))
    }

    @Test
    fun `adds nothing when -Xmx is given twice`() {
        val args = listOf("-Xmx512m", "-Dsample=1", "-Xmx512m")

        assertEquals(args, withTestWorkerHeap(args))
    }

    @Test
    fun `the default wins over a MaxHeapSize flag, as Gradle's own worker does`() {
        assertEquals(listOf("-XX:MaxHeapSize=2g", "-Xmx512m"), withTestWorkerHeap(listOf("-XX:MaxHeapSize=2g")))
    }
}
