package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.Phase
import com.github.rodrigotimoteo.mutkt.application.RunTimings
import groovy.json.JsonOutput
import java.io.File
import java.math.BigDecimal
import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal const val TIMINGS_FILE = "timings.json"

private const val MILLIS_SCALE = 3

// Writes the reports, then timings.json: reportWrite is the rendering the run did (inside the report writer) plus
// writing the files, and the wall time ends after it, so it leaves out the survivor baseline that follows.
internal fun writeReports(
    reports: List<File>,
    timingsFile: File,
    result: AnalysisResult,
    start: TimeMark,
) {
    val writing = TimeSource.Monotonic.markNow()
    val texts = listOf(result.summary, result.json, result.html, result.sarif, result.markdown)
    reports.zip(texts).forEach { (file, text) -> file.writeText(text) }
    val reportWrite = result.rendering + writing.elapsedNow()
    val wall = start.elapsedNow()
    timingsFile.writeText(timingsJson(BuildInfo.read().version, wall, result.staging, reportWrite, result.timings))
}

// Hand-written so the key order is fixed and a duration is a number with three decimals, which Groovy's writer
// would not guarantee.
internal fun timingsJson(
    version: String?,
    wall: Duration,
    staging: Duration,
    reportWrite: Duration,
    timings: RunTimings,
): String {
    fun seconds(duration: Duration) = BigDecimal.valueOf(duration.inWholeMilliseconds, MILLIS_SCALE).toPlainString()

    fun phase(phase: Phase) = seconds(timings.phases[phase] ?: Duration.ZERO)
    val executions = timings.executions
    val steps = executions.steps
    return """{"schemaVersion":1,"mutkt":${JsonOutput.toJson(version)},"wallSeconds":${seconds(wall)},""" +
        """"phases":{"staging":${seconds(staging)},"generate":${phase(Phase.GENERATE)},""" +
        """"instrument":${phase(Phase.INSTRUMENT)},"baseline":${phase(Phase.BASELINE)},""" +
        """"toFirstMutant":${phase(Phase.TO_FIRST_MUTANT)},"mutation":${phase(Phase.MUTATION)},""" +
        """"killConfirmation":${phase(Phase.KILL_CONFIRMATION)},"reportWrite":${seconds(reportWrite)}},""" +
        """"executions":{"baseline":${executions.baseline},"mutants":${executions.mutants},""" +
        """"confirmations":${executions.confirmations},""" +
        """"mutantRunMillis":${executions.mutantRunTime.inWholeMilliseconds},""" +
        """"selectedTestMillis":${executions.selectedTestTime.inWholeMilliseconds},""" +
        """"runsWithKnownTestTime":${executions.runsWithKnownTestTime},""" +
        """"childStartMillis":${steps.childStart.inWholeMilliseconds},""" +
        """"loaderMillis":${steps.loader.inWholeMilliseconds},""" +
        """"discoveryMillis":${steps.discovery.inWholeMilliseconds},""" +
        """"executeMillis":${steps.execute.inWholeMilliseconds}}}""" + "\n"
}
