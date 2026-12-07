package com.github.rodrigotimoteo.mutkt.junit

import org.junit.platform.commons.JUnitException
import org.junit.platform.launcher.Launcher
import org.junit.platform.launcher.LauncherDiscoveryRequest
import org.junit.platform.launcher.TestPlan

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
            // A launcher refusal (no engine matched the filter) has no cause: it is configuration, not this class.
            if (e.cause == null) throw e
            throw TestDiscoveryFailed(testClass.name, e)
        }
    }
