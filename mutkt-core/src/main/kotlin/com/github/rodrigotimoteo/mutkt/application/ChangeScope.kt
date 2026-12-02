package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile

/**
 * Restricts a run to the classes whose project source file changed since the git [ref]; [changed] is told a class name
 * and its compiled `SourceFile`. A class with no project source file (an inline copy, no attribute) is out of scope.
 */
public class ChangeScope(
    public val ref: String,
    private val changed: (className: String, sourceFile: String) -> Boolean,
) {
    /** Whether the class [className], compiled from the file named [sourceFile], is in scope. */
    public fun isChanged(
        className: String,
        sourceFile: String,
    ): Boolean = changed(className, sourceFile)

    internal fun select(
        targets: List<ClassFile>,
        sourceFile: (ClassFile) -> String?,
    ): List<ClassFile> = targets.filter { target -> sourceFile(target)?.let { isChanged(target.name, it) } == true }
}
