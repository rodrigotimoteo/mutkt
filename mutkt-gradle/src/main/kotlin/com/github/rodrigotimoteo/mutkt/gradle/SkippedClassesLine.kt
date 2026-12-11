package com.github.rodrigotimoteo.mutkt.gradle

private const val NAMED = 10

internal fun skippedClassesLine(names: List<String>): String? =
    names.takeIf { it.isNotEmpty() }?.let {
        val more = it.size - NAMED
        val noun = if (it.size == 1) "class" else "classes"
        "MutKt skipped ${it.size} $noun (reason for each above): ${it.take(NAMED).joinToString()}" +
            if (more > 0) " and $more more" else ""
    }
