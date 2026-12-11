package com.github.rodrigotimoteo.mutkt.gradle

import com.android.build.api.variant.AndroidComponentsExtension
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.util.GradleVersion

private const val MIN_GRADLE = "8.11"
private const val MIN_AGP_MAJOR = 8
private const val MIN_AGP_MINOR = 4

/** Why MutKt cannot run on Gradle [found], null when it can. */
internal fun unsupportedGradle(found: GradleVersion): String? =
    // The base version, so a release candidate of the minimum counts as the minimum.
    "MutKt requires Gradle $MIN_GRADLE or later, but this build runs Gradle ${found.version}"
        .takeIf { found.baseVersion < GradleVersion.version(MIN_GRADLE) }

/** Why this AGP is too old for MutKt, null when it is not or a [multiplatform] module takes no Android path. */
internal fun unsupportedAgp(
    major: Int,
    minor: Int,
    micro: Int,
    multiplatform: Boolean,
): String? =
    (
        "MutKt requires Android Gradle plugin $MIN_AGP_MAJOR.$MIN_AGP_MINOR or later, " +
            "but this build uses $major.$minor.$micro"
    ).takeIf { !multiplatform && (major < MIN_AGP_MAJOR || (major == MIN_AGP_MAJOR && minor < MIN_AGP_MINOR)) }

/** False on an unsupported Gradle, which then fails the build once the script ran, for the same reason as below. */
internal fun Project.hasSupportedGradle(): Boolean {
    val problem = unsupportedGradle(GradleVersion.current()) ?: return true
    afterEvaluate { throw GradleException(problem) }
    return false
}

/**
 * False on an old AGP, which then fails an Android module once the build script ran: failing while AGP applies would
 * skip its android { } block, and AGP would add an error of its own.
 */
internal fun Project.hasSupportedAgp(): Boolean {
    val components = extensions.getByType(AndroidComponentsExtension::class.java)
    // pluginVersion and these three parts of it exist since AGP 7.0; AndroidPluginVersion.version does not.
    val agp = components.pluginVersion

    fun problem(multiplatform: Boolean) = unsupportedAgp(agp.major, agp.minor, agp.micro, multiplatform)
    if (problem(multiplatform = false) == null) return true
    // Kotlin Multiplatform may be applied after AGP, so it is looked up once the script ran.
    components.finalizeDsl { _ ->
        problem(pluginManager.hasPlugin(MULTIPLATFORM_PLUGIN))?.let { throw GradleException(it) }
    }
    return false
}
