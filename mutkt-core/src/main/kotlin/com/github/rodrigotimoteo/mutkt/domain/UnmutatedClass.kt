package com.github.rodrigotimoteo.mutkt.domain

/** An analysed class without mutants: its binary [className] and compiled `SourceFile` name, null when unknown. */
public data class UnmutatedClass(
    val className: String,
    val sourceFile: String?,
)
