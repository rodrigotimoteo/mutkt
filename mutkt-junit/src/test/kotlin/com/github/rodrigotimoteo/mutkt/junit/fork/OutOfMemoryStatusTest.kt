package com.github.rodrigotimoteo.mutkt.junit.fork

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class OutOfMemoryStatusTest {
    @Test
    fun `a child that told the parent ends as any failed child`() {
        assertEquals(3, outOfMemoryStatus {})
    }

    @Test
    fun `a second OutOfMemoryError while telling the parent ends in the out of memory status`() {
        assertEquals(EXIT_OUT_OF_MEMORY, outOfMemoryStatus { throw OutOfMemoryError("again") })
    }
}
