package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.domain.RunInfo
import java.util.Properties

/** The plugin's version and the commit it was built from; null where the build could not say. */
internal data class BuildInfo(
    val version: String?,
    val commit: String?,
) {
    companion object {
        fun read(): BuildInfo {
            val properties = Properties()
            BuildInfo::class.java.getResourceAsStream("mutkt-build.properties")?.use(properties::load)
            return BuildInfo(properties.text("version"), properties.text("commit"))
        }

        // The commit is empty outside a git checkout.
        private fun Properties.text(key: String): String? = getProperty(key)?.trim()?.takeIf(String::isNotEmpty)
    }
}

/** What the report says about the run of this task: the build and the settings that shape the results. */
internal fun MutKtTask.runInfo(): RunInfo =
    BuildInfo.read().let { build ->
        RunInfo(build.version, build.commit, selectedEngines().sorted(), (this as? MutKtAndroidTask)?.variant?.orNull)
    }
