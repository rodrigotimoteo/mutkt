package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.GradleException

private const val UNSUPPORTED = "native, JS and wasm are not supported"

/** The JVM target `mutkt` tests: [wanted], else the only one; fails naming the choices when there is none to take. */
internal fun chooseJvmTarget(
    jvm: Collection<String>,
    others: Collection<String>,
    wanted: String?,
): String {
    fun names(targets: Collection<String>) = targets.sorted().joinToString().ifEmpty { "none" }
    val problem =
        when {
            wanted in jvm || (wanted == null && jvm.size == 1) -> null
            wanted in others -> "MutKt target '$wanted' is not a JVM target ($UNSUPPORTED); JVM targets: ${names(jvm)}"
            wanted != null -> "MutKt cannot find target '$wanted'; JVM targets: ${names(jvm)}"
            jvm.isEmpty() ->
                "MutKt needs a JVM target in the Kotlin Multiplatform plugin ($UNSUPPORTED); " +
                    "this project's targets: ${names(others)}"
            else -> "MutKt found several JVM targets (${names(jvm)}): set mutkt { target = '<name>' }"
        }
    if (problem != null) throw GradleException(problem)
    return wanted ?: jvm.single()
}
