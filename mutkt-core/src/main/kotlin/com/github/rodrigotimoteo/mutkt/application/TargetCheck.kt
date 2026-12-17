package com.github.rodrigotimoteo.mutkt.application

private const val MAX_NEAREST = 3

private const val SOME_UNMATCHED = "Some targetClasses entries match no class"

private const val STAR_HINT =
    "`*` does not cross a dot and `**` does: `pkg.*` matches pkg.A but not pkg.sub.B, `pkg.**` matches both."

/** The include globs that match none of [classNames]; none without classes, which says nothing of the globs. */
internal fun unmatchedTargets(
    includes: List<Glob>,
    classNames: List<String>,
): List<Glob> = if (classNames.isEmpty()) emptyList() else includes.filter { glob -> classNames.none(glob::matches) }

// An include that selects nothing is almost always a `*` meant as `**`; a silent run with no mutants would hide it.
// Only a warning: a convention plugin may set the same globs on modules whose classes live elsewhere. No classes at
// all says nothing about the patterns, so it is left alone.
internal fun checkTargets(
    includes: List<Glob>,
    classNames: List<String>,
    onWarning: (String) -> Unit,
) {
    val unmatched = unmatchedTargets(includes, classNames)
    if (unmatched.isEmpty()) return
    val packages = classNames.mapNotNull { name -> name.substringBeforeLast('.', "").ifEmpty { null } }.toSortedSet()
    val lines = unmatched.joinToString("\n") { "  ${it.pattern} matched 0 classes${nearest(it, packages)}" }
    val header = if (unmatched.size == includes.size) "targetClasses matched no class" else SOME_UNMATCHED
    onWarning("$header:\n$lines\n$STAR_HINT")
}

// The packages sharing the longest prefix with the pattern's text before its first wildcard; none if nothing is shared.
private fun nearest(
    glob: Glob,
    packages: Collection<String>,
): String {
    val prefix = glob.pattern.takeWhile { it != '*' && it != '?' }
    val best = packages.groupBy { "$it.".commonPrefixWith(prefix).length }.maxByOrNull { it.key }
    val nearest = best?.takeIf { it.key > 0 }?.value ?: return ""
    return "; nearest packages: " + nearest.take(MAX_NEAREST).joinToString()
}

// Not an error: a module of generated or constant-only classes is legitimate, but a silent exit 0 reads as a bug.
// Under [since] the scope's targets are only the changed ones of the matched classes.
internal fun noMutants(
    scope: Scope,
    since: String?,
    targeted: Boolean,
): String {
    val subject = if (targeted) "targetClasses matched" else "The module has"
    val matched = scope.targets.size + scope.notChanged
    val none = since?.let { "none of the ${scope.targets.size} changed since $it" } ?: "none"
    return "$subject $matched classes, but $none produced a mutant: they are generated classes (lambda adapters, " +
        "serializers), excluded, suppressed or have no mutable code; the report lists them as unmutated" +
        if (scope.ignored.isEmpty()) {
            ""
        } else {
            " (${scope.ignored.size} sites are ignored by comments, the exclusion file or @Generated)"
        }
}
