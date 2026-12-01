package com.github.rodrigotimoteo.mutkt.application

/**
 * Gradle's test filter: [includes] and [excludes] match a test class's binary name or `Class.method`, `*` matching any
 * characters, dots included; a pattern starting with an upper-case letter matches the class name without its package.
 * Empty [includes] means every test; [excludes] always win.
 */
public data class TestNameFilter(
    val includes: List<String> = emptyList(),
    val excludes: List<String> = emptyList(),
) {
    init {
        require((includes + excludes).none(String::isBlank)) { "Test filter patterns must not be blank: $this" }
    }

    private val included = includes.map(::TestPattern)
    private val excluded = excludes.map(::TestPattern)

    /** False when an exclude pattern names [className] or no include pattern can match it or one of its methods. */
    public fun mayIncludeClass(className: String): Boolean =
        (included.isEmpty() || included.any { it.mayMatch(className) }) && excluded.none { it.matches(className) }

    /** True when the test [methodName] (null for a test without one) of [className], inside [enclosing], runs. */
    public fun acceptsTest(
        className: String,
        methodName: String?,
        enclosing: List<String> = emptyList(),
    ): Boolean {
        // As in Gradle, a pattern on an enclosing class, with or without the method, covers a nested class's tests.
        fun TestPattern.hits() = (listOf(className) + enclosing).any { matches(it, methodName) || matches(it) }
        return (included.isEmpty() || included.any { it.hits() }) && excluded.none { it.hits() }
    }
}

private class TestPattern(
    source: String,
) {
    private val simpleName = source.first().isUpperCase()
    private val literals = source.split('*')
    private val regex = Regex(literals.joinToString(".*") { if (it.isEmpty()) "" else Regex.escape(it) })

    fun matches(
        className: String,
        methodName: String? = null,
    ): Boolean = regex.matches(target(className) + methodName?.let { ".$it" }.orEmpty())

    // Whether some `.method` or `$Nested` can complete the match for the class or one enclosing it: past the first
    // star, the rest can follow. A nested class is selected through its enclosing class, and the other way round.
    fun mayMatch(className: String): Boolean =
        generateSequence(className) { name -> name.substringBeforeLast('$', "").ifEmpty { null } }.any { name ->
            matches(name) || listOf(".", "$").any { viable(target(name) + it) }
        }

    private fun viable(prefix: String): Boolean {
        val head = literals.first()
        return head.startsWith(prefix) || (literals.size > 1 && prefix.startsWith(head))
    }

    private fun target(className: String) = if (simpleName) className.substringAfterLast('.') else className
}
