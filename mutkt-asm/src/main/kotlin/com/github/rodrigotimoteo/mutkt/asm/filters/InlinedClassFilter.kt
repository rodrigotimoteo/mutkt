package com.github.rodrigotimoteo.mutkt.asm.filters

import com.github.rodrigotimoteo.mutkt.asm.SiteFilter
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.MethodNode

private const val INLINED = "\$\$inlined\$"

/**
 * A class kotlinc regenerates in the caller for an inline function's object (`Caller$f$$inlined$g$1`). Only the
 * lambda bodies the caller passed to `g` (markers `$i$a$-g-...`) are user code there; a lambda the object itself
 * declares is part of the copy. Without debug info the lambdas cannot be told from the copy, so nothing is noise.
 */
internal object InlinedClassFilter : SiteFilter {
    override fun noise(
        className: String,
        method: MethodNode,
    ): Set<AbstractInsnNode> {
        if (INLINED !in className || method.localVariables.isNullOrEmpty()) return emptySet()
        val passed = "$LAMBDA_MARKER-${className.substringAfterLast(INLINED).substringBefore('$')}-"
        val inPassed =
            method.localVariables
                .filter { it.name.startsWith(passed) }
                .flatMapTo(HashSet()) { marker ->
                    generateSequence<AbstractInsnNode>(marker.start) { it.next }.takeWhile { it !== marker.end }
                }
        val markers = innermostMarkers(method)
        return method.instructions
            .filterNot { it in inPassed && markers[it]?.startsWith(LAMBDA_MARKER) == true }
            .toSet()
    }
}
