package com.github.rodrigotimoteo.mutkt.junit

import org.junit.platform.commons.JUnitException
import org.junit.platform.engine.DiscoverySelector
import org.junit.platform.engine.Filter
import org.junit.platform.engine.discovery.DiscoverySelectors.selectClass
import org.junit.platform.engine.discovery.DiscoverySelectors.selectUniqueId
import org.junit.platform.launcher.Launcher
import org.junit.platform.launcher.LauncherDiscoveryRequest
import org.junit.platform.launcher.TestPlan
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder.request

// Platform 1.13 and newer, so matched by name: an engine's critical issue, whose message holds the failure; no cause.
private const val DISCOVERY_ISSUE = "org.junit.platform.launcher.core.DiscoveryIssueException"

// A cause chain can loop.
internal const val MAX_DISCOVERY_CAUSES: Int = 100

// A class template's invocations are registered while it runs, so no id through one can select its test.
private const val TEMPLATE_INVOCATION = "/[class-template-invocation:"

internal fun discoveryRequest(
    selected: Selected,
    filters: List<Filter<*>>,
): LauncherDiscoveryRequest =
    requestFor(
        if (selected.methods.isEmpty()) listOf(selectClass(selected.type)) else selected.methods.map(::selectUniqueId),
        filters,
    )

@Suppress("SpreadOperator")
private fun requestFor(
    selectors: List<DiscoverySelector>,
    filters: List<Filter<*>>,
): LauncherDiscoveryRequest =
    request()
        .selectors(selectors)
        .filters(*filters.toTypedArray())
        .configurationParameter("junit.jupiter.execution.parallel.enabled", "false")
        .build()

// The unique ids an engine reported that do not select their test again: Jupiter 5.14 and newer read a "#" in a method
// name as the end of a declaring class name, and an id through a class template's invocation selects nothing.
internal fun unselectable(
    launcher: Launcher,
    ids: List<String>,
    filters: List<Filter<*>>,
    loader: ClassLoader,
): List<String> {
    fun selects(some: List<String>): Boolean =
        try {
            val plan = launcher.discover(requestFor(some.map(::selectUniqueId), filters))
            val found = plan.roots.flatMap { plan.getDescendants(it) }.mapTo(HashSet()) { it.uniqueId }
            some.all { it in found }
        } catch (_: JUnitException) {
            false
        }
    val (invoked, plain) = ids.partition { TEMPLATE_INVOCATION in it }
    return invoked +
        withContextLoader(loader) {
            // One discovery when all of them do, which is the usual case.
            if (plain.isEmpty() || selects(plain)) emptyList() else plain.filterNot { selects(listOf(it)) }
        }
}

internal fun discover(
    launcher: Launcher,
    discovery: LauncherDiscoveryRequest,
    testClass: Class<*>,
    loader: ClassLoader,
): TestPlan =
    withContextLoader(loader) {
        try {
            launcher.discover(discovery)
        } catch (e: JUnitException) {
            if (!e.isFailureOfTheTests()) throw e
            throw TestDiscoveryFailed(testClass.name, e)
        }
    }

// A launcher refusal (no engine matched the filter) has no cause: it is configuration, not the tests. A LinkageError
// is the JVM refusing code, not the tests noticing the mutant, except ExceptionInInitializerError: an initializer ran
// and threw.
private fun JUnitException.isFailureOfTheTests(): Boolean =
    (cause != null || javaClass.name == DISCOVERY_ISSUE) &&
        generateSequence<Throwable>(this) { it.cause }
            .take(MAX_DISCOVERY_CAUSES)
            .none { it is LinkageError && it !is ExceptionInInitializerError }
