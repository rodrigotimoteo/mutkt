package com.github.rodrigotimoteo.mutkt.application.port

/** Finds source text for reports. */
public interface SourceLookup {
    /**
     * The text of [line] (1-based) in [sourceFile], the compiled `SourceFile` name of [className], or null when
     * unavailable. Never guesses a file from the class name.
     */
    public fun lineText(
        className: String,
        sourceFile: String?,
        line: Int,
    ): String?

    /** The whole file [lineText] reads, lines joined with `\n`, or null when unavailable. */
    public fun sourceText(
        className: String,
        sourceFile: String?,
    ): String?

    /** The path of the [lineText] file under its source root, with `/`, or null when unavailable or not unique. */
    public fun relativePath(
        className: String,
        sourceFile: String?,
    ): String?
}
