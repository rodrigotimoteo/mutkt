package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class AnalysisConfigTest {
    @Test
    fun `valid config keeps its values`() {
        val config = AnalysisConfig(ClassFilters(), TimeoutSetting(5.seconds), 4)
        assertEquals(TimeoutSetting(5.seconds), config.timeout)
        assertEquals(4, config.parallelism)
    }

    @Test
    fun `timeout must be positive`() {
        for (limit in listOf(Duration.ZERO, (-1).seconds)) {
            assertThrows(IllegalArgumentException::class.java) { config(TimeoutSetting(limit), 1) }
        }
    }

    @Test
    fun `parallelism must be at least one`() {
        assertThrows(IllegalArgumentException::class.java) { config(TimeoutSetting(1.seconds), 0) }
    }

    private fun config(
        timeout: TimeoutSetting,
        parallelism: Int,
    ) = AnalysisConfig(ClassFilters(), timeout, parallelism)
}
