package com.github.rodrigotimoteo.mutkt.application.port

import com.github.rodrigotimoteo.mutkt.domain.Mutant

/** Finds mutation sites and produces the mutated bytecode for one of them. */
public interface MutantGenerator {
    /**
     * Mutants of [targets]. [classes] is every analysable class: suppressions and type lookups read the whole set,
     * so narrowing the targets never changes what a target may be mutated by.
     */
    public fun discover(
        classes: List<ClassFile>,
        targets: List<ClassFile>,
    ): List<Mutant>

    /**
     * Bytes of the mutant's class with the mutation applied.
     * Valid only for mutants this instance returned from [discover] (one generator per run).
     */
    public fun materialize(mutant: Mutant): ByteArray

    /**
     * The project file [target] was compiled from, null when it has none or is a copy of library or inline code that
     * no file of the project holds. Valid after [discover].
     */
    public fun sourceFile(target: ClassFile): String?

    /**
     * How many sites [discover] left out of the targets named [classNames], by the name of the rule that did (a rule
     * may report several names, none with a zero count). Log-only sites (a log message or a guard around a call) are
     * under `log-only`.
     */
    public fun skippedIn(classNames: Set<String>): Map<String, Int> = emptyMap()

    /** Every operator id this generator knows, enabled or not: the ids a `// mutkt:ignore` comment may name. */
    public val knownOperators: Set<String>

    /** The operator ids this run enables. */
    public val enabledOperators: Set<String>
}
