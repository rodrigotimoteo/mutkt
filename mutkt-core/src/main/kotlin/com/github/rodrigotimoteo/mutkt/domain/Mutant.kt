package com.github.rodrigotimoteo.mutkt.domain

/**
 * The site of a project inline function that a mutant changes a copy of: [function] of class [owner], at [line] of
 * [sourceFile]; [index] tells apart the sites of an operator that read alike on that line. Mutants of one operator
 * with equal values here and equal descriptions are copies of one site.
 */
public data class InlinedSite(
    val owner: String,
    val function: String,
    val sourceFile: String,
    val line: Int,
    val index: Int,
)

/**
 * One mutation of a method; carries no bytecode. [line] is null when the class has no debug info or the line maps to
 * no project file; [sourceFile] is the file name (no directory) the line is in, usually the class's `SourceFile`,
 * null when unknown. [inlined] is set when the method holds a copy of a project inline function and the mutant
 * changes that copy.
 */
public data class Mutant(
    val id: MutantId,
    val operator: OperatorId,
    val className: String,
    val methodName: String,
    val methodDescriptor: String,
    val line: Int?,
    val description: String,
    val sourceFile: String? = null,
    val inlined: InlinedSite? = null,
) {
    init {
        require(
            id.operator == operator &&
                id.className == className &&
                id.methodName == methodName &&
                id.methodDescriptor == methodDescriptor,
        ) {
            "Mutant fields must match its id $id"
        }
    }
}
