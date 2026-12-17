package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.MutantGenerator
import com.github.rodrigotimoteo.mutkt.asm.filters.LogOnlyFilter
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import org.objectweb.asm.ClassTooLargeException
import org.objectweb.asm.LimitExceededException
import org.objectweb.asm.MethodTooLargeException

private class Planned(
    val mutant: Mutant,
    val operator: Operator,
    val found: Found,
    val original: ByteArray,
)

private class Plan(
    val byId: Map<MutantId, Planned>,
    val hierarchy: Hierarchy,
    val templates: InlineTemplates,
    // By target class name.
    val skips: Map<String, SkippedSites>,
    val skippedClasses: List<String>,
)

/**
 * ASM [MutantGenerator]. [classpath] returns class bytes by internal name (`a/b/Foo`) for types outside the
 * analysed classes (dependencies); the analysed classes and the JDK are resolved without it. It must be
 * thread-safe: [materialize] may run concurrently.
 *
 * Suppression names are validated against the full catalog, not the enabled subset.
 *
 * Sites that only serve logging are dropped (see [LogOnlyFilter]); [logFunctions] adds to the default list of loggers.
 * [skippedIn] counts the sites the noise filters and skip rules dropped, by rule.
 *
 * [discover] applies every site eagerly (it drops mutants that change nothing), so a broken operator fails the run
 * before any test executes. A class whose frames need a type that neither [classpath] nor
 * the JDK running the generator knows, more computation than ASM allows a method, or a shape ASM itself cannot read
 * yields no mutants; [onSkip] receives one message naming the class and the reason (with the top stack frame for
 * an exception ASM threw), and [skippedClasses] lists them. When every target is skipped [discover] fails.
 * A mutant that would exceed a class file size limit is left out, with one message to [onSkip].
 */
public class AsmMutantGenerator internal constructor(
    private val operators: List<Operator>,
    private val onSkip: (String) -> Unit,
    private val logFunctions: LogFunctions = LogFunctions(),
    private val classpath: (String) -> ByteArray?,
) : MutantGenerator {
    public constructor(onSkip: (String) -> Unit, classpath: (String) -> ByteArray?) :
        this(Operators.defaults, onSkip, classpath = classpath)

    /** Enables only these operator ids (empty means the defaults); an unknown id fails with the valid ones. */
    public constructor(operatorIds: Set<String>, onSkip: (String) -> Unit, classpath: (String) -> ByteArray?) :
        this(Operators.byId(operatorIds), onSkip, classpath = classpath)

    /** Like the above, with [logFunctions] added to the loggers: each entry is `pkg.Class` or `pkg.Class#method`. */
    public constructor(
        operatorIds: Set<String>,
        onSkip: (String) -> Unit,
        logFunctions: Collection<String>,
        classpath: (String) -> ByteArray?,
    ) : this(Operators.byId(operatorIds), onSkip, LogFunctions(logFunctions), classpath)

    @Volatile
    private var plan: Plan? = null

    /** The classes [discover] skipped, by name; valid after [discover]. */
    public val skippedClasses: List<String> get() = plan?.skippedClasses.orEmpty()

    override fun discover(
        classes: List<ClassFile>,
        targets: List<ClassFile>,
    ): List<Mutant> {
        val hierarchy = hierarchyOf(classes.associate { it.name to it.bytes }, classpath)
        val templates = InlineTemplates.of(hierarchy, classes)
        val suppressions =
            Suppressions(
                classes.map { it.bytes },
                targets.mapTo(mutableSetOf()) { it.name.replace('.', '/') },
                Operators.all.map { it.id },
            )
        val logs = LogOnlyFilter(logFunctions)
        val skips = targets.associate { it.name to SkippedSites() }
        val results =
            targets.sortedBy { it.name }.map {
                it.name to plannedOrSkipped(it, hierarchy, templates, suppressions, logs, skips.getValue(it.name))
            }
        val skippedClasses = results.filter { it.second == null }.map { it.first }
        check(targets.isEmpty() || skippedClasses.size < targets.size) {
            "Every target class was skipped, so there is nothing to mutate; the warnings above give the reason for each"
        }
        val planned = results.flatMap { it.second.orEmpty() }
        val byId = planned.associateBy { it.mutant.id }
        require(byId.size == planned.size) {
            "Duplicate mutant ids (duplicate class names or operator ids): " +
                planned.groupBy { it.mutant.id }.filterValues { it.size > 1 }.keys
        }
        plan = Plan(byId, hierarchy, templates, skips, skippedClasses)
        return planned.map { it.mutant }
    }

    override fun materialize(mutant: Mutant): ByteArray {
        val current = checkNotNull(plan) { "discover must run before materialize" }
        val planned = requireNotNull(current.byId[mutant.id]) { "Unknown mutant ${mutant.id}" }
        return mutate(planned.original, planned.operator, planned.found, current.hierarchy, current.templates)
    }

    override val knownOperators: Set<String> get() = Operators.all.mapTo(HashSet()) { it.id.value }

    override val enabledOperators: Set<String> get() = operators.mapTo(HashSet()) { it.id.value }

    override fun skippedIn(classNames: Set<String>): Map<String, Int> {
        val total = SkippedSites()
        plan
            ?.skips
            ?.filterKeys(classNames::contains)
            ?.values
            ?.forEach(total::addAll)
        return total.byRule()
    }

    // A copy kotlinc regenerated for an inline function names the library's file, or none, so it has no place in the
    // project's files; its mutants are attributed by the SMAP and a template has none.
    override fun sourceFile(target: ClassFile): String? {
        val current = checkNotNull(plan) { "discover must run before sourceFile" }
        val node = parse(target.bytes)
        return if ("\$\$inlined\$" in node.name || current.templates.isTemplate(node)) {
            null
        } else {
            SourceMap(node).position(null)?.file
        }
    }

    // Frames are recomputed for the whole class, so one type missing from the hierarchy (on no classpath given, or
    // a JDK type newer than this JVM), one method past ASM's budget or a shape ASM cannot read rules out every mutant
    // of it; the rest of the run goes on. A failure of another kind is skipped only when the plain rewrite of the
    // unmutated class fails too; otherwise MutKt code (a corrupt SMAP, a broken operator) caused it and the run ends.
    @Suppress("LongParameterList", "TooGenericExceptionCaught")
    private fun plannedOrSkipped(
        target: ClassFile,
        hierarchy: Hierarchy,
        templates: InlineTemplates,
        suppressions: Suppressions,
        logs: LogOnlyFilter,
        skips: SkippedSites,
    ): List<Planned>? =
        try {
            plannedFor(target.bytes, hierarchy, templates, suppressions, logs, skips)
        } catch (e: UnresolvedTypeException) {
            skipped(target, e.message)
        } catch (e: LimitExceededException) {
            skipped(target, e.message)
        } catch (e: IndexOutOfBoundsException) {
            skipped(target, unreadable(e, target.bytes, hierarchy))
        } catch (e: IllegalArgumentException) {
            skipped(target, unreadable(e, target.bytes, hierarchy))
        }

    private fun skipped(
        target: ClassFile,
        reason: String?,
    ): List<Planned>? {
        onSkip("Skipped ${target.name}: $reason")
        return null
    }

    // The top frame of the plain rewrite's failure tells where ASM gave up.
    private fun unreadable(
        cause: RuntimeException,
        bytes: ByteArray,
        hierarchy: Hierarchy,
    ): String {
        val plain = runCatching { rewritten(bytes, hierarchy) }.exceptionOrNull() ?: throw cause
        // A JIT-compiled, repeatedly failing site can throw without a stack trace (-XX:+OmitStackTraceInFastThrow).
        val frame = plain.stackTrace.firstOrNull()?.let { "at $it" } ?: "no stack trace: the JVM omitted it"
        return "${plain.javaClass.simpleName}: ${plain.message} ($frame)"
    }

    private fun rewritten(
        bytes: ByteArray,
        hierarchy: Hierarchy,
    ) = HierarchyClassWriter(hierarchy).also { parse(bytes).accept(it) }.toByteArray()

    // A mutant whose class equals the plain rewrite of the original changed nothing (equal-bytes operators
    // are dropped); comparing with the raw input would never match because the rewrite recomputes frames.
    @Suppress("LongParameterList")
    private fun plannedFor(
        bytes: ByteArray,
        hierarchy: Hierarchy,
        templates: InlineTemplates,
        suppressions: Suppressions,
        logs: LogOnlyFilter,
        skips: SkippedSites,
    ): List<Planned> {
        val unchanged by lazy { rewritten(bytes, hierarchy) }
        return operators.flatMap { op ->
            discover(bytes, op, suppressions, hierarchy, templates, logs, skips)
                .filter {
                    unlessTooLarge(it, op) {
                        !mutate(bytes, op, it, hierarchy, templates).contentEquals(unchanged)
                    }
                }.map { Planned(mutantOf(op, it), op, it, bytes) }
        }
    }

    // A mutation can push its method or constant pool past the class file limits; only that mutant is lost.
    private fun unlessTooLarge(
        found: Found,
        op: Operator,
        changes: () -> Boolean,
    ): Boolean {
        fun skip(e: Exception): Boolean {
            onSkip("Skipped a ${op.id.value} mutant of ${found.className.replace('/', '.')}: ${e.message}")
            return false
        }
        return try {
            changes()
        } catch (e: MethodTooLargeException) {
            skip(e)
        } catch (e: ClassTooLargeException) {
            skip(e)
        }
    }
}

private fun mutantOf(
    op: Operator,
    found: Found,
): Mutant {
    val className = found.className.replace('/', '.')
    return Mutant(
        id = MutantId(op.id, className, found.methodName, found.descriptor, found.ordinal),
        operator = op.id,
        className = className,
        methodName = found.methodName,
        methodDescriptor = found.descriptor,
        line = found.line,
        description = found.description,
        sourceFile = found.sourceFile,
        inlined = found.inlined,
    )
}
