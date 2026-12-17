package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.Executions
import com.github.rodrigotimoteo.mutkt.application.Phase
import com.github.rodrigotimoteo.mutkt.application.RunTimings
import com.github.rodrigotimoteo.mutkt.application.port.RunSteps
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class TimingsJsonTest {
    private val timings =
        RunTimings(
            mapOf(
                Phase.GENERATE to 120.milliseconds,
                Phase.INSTRUMENT to 80.milliseconds,
                Phase.BASELINE to 2.seconds + 5.milliseconds,
                Phase.TO_FIRST_MUTANT to 2.seconds + 400.milliseconds,
                Phase.MUTATION to 61.seconds,
                Phase.KILL_CONFIRMATION to Duration.ZERO,
            ),
            Executions(
                baseline = 1,
                mutants = 42,
                confirmations = 3,
                runsWithKnownTestTime = 40,
                mutantRunTime = 61.seconds + 999_999.nanoseconds,
                selectedTestTime = 12.seconds + 500.milliseconds,
                steps = RunSteps(1.seconds + 999_999.nanoseconds, 2.milliseconds, 30.milliseconds, 4.seconds),
            ),
        )

    @Test
    fun `serialises the phases and counts in a fixed key order with seconds to the millisecond`() {
        val json =
            timingsJson("0.8.0", 70.seconds + 250.milliseconds, 1.seconds + 500.milliseconds, 9.milliseconds, timings)

        assertEquals(
            """{"schemaVersion":1,"mutkt":"0.8.0","wallSeconds":70.250,""" +
                """"phases":{"staging":1.500,"generate":0.120,"instrument":0.080,"baseline":2.005,""" +
                """"toFirstMutant":2.400,"mutation":61.000,"killConfirmation":0.000,"reportWrite":0.009},""" +
                """"executions":{"baseline":1,"mutants":42,"confirmations":3,""" +
                """"mutantRunMillis":61000,"selectedTestMillis":12500,"runsWithKnownTestTime":40,""" +
                """"childStartMillis":1000,"loaderMillis":2,"discoveryMillis":30,"executeMillis":4000}}""" + "\n",
            json,
        )
    }

    @Test
    fun `a build without a version writes null`() {
        val json = timingsJson(null, Duration.ZERO, Duration.ZERO, Duration.ZERO, timings)

        assertTrue("\"mutkt\":null," in json, json)
    }

    @Test
    fun `a duration under a millisecond rounds down to zero`() {
        val json = timingsJson("1", Duration.ZERO, 999_999.nanoseconds, Duration.ZERO, timings)

        assertTrue("\"staging\":0.000," in json, json)
    }

    @Test
    fun `reportWrite adds the rendering the report writer did to the writing of the files`(
        @TempDir dir: File,
    ) {
        val result =
            AnalysisResult(
                summary = "summary",
                score = 1.0,
                ran = 1,
                errors = 0,
                cappedBelowTests = null,
                nothingReached = null,
                json = "{}",
                html = "<html>",
                sarif = "{}",
                markdown = "# md",
                annotations = "",
                timings = timings,
                staging = 1.seconds,
                rendering = 5.seconds,
                survivors = { emptyList() },
            )
        val reports = listOf("a.txt", "b.json", "c.html", "d.sarif", "e.md").map { File(dir, it) }

        writeReports(reports, File(dir, TIMINGS_FILE), result, TimeSource.Monotonic.markNow())

        val written = File(dir, TIMINGS_FILE).readText()
        val reportWrite =
            Regex("\"reportWrite\":(\\d+\\.\\d{3})")
                .find(written)
                ?.groupValues
                ?.get(1)
                ?.toDouble()
        assertEquals("summary", reports.first().readText())
        assertTrue(reportWrite != null && reportWrite >= 5.0 && reportWrite < 5.5, written)
        assertTrue("\"staging\":1.000," in written, written)
    }
}
