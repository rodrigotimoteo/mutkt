package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.asm.filters.isInlineFunctionOriginal
import org.objectweb.asm.tree.ClassNode
import java.util.concurrent.ConcurrentHashMap

/**
 * Finds the local and anonymous classes (objects, lambdas) declared in a user-defined inline function, directly or
 * inside another such class: their `EnclosingMethod` is an inline function's own method ([isInlineFunctionOriginal])
 * of the outer class, looked up in [hierarchy]. kotlinc copies such a class into callers (`Caller$f$$inlined$g$1`)
 * whenever it captures a lambda it inlines or a reified type, and always for callers in another module (tests
 * included), so the template runs only where the inline function's own body would. Needs the outer class's debug
 * info. One instance per run: each outer class is parsed once. Thread-safe.
 */
internal class InlineTemplates(
    private val hierarchy: Hierarchy,
    private val projectClasses: Set<String> = emptySet(),
) {
    private class Enclosing(
        val inlineMethods: Set<String>,
        val isTemplate: Boolean,
    )

    private val enclosings = ConcurrentHashMap<String, Enclosing>()

    companion object {
        /** The templates of a run over [classes], the analysed ones: discovery, application and probing share them. */
        fun of(
            hierarchy: Hierarchy,
            classes: List<ClassFile>,
        ) = InlineTemplates(hierarchy, classes.mapTo(HashSet()) { it.name.replace('.', '/') })
    }

    /** True when [internalName] is one of the analysed classes, so an inline function it holds is the project's. */
    fun isProjectClass(internalName: String): Boolean = internalName in projectClasses

    /** True when [node] is declared in an inline function or in a class that is. */
    fun isTemplate(node: ClassNode): Boolean = isTemplate(node, listOf(node.name))

    // [path] is the chain of classes from the first one to [node], to stop at input that declares a class in itself.
    private fun isTemplate(
        node: ClassNode,
        path: List<String>,
    ): Boolean {
        val outerName = node.outerClass ?: return false
        check(outerName !in path) { "Classes are declared in each other: ${(path + outerName).joinToString()}" }
        val outer = enclosing(outerName, path + outerName)
        return outer != null &&
            (node.outerMethod?.let { it + node.outerMethodDesc } in outer.inlineMethods || outer.isTemplate)
    }

    // No computeIfAbsent: deciding a class recurses into its outer class, which the map forbids while it computes.
    private fun enclosing(
        name: String,
        path: List<String>,
    ): Enclosing? =
        enclosings[name] ?: hierarchy(name)?.let(::parse)?.let { node ->
            val inline = node.methods.filter(::isInlineFunctionOriginal).mapTo(HashSet()) { it.name + it.desc }
            Enclosing(inline, isTemplate(node, path)).also { enclosings.putIfAbsent(name, it) }
        }
}
