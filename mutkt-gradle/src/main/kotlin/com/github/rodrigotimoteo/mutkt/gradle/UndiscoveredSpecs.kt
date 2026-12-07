package com.github.rodrigotimoteo.mutkt.gradle

private const val SHOWN = 3

/** Fails like the Test task when its filter matches no test class; warns about test classes no selected engine runs. */
internal fun MutKtTask.checkTestSelection(
    shapes: TestClassShapes,
    leftOut: Set<String>,
) {
    checkTestFilterMatches(shapes, leftOut)
    val selected = selectedEngines()
    undiscoveredSpecsWarning(shapes, selected, leftOut)?.let(logger::warn)
    jupiterWithoutEngineWarning(shapes, selected, leftOut)?.let(logger::warn)
}

/**
 * One line naming the test classes that no engine in [selected] discovers (Kotest, Spek or Spock specs, JUnit 4
 * tests), outside the classes the globs and [leftOut] already exclude; null when there are none. Their mutants
 * would score NO_COVERAGE without any hint.
 */
internal fun MutKtTask.undiscoveredSpecsWarning(
    shapes: TestClassShapes,
    selected: List<String>,
    leftOut: Set<String>,
): String? {
    val missed =
        selectedTestClasses(shapes.runnable, leftOut)
            .mapNotNull { name -> shapes.specEngines[name]?.takeIf { it !in selected }?.let { it to name } }
            .groupBy({ it.first }, { it.second })
            .toSortedMap()
    if (missed.isEmpty()) return null
    val skipped =
        missed.entries.joinToString("; ") { (engine, classes) ->
            val shown = classes.sorted().take(SHOWN).joinToString()
            "${classes.size} $engine classes ($shown${if (classes.size > SHOWN) ", ..." else ""})"
        }
    // Unset `engines` takes only the registered ones, so the line to set names every engine needed.
    val wanted = (selected + missed.keys).sorted().joinToString { "\"$it\"" }
    return "MutKt runs no test of $skipped because engines selects ${selected.sorted().joinToString()}: set " +
        "engines = setOf($wanted), with each engine on the test runtime classpath (MutKt can supply junit-vintage)"
}
