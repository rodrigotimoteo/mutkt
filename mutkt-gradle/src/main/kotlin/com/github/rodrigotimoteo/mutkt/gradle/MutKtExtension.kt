package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.Action
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Nested

private val KOTLIN_OPERATORS =
    setOf(
        "negate-conditionals",
        "arithmetic",
        "conditionals-boundary",
        "null-returns",
        "return-vals",
        "empty-returns",
        "true-returns",
        "false-returns",
        "sealed-when",
        "null-safety",
        "data-class-copy",
        "when-switch",
        "stdlib-swap",
    )

/** The `mutkt { }` DSL. Defaults are documented in docs/dsl.md. */
public abstract class MutKtExtension {
    /** Class globs to mutate; empty means all. */
    public abstract val targetClasses: ListProperty<String>

    /**
     * Class globs never mutated. It starts with `<generated>` (classes compiled from `build/generated` sources) and,
     * on Android, the generated classes' globs (R, Hilt, bindings...).
     */
    public abstract val excludedClasses: ListProperty<String>

    /** Method names or `pkg.Class#method` entries to skip. */
    public abstract val excludedMethods: ListProperty<String>

    /** Operator ids to enable; empty means the default operators (see docs/operators.md). */
    public abstract val operators: SetProperty<String>

    /**
     * The default operators plus the Kotlin-specific opt-in operators (docs/operators.md), to add with
     * `operators.addAll(kotlinOperators)`. A non-empty `operators` runs exactly its ids, so the defaults are in it.
     */
    public val kotlinOperators: Set<String> get() = KOTLIN_OPERATORS

    /**
     * Loggers whose calls only log, added to the defaults (slf4j, android.util.Log, Timber, kotlin-logging,
     * java.util.logging): `pkg.Class` for every method or `pkg.Class#method`. Sites that only serve logging are
     * skipped.
     */
    public abstract val logFunctions: SetProperty<String>

    /** Parallel test runs; unset means the available processors, resolved at run time. */
    public abstract val threads: Property<Int>

    /** Per-mutant deadline in milliseconds; unset, 60000 as a floor that grows with the tests. */
    public abstract val timeoutMs: Property<Long>

    /** Cap on mutants per class; unset means unlimited. */
    public abstract val maxMutantsPerClass: Property<Int>

    /**
     * Share of the mutants to run in percent (1..100): a fixed pseudo-random subset chosen from the mutant ids, so the
     * same code gives the same sample. Unset means all.
     */
    public abstract val samplePercent: Property<Int>

    /**
     * Minutes after the first mutant starts when no new mutant is started; the ones running finish and the rest are
     * reported as not evaluated. Mutants start class by class in turn. Unset means no limit.
     */
    public abstract val timeBudgetMinutes: Property<Int>

    /** Minimum mutation score in percent (0..100); the build fails below it. Unset means no gate. */
    public abstract val failBelowScore: Property<Int>

    /**
     * JUnit Platform engine ids to run (`junit-jupiter`, `junit-vintage`, `kotest`...); unset means every engine the
     * test runtime classpath registers except `junit-platform-suite` (`junit-vintage` on Android with JUnit 4 and no
     * engine). MutKt supplies a selected vintage engine when the classpath has none.
     */
    public abstract val engines: SetProperty<String>

    /** Only run tests matching one of these JUnit tag expressions; empty means all. */
    public abstract val includeTags: SetProperty<String>

    /** Skip tests matching one of these JUnit tag expressions. */
    public abstract val excludeTags: SetProperty<String>

    /** Test class globs to run, within what the `test` task's filter selects; empty means all. */
    public abstract val includeTests: ListProperty<String>

    /** Test class globs never run. */
    public abstract val excludeTests: ListProperty<String>

    /** Fails the build on survivors that the committed survivor baseline does not accept (`mutktUpdateBaseline`). */
    public abstract val failOnNewSurvivors: Property<Boolean>

    /**
     * Git ref (`origin/master`): only classes whose source file changed since it, plus uncommitted changes, are
     * mutated. Unset, the `mutkt.since` Gradle property; unset too, all classes.
     */
    public abstract val since: Property<String>

    /**
     * What [since] selects: `lines` (the default) only the mutants on lines that changed, `classes` every mutant of a
     * class whose source file changed. Setting it without [since] fails.
     */
    public abstract val sinceScope: Property<String>

    /**
     * What [since] is selected by: `changes` (the default) the changed sources, `tests` the mutants the changed test
     * classes cover, `both` either. `tests` and `both` probe every mutant and run the baseline first. Setting it
     * without [since] fails.
     */
    public abstract val sinceMode: Property<String>

    /** Where the results are kept between runs, so mutants whose code and tests did not change are not run again. */
    public abstract val historyFile: RegularFileProperty

    /** The Test task of this project whose JVM settings, classpath and test classes the mutants' test runs use. */
    public abstract val testTask: Property<String>

    /** Android only: the variant whose unit tests run against the mutants; unset means the only debug variant. */
    public abstract val variant: Property<String>

    /** Kotlin Multiplatform only: the JVM target whose classes are mutated; unset means the only JVM target. */
    public abstract val target: Property<String>

    /** The `reports { }` block. */
    @get:Nested
    public abstract val reports: ReportsSpec

    /** Configures [reports]. */
    public fun reports(action: Action<ReportsSpec>) {
        action.execute(reports)
    }
}
