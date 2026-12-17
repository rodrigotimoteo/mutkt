package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.SiteFilter
import com.github.rodrigotimoteo.mutkt.asm.lineOf
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.FrameNode
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.MethodNode

/**
 * The body of an @InlineOnly standard library function copied into a caller: kotlinc gives it the caller's line
 * numbers and neither an SMAP range nor a `$i$f$` marker, so it is told apart by the exact bytecode it compiles to
 * and by what no hand-written code leaves: the receiver stored in a local before the body reads it, and the line
 * number kotlinc repeats after an inlined expression. A project inline function's copy has its own SMAP line, so
 * that repeat is on another line and the copy keeps its sites. The calls it adds that no source can name
 * (`Result.constructor-impl`, `createFailure`) go with it. Shapes: [emptinessTests] (`isEmpty`, `isNotEmpty`,
 * `isNullOrEmpty`, `isNullOrBlank`), [resultTests] (`getOrNull`, `getOrElse` of a `Result`), [lambdaTails]
 * (`takeIf`, `takeUnless`, `ifEmpty`, `ifBlank`, `getOrElse` of a list), [charRangeChecks] (`Char(Int)`) and
 * [modBodies] (`mod` of a number).
 */
internal object InlineOnlyIdioms : SiteFilter {
    override val rule = "inlined bodies"

    override fun noise(
        className: String,
        method: MethodNode,
    ): Set<AbstractInsnNode> =
        (
            emptinessTests(method) + resultTests(method) + lambdaTails(method) + charRangeChecks(method) +
                modBodies(method) + hiddenCalls(method)
        ).toSet()
}

private val EMPTINESS_TESTS =
    listOf(
        "java/lang/CharSequence" to "length",
        "java/util/Collection" to "isEmpty",
        "java/util/Map" to "isEmpty",
        "kotlin/text/StringsKt" to "isBlank",
    )

/** True for the call that tests a string, collection or map for emptiness. */
internal fun isEmptinessTest(insn: AbstractInsnNode) = EMPTINESS_TESTS.any { (owner, name) -> insn.isCall(owner, name) }

private const val DIAMOND_SIZE = 4

private val BRANCHES = setOf(Opcodes.IFLE, Opcodes.IFGT, Opcodes.IFEQ, Opcodes.IFNE)

/**
 * `length() > 0`, `isEmpty()`, `isBlank()` and their negations, as a boolean value: `test; Jcc L2; ICONST; GOTO L3; L2:
 * ICONST; L3:` followed by the line number of the test again, which a hand-written comparison does not get. The
 * null guard of `isNullOrEmpty` and `isNullOrBlank` (`IFNULL` to the first constant) goes too.
 */
internal fun emptinessTests(method: MethodNode): List<AbstractInsnNode> =
    lambdaResults(method).let { ends ->
        method.instructions.filter(::isEmptinessTest).flatMap { materialisedTest(it, ends) }
    }

// What follows each lambda's last instruction: a comparison the user wrote as the lambda's value ends there, with
// the same repeated line number.
private fun lambdaResults(method: MethodNode) =
    method.localVariables
        .orEmpty()
        .filter {
            it.name.startsWith(LAMBDA_MARKER)
        }.mapNotNullTo(HashSet()) { realAfter(it.end) }

private fun materialisedTest(
    test: AbstractInsnNode,
    lambdaEnds: Set<AbstractInsnNode>,
): List<AbstractInsnNode> {
    val next = reals(test, DIAMOND_SIZE) ?: return emptyList()
    val (jump, yes, goto) = next
    val no = next.last()
    val isDiamond =
        jump is JumpInsnNode &&
            jump.opcode in BRANCHES &&
            realAfter(jump.label) === no &&
            yes.opcode in Opcodes.ICONST_0..Opcodes.ICONST_1 &&
            no.opcode in Opcodes.ICONST_0..Opcodes.ICONST_1 &&
            goto is JumpInsnNode &&
            goto.opcode == Opcodes.GOTO &&
            realAfter(goto.label) !in lambdaEnds &&
            repeatsLine(goto.label, lineOf(test))
    return if (isDiamond) listOf(test, jump, yes, goto, no) + nullGuard(test, yes) else emptyList()
}

private fun repeatsLine(
    join: LabelNode,
    line: Int?,
): Boolean {
    val after =
        generateSequence<AbstractInsnNode>(join.next) { it.next }.firstOrNull {
            it !is LabelNode &&
                it !is FrameNode
        }
    return line != null && after is LineNumberNode && after.line == line
}

private fun nullGuard(
    test: AbstractInsnNode,
    yes: AbstractInsnNode,
): List<AbstractInsnNode> {
    val load = realBefore(test)?.takeIf { it.opcode == Opcodes.ALOAD }
    val guard = load?.let { realBefore(it) } as? JumpInsnNode
    return listOfNotNull(guard?.takeIf { it.opcode == Opcodes.IFNULL && realAfter(it.label) === yes })
}
