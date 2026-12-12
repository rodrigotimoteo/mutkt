package com.github.rodrigotimoteo.mutkt.junit

import org.junit.platform.launcher.Launcher
import org.junit.platform.launcher.core.LauncherConfig
import org.junit.platform.launcher.core.LauncherFactory

/**
 * Runs [block] with one launcher whose session stays open until it returns: a default launcher opens a session per
 * discover and execute, and an interceptor that allows one session per class loader (the JUnit 5 Robolectric
 * extension) fails the second. [block] gets the context loader as the session left it, which an interceptor may have
 * replaced.
 */
internal fun <T> withLauncher(
    onSkipped: (String) -> Unit,
    loader: ClassLoader,
    block: (Launcher, ClassLoader) -> T,
): T =
    withContextLoader(loader) {
        val config = launcherConfigOrDefault(onSkipped)
        val opened = open(config)
        try {
            block(opened.launcher, Thread.currentThread().contextClassLoader)
        } finally {
            opened.session?.close()
        }
    }

private class Opened(
    val launcher: Launcher,
    val session: AutoCloseable?,
)

// A Platform before 1.8 has no sessions (NoSuchMethodError): its launcher opens one per call, as before.
private fun open(config: LauncherConfig): Opened =
    try {
        LauncherFactory.openSession(config).let { Opened(it.launcher, it) }
    } catch (_: LinkageError) {
        Opened(LauncherFactory.create(config), null)
    }

// A Platform before 1.8 lacks the extension API launcherConfig uses (NoClassDefFoundError, NoSuchMethodError): it
// registers its extensions itself, failing on one that cannot load, as before. Kept out of LauncherExtensions.kt so
// that its class failing to link is caught here.
private fun launcherConfigOrDefault(onSkipped: (String) -> Unit): LauncherConfig =
    try {
        launcherConfig(Thread.currentThread().contextClassLoader, onSkipped)
    } catch (_: LinkageError) {
        LauncherConfig.builder().enableTestEngineAutoRegistration(true).build()
    }
