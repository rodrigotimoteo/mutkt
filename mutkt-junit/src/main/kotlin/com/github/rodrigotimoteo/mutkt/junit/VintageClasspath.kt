package com.github.rodrigotimoteo.mutkt.junit

import java.nio.file.Path

internal const val VINTAGE_ENGINE = "junit-vintage"
internal const val VINTAGE_ENGINE_CLASS = "org.junit.vintage.engine.VintageTestEngine"
internal val VINTAGE_MARKER = VINTAGE_ENGINE_CLASS.replace('.', '/') + ".class"

// JUnit 4 builds (Android's included) usually have no Platform engine, so the vintage engine is supplied project-side,
// where JUnit 4 is. A project's own copy wins: two engines with one id fail discovery. The bundled engine is built for
// the bundled Platform, which the child runs unless the project has its own launcher (see engineClasspathFor), whose
// commons stays the bundled one when the project's lacks the classes the engine calls. Another engine beside vintage
// needs the project's newer commons, so then only the project's own vintage engine works.
internal fun projectClasspathFor(
    engines: List<String>,
    project: List<Path>,
    engineClasspath: List<Path>,
): List<Path> {
    if (!usesBundledVintage(engines, project)) return project
    require(project.none { it.holds(LAUNCHER) }) {
        "The 'junit-vintage' engine is selected but the test runtime classpath has its own JUnit Platform and no " +
            "vintage engine: add org.junit.vintage:junit-vintage-engine matching your JUnit Platform version to " +
            "testRuntimeOnly"
    }
    require(engines.all { it == VINTAGE_ENGINE } || !commonsBreaksVintage(engineClasspath, project)) {
        "The 'junit-vintage' engine is selected beside other engines and MutKt's vintage engine cannot run on the " +
            "project's junit-platform-commons: add org.junit.vintage:junit-vintage-engine matching your JUnit " +
            "Platform version to testRuntimeOnly"
    }
    val vintage = checkNotNull(engineClasspath.firstOrNull { it.holds(VINTAGE_MARKER) }) { "No $VINTAGE_MARKER" }
    // A Path is Iterable<Path>, so plus(element) would add its name parts.
    return project + listOf(vintage)
}

internal fun usesBundledVintage(
    engines: List<String>,
    project: List<Path>,
) = VINTAGE_ENGINE in engines && project.none { it.holds(VINTAGE_MARKER) }
