package com.github.rodrigotimoteo.mutkt.application.port

import com.github.rodrigotimoteo.mutkt.domain.MutantId

/**
 * The classes that got probes (replacing the originals of the same name); [probes] locates each mapped mutant's.
 * [unprobed] names the classes given that could not be probed, so no test's reach shows them; the result history
 * treats them as reached by every test. [runOnce] names the mapped mutants whose site runs at most once per JVM (the
 * body of a `lazy` a class initialiser creates): a hit there tells only that the baseline ran the site, not which
 * tests depend on it.
 */
public class Instrumented(
    public val classes: List<ClassFile>,
    public val probes: Map<MutantId, Probe>,
    public val unprobed: Set<String> = emptySet(),
    public val runOnce: Set<MutantId> = emptySet(),
)

/** Slot [index] of the probe array of class [className] (binary name). */
public data class Probe(
    val className: String,
    val index: Int,
)
