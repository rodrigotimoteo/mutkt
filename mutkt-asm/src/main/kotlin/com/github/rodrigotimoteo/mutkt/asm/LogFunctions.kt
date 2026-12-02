package com.github.rodrigotimoteo.mutkt.asm

private val LEVELS = listOf("trace", "debug", "info", "warn", "error")
private val ANDROID_LEVELS = listOf("v", "d", "i", "w", "e", "wtf")

private val DEFAULTS =
    mapOf(
        "org.slf4j.Logger" to LEVELS,
        "android.util.Log" to ANDROID_LEVELS,
        "timber.log.Timber" to ANDROID_LEVELS,
        "timber.log.Timber\$Forest" to ANDROID_LEVELS,
        "timber.log.Timber\$Tree" to ANDROID_LEVELS,
        "mu.KLogger" to LEVELS,
        "io.github.oshai.kotlinlogging.KLogger" to LEVELS,
        "java.util.logging.Logger" to listOf("severe", "warning", "info", "config", "fine", "finer", "finest", "log"),
    ).flatMap { (owner, names) -> names.map { "$owner#$it" } }

/**
 * The methods whose calls only log: the default loggers and [extra] entries, `pkg.Class` (every method) or
 * `pkg.Class#method`, a nested class written with `$`. A call's owner is matched exactly.
 */
internal class LogFunctions(
    extra: Collection<String> = emptyList(),
) {
    // Internal class name to its method names; null means every method.
    private val owners: Map<String, Set<String>?>

    /**
     * The method names of [extra] entries: an inline function's lambda is known by its name alone, so a default
     * name (`info`, `log`) must never match, or a project's own `inline fun log(block)` would lose its sites.
     */
    val names: Set<String>

    init {
        val entries = (DEFAULTS + extra).map(::parse)
        owners =
            entries.groupBy({ it.first }, { it.second }).mapValues { (_, methods) ->
                if (null in methods) null else methods.filterNotNull().toSet()
            }
        names = extra.mapNotNullTo(HashSet()) { parse(it).second }
    }

    fun isLog(
        owner: String,
        name: String,
    ): Boolean = owner in owners && owners[owner]?.contains(name) ?: true

    private fun parse(entry: String): Pair<String, String?> {
        val owner = entry.substringBefore('#').trim()
        require(owner.isNotEmpty()) { "Empty class in logFunctions entry '$entry'" }
        val method = entry.substringAfter('#', "").trim()
        require('#' !in entry || method.isNotEmpty()) {
            "logFunctions entry '$entry' names no method: write '$owner' to list every method"
        }
        return owner.replace('.', '/') to method.takeIf { it.isNotEmpty() }
    }
}
