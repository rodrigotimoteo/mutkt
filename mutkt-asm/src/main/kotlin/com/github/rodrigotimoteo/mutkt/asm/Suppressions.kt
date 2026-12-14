package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.annotations.SuppressMutations
import com.github.rodrigotimoteo.mutkt.domain.InlinedSite
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.objectweb.asm.ClassReader
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AnnotationNode
import org.objectweb.asm.tree.ClassNode

// Matched by descriptor: the analysed classes are only read, never loaded against this annotation class.
private val ANNOTATION = Type.getDescriptor(SuppressMutations::class.java)

// Kotlin names the body of a lambda in function f "f$lambda$N". A lambda nested in it is "f$lambda$N$M" from
// Kotlin 2.2 compilers (one more "$K" per level) and "f$lambda$N$lambda$M" from older ones.
private val LAMBDA = Regex("""(.+)[$]lambda[$]\d+""")
private val NESTED_LAMBDA = Regex("""(.+[$]lambda[$]\d+(?:[$]\d+)*)[$]\d+""")

/** Operators switched off for a piece of code: every operator, or the listed ids; [error] names unknown ones. */
private data class Suppression(
    val all: Boolean = false,
    val operators: Set<String> = emptySet(),
    val error: String? = null,
) {
    operator fun plus(other: Suppression) =
        Suppression(all || other.all, operators + other.operators, error ?: other.error)
}

/**
 * The `@SuppressMutations` rules read from every class in [classes], so a target keeps the rules of enclosing
 * code that is not itself a target. Only the [targets] (internal names) and the code enclosing them are validated
 * against [valid]: an unknown operator name in an excluded class is ignored.
 * A method is covered by its class, its own annotation, the annotation of the function whose lambda body it is,
 * and, for classes nested in or declared inside another class (or one of its methods), by that enclosing code.
 * A method's own annotation matches by name and descriptor; a lambda only knows its owner's name, so it
 * inherits from every overload with that name.
 */
internal class Suppressions(
    classes: List<ByteArray>,
    targets: Set<String>,
    private val valid: List<OperatorId>,
) {
    private val nodes: Map<String, ClassNode> =
        classes
            .map { bytes -> ClassNode().also { ClassReader(bytes).accept(it, ClassReader.SKIP_CODE) } }
            .associateBy { it.name }

    init {
        nodes.values.filter { it.name in targets }.forEach { node ->
            val rules = node.methods.map { forMethod(node.name, it.name, it.desc) }
            val error = rules.fold(forClass(node.name), Suppression::plus).error
            require(error == null) { error.orEmpty() }
        }
    }

    /**
     * True when [operator] must not mutate the method [method][descriptor] of class [className] (internal name); a
     * null [descriptor] stands for every method of that name.
     */
    fun covers(
        className: String,
        method: String,
        descriptor: String?,
        operator: OperatorId,
    ): Boolean {
        val rule = forClass(className) + forMethod(className, method, descriptor)
        return rule.all || operator.value in rule.operators
    }

    // A copy does not say which overload it is from, so a suppression on any of that name reaches it.
    fun covers(
        copy: InlinedSite,
        operator: OperatorId,
    ): Boolean = covers(copy.owner.replace('.', '/'), copy.function, null, operator)

    private fun forClass(name: String): Suppression {
        val node = nodes[name] ?: return Suppression()
        return read(node.visibleAnnotations, name) + enclosing(node)
    }

    private fun enclosing(node: ClassNode): Suppression {
        val outer = node.innerClasses.firstOrNull { it.name == node.name }?.outerName ?: node.outerClass
        return if (outer == null) {
            Suppression()
        } else {
            forClass(outer) + (node.outerMethod?.let { forMethod(outer, it, node.outerMethodDesc) } ?: Suppression())
        }
    }

    private fun forMethod(
        className: String,
        name: String,
        descriptor: String?,
    ): Suppression {
        val node = nodes[className] ?: return Suppression()
        val own =
            node.methods
                .filter { it.name == name && (descriptor == null || it.desc == descriptor) }
                .fold(Suppression()) { acc, m -> acc + read(m.visibleAnnotations, "$className.$name") }
        val owner = (NESTED_LAMBDA.matchEntire(name) ?: LAMBDA.matchEntire(name))?.groupValues?.get(1)
        return if (owner == null) own else own + forMethod(className, owner, null)
    }

    private fun read(
        annotations: List<AnnotationNode>?,
        where: String,
    ): Suppression {
        val annotation = annotations?.firstOrNull { it.desc == ANNOTATION } ?: return Suppression()
        val names =
            annotation.values
                .orEmpty()
                .chunked(2)
                .firstOrNull { it[0] == "operators" }
                ?.get(1)
        val ids = (names as? List<*>).orEmpty().map { it as String }
        val unknown = ids.filter { name -> valid.none { it.value == name } }
        val error =
            unknown.takeIf { it.isNotEmpty() }?.let {
                "Unknown operator ${it.joinToString { name -> "'$name'" }} in @SuppressMutations on $where; " +
                    "valid operators: ${valid.joinToString { id -> id.value }}"
            }
        return Suppression(all = ids.isEmpty(), operators = ids.toSet(), error = error)
    }
}
