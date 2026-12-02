package com.github.rodrigotimoteo.mutkt.gradle

import java.io.File

internal const val RESOURCE_NOT_FOUND: String = "Resources\$NotFoundException"

// Robolectric reads the resource APK built for the run. Some plugins wire resources only when a Test task is in the
// task graph, which `mutkt` leaves out so the tests do not run, so the APK can differ from the unit-test task's.
internal fun MutKtAndroidTask.resourceApkHint(traces: String): String? {
    if (RESOURCE_NOT_FOUND !in traces) return null
    return resourceApkHint(buildDirectory.get().asFile, testTaskInGraph.orNull, path)
}

internal fun resourceApkHint(
    buildDir: File,
    testTaskInGraph: Boolean?,
    taskPath: String,
): String {
    val apks =
        buildDir
            .walkTopDown()
            .filter { it.isFile && it.extension == "ap_" }
            .sortedBy { it.path }
            .joinToString("\n") { "  ${it.relativeTo(buildDir).invariantSeparatorsPath} (${it.length()} bytes)" }
            .ifEmpty { "  none" }
    val graph =
        when (testTaskInGraph) {
            true -> "A Test task was in the task graph."
            false -> "No Test task was in the task graph."
            null -> "Whether a Test task was in the task graph is unknown."
        }
    return "A resource lookup failed ($RESOURCE_NOT_FOUND). $graph Resource APKs under ${buildDir.path}:\n$apks\n" +
        "A plugin that wires resources only when a Test task is in the graph can build different ones when $taskPath " +
        "runs alone: request the unit-test task in the same invocation, as in " +
        "./gradlew <unit-test task> --tests <any test> $taskPath (docs/ANDROID.md)"
}
