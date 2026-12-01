package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.TestNameFilter
import org.junit.platform.engine.Filter
import org.junit.platform.engine.FilterResult
import org.junit.platform.engine.TestDescriptor
import org.junit.platform.engine.support.descriptor.ClassSource
import org.junit.platform.engine.support.descriptor.MethodSource
import org.junit.platform.launcher.EngineFilter.includeEngines
import org.junit.platform.launcher.PostDiscoveryFilter
import org.junit.platform.launcher.TagFilter

/** The discovery filters of every run: [engines], the tag expressions and the method patterns of [names]. */
internal fun discoveryFilters(
    engines: List<String>,
    includeTags: List<String>,
    excludeTags: List<String>,
    names: TestNameFilter,
): List<Filter<*>> =
    listOf(includeEngines(engines)) +
        listOfNotNull(
            includeTags.takeIf { it.isNotEmpty() }?.let(TagFilter::includeTags),
            excludeTags.takeIf { it.isNotEmpty() }?.let(TagFilter::excludeTags),
            names.takeIf { it.includes.isNotEmpty() || it.excludes.isNotEmpty() }?.let(::TestNamePostDiscoveryFilter),
        )

// The launcher asks only about descriptors without children, so this decides each discovered test (a method, a
// parameterized or factory method, or a test without a method source) the way Gradle's own filter does.
private class TestNamePostDiscoveryFilter(
    private val names: TestNameFilter,
) : PostDiscoveryFilter {
    override fun apply(descriptor: TestDescriptor): FilterResult {
        val classes =
            generateSequence(descriptor) { it.parent.orElse(null) }
                .mapNotNull { (it.source.orElse(null) as? ClassSource)?.className }
                .toList()
        val method = descriptor.source.orElse(null) as? MethodSource
        val className = method?.className ?: classes.firstOrNull() ?: return FilterResult.included("no class")
        return FilterResult.includedIf(names.acceptsTest(className, method?.methodName, classes - className))
    }
}
