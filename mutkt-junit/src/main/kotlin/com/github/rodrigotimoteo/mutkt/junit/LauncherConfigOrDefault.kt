package com.github.rodrigotimoteo.mutkt.junit

import org.junit.platform.launcher.core.LauncherConfig

// A Platform before 1.8 lacks the extension API launcherConfig uses (NoClassDefFoundError, NoSuchMethodError): it
// registers its extensions itself, failing on one that cannot load, as before. Kept out of LauncherExtensions.kt so
// that its class failing to link is caught here.
internal fun launcherConfigOrDefault(onSkipped: (String) -> Unit): LauncherConfig =
    try {
        launcherConfig(Thread.currentThread().contextClassLoader, onSkipped)
    } catch (_: LinkageError) {
        LauncherConfig.builder().enableTestEngineAutoRegistration(true).build()
    }
