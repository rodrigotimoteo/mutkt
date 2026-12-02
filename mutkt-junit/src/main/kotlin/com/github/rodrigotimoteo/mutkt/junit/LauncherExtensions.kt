package com.github.rodrigotimoteo.mutkt.junit

import org.junit.platform.launcher.LauncherDiscoveryListener
import org.junit.platform.launcher.LauncherSession
import org.junit.platform.launcher.LauncherSessionListener
import org.junit.platform.launcher.PostDiscoveryFilter
import org.junit.platform.launcher.TestExecutionListener
import org.junit.platform.launcher.core.LauncherConfig
import java.util.Properties
import java.util.ServiceConfigurationError
import java.util.ServiceLoader
import java.util.regex.Matcher

private const val DEACTIVATE_LISTENERS = "junit.platform.execution.listeners.deactivate"

// Far more providers than any classpath declares: a bound in case an iterator keeps failing without moving on.
private const val MAX_PROVIDERS = 1000
private const val MAX_CAUSES = 100

/**
 * Registers the engines and launcher extensions (META-INF/services) that [loader] sees, as a default launcher does,
 * except that an extension that cannot load is passed to [skipped] instead of failing the run: a listener written for
 * another runner, whose classes are absent, would otherwise fail every run although no test needs it.
 * Needs Platform 1.8 or newer (see launcherConfigOrDefault).
 */
@Suppress("SpreadOperator")
internal fun launcherConfig(
    loader: ClassLoader,
    skipped: (String) -> Unit,
): LauncherConfig {
    val deactivated = deactivatedListeners(loader)
    return LauncherConfig
        .builder()
        .enableTestEngineAutoRegistration(true)
        .enableLauncherSessionListenerAutoRegistration(false)
        .enableLauncherDiscoveryListenerAutoRegistration(false)
        .enablePostDiscoveryFilterAutoRegistration(false)
        .enableTestExecutionListenerAutoRegistration(false)
        .addLauncherSessionListeners(*sessionListeners(loader, skipped).toTypedArray())
        .addLauncherDiscoveryListeners(*loadable<LauncherDiscoveryListener>(loader, skipped).toTypedArray())
        .addPostDiscoveryFilters(*loadable<PostDiscoveryFilter>(loader, skipped).toTypedArray())
        .addTestExecutionListeners(*loadable<TestExecutionListener>(loader, skipped, deactivated).toTypedArray())
        .build()
}

// Where a default launcher reads it: a system property, else the first junit-platform.properties. The Platform applies
// it to test execution listeners only.
private fun deactivatedListeners(loader: ClassLoader): (String) -> Boolean =
    classNamePatterns(
        System.getProperty(DEACTIVATE_LISTENERS)
            ?: loader.getResource("junit-platform.properties")?.openStream()?.use { input ->
                Properties().apply { load(input) }.getProperty(DEACTIVATE_LISTENERS)
            },
    )

// The rules of JUnit's ClassNamePatternFilterUtils (1.8 through 6.x), restated because it is internal API and its
// by-name form is newer than 1.8: "*" alone matches every class, else comma-separated names where * stands for one or
// more characters and a dot also matches the $ of a nested class.
private fun classNamePatterns(patterns: String?): (String) -> Boolean {
    if (patterns == "*") return { true }
    val regexes =
        patterns
            .orEmpty()
            .split(',')
            .filter { it.isNotBlank() }
            .map { Regex(Matcher.quoteReplacement(it.trim()).replace(".", "[.$]").replace("*", ".+")) }
    return { name -> regexes.any { it.matches(name) } }
}

private fun sessionListeners(
    loader: ClassLoader,
    skipped: (String) -> Unit,
) = loadable<LauncherSessionListener>(loader, skipped).map { SkippedOnLinkageError(it, skipped) }

// Providers are named before they are instantiated, so a deactivated one never runs. Once a provider fails (missing
// class, missing supertype, failing constructor) the lookup has moved past it, so the next call goes on with the next.
private inline fun <reified T : Any> loadable(
    loader: ClassLoader,
    skipped: (String) -> Unit,
    noinline deactivated: (String) -> Boolean = { false },
): List<T> {
    val providers = ServiceLoader.load(T::class.java, loader).stream().spliterator()
    val loaded = mutableListOf<T>()
    var more = true
    var attempts = 0
    while (more && attempts++ < MAX_PROVIDERS) {
        try {
            more = providers.tryAdvance { if (!deactivated(it.type().name)) loaded += it.get() }
        } catch (e: ServiceConfigurationError) {
            skipped(skipMessage(T::class.java, e))
        } catch (e: LinkageError) {
            skipped(skipMessage(T::class.java, e))
        }
    }
    return loaded
}

// A listener can instantiate yet fail when called, its classes being absent (an IDE or Gradle listener whose
// supertypes are not on the test classpath); the Platform lets that escape, ending the run. Once it fails it is
// skipped for good, and the sessions that never opened it do not close it.
private class SkippedOnLinkageError(
    private val delegate: LauncherSessionListener,
    private val skipped: (String) -> Unit,
) : LauncherSessionListener {
    private var failed = false

    override fun launcherSessionOpened(session: LauncherSession) = runOrSkip { delegate.launcherSessionOpened(session) }

    override fun launcherSessionClosed(session: LauncherSession) = runOrSkip { delegate.launcherSessionClosed(session) }

    private inline fun runOrSkip(call: () -> Unit) {
        if (failed) return
        try {
            call()
        } catch (e: LinkageError) {
            failed = true
            skipped(
                "Skipped a JUnit Platform launcher extension (LauncherSessionListener) that cannot run: " +
                    "${delegate.javaClass.name}: $e",
            )
        }
    }
}

// A ServiceConfigurationError names the provider after the service; a LinkageError names only the class it missed.
private fun skipMessage(
    service: Class<*>,
    error: Throwable,
): String {
    val detail = if (error is ServiceConfigurationError) error.message?.substringAfter(": ") else error.toString()
    val root = generateSequence(error) { it.cause }.take(MAX_CAUSES).last()
    val cause = if (root === error) "" else " ($root)"
    return "Skipped a JUnit Platform launcher extension (${service.simpleName}) that cannot load: $detail$cause"
}
