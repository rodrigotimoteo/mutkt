package com.github.rodrigotimoteo.mutkt.domain

/**
 * What a report says about the run behind it, so findings can be tied to a build and its settings: the MutKt
 * [mutktVersion] and the [gitCommit] it was built from (null when unknown), the JUnit [engines] and Android [variant],
 * the [sampleRatio] when sampling was asked for, the [targetClasses] globs and those of them that matched no class.
 */
public data class RunInfo(
    val mutktVersion: String? = null,
    val gitCommit: String? = null,
    val engines: List<String> = emptyList(),
    val variant: String? = null,
    val sampleRatio: Double? = null,
    val targetClasses: List<String> = emptyList(),
    val unmatchedTargets: List<String> = emptyList(),
)
