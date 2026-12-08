package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.GradleException

/** The Gradle property naming the mutants to replay. */
internal const val REPLAY_PROPERTY: String = "mutkt.mutants"

// An id ends in its ordinal, so only a comma after one separates ids: a backticked method name may hold commas.
private val BETWEEN_IDS = Regex("""(?<=:\d{1,9})(\s*,)+""")

/** The ids in the property's [value]; none when it is unset. */
internal fun mutantIds(value: String?): Set<String> {
    if (value == null) return emptySet()
    val ids = value.split(BETWEEN_IDS).map(String::trim).filter(String::isNotEmpty)
    if (ids.isEmpty()) throw GradleException("$REPLAY_PROPERTY names no mutant id")
    return ids.toSet()
}

// A replay's survivors are a hand-picked few: accepting them would drop every other entry of the baseline.
internal fun MutKtTask.replayedMutants(): Set<String> {
    val ids = mutantIds(onlyMutants.orNull)
    if (ids.isEmpty()) return ids
    if (updatedSurvivorBaseline.isPresent) {
        throw GradleException("$REPLAY_PROPERTY cannot be used with mutktUpdateBaseline")
    }
    val count = if (ids.size == 1) "1 mutant" else "${ids.size} mutants"
    // A warning: the property can sit in a committed gradle.properties and would turn the gates off unnoticed.
    logger.warn(
        "MutKt replays $count ($REPLAY_PROPERTY), a partial run: the gates failBelowScore and failOnNewSurvivors " +
            "are not applied, nor are since, samplePercent and maxMutantsPerClass, and the reports hold only these",
    )
    return ids
}
