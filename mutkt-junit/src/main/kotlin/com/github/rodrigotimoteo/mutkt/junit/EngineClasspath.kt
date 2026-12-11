package com.github.rodrigotimoteo.mutkt.junit

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.jar.Attributes
import java.util.jar.JarFile
import java.util.zip.ZipFile

// Launcher, engine API, commons and opentest4j: the jars that must be one consistent version in the child.
// The launcher comes first; it decides whether the project brings its own platform.
internal val platformClassNames =
    listOf(
        "org.junit.platform.launcher.core.LauncherFactory",
        "org.junit.platform.engine.TestEngine",
        "org.junit.platform.commons.JUnitException",
        "org.opentest4j.AssertionFailedError",
    )

private val platformMarkers = platformClassNames.map { it.replace('.', '/') + ".class" }
private val LAUNCHER = platformMarkers.first()
private const val COMMONS_MARKER = "org/junit/platform/commons/JUnitException.class"
private const val OPENTEST4J_MARKER = "org/opentest4j/AssertionFailedError.class"

// A project's engines are built against its own Platform, so its jars win when it has the launcher (Gradle 8 projects
// often have none: the launcher is injected at run time, hence the bundled fallback). Without the launcher the
// project's engine API and commons still win when newer and of the bundled major version (opentest4j when newer, it
// has its own version line): Jupiter calls the commons of its own release (5.11 needs 1.11's
// ReflectionUtils.returnsPrimitiveVoid), and the bundled launcher runs on a newer commons of its line. Another major
// version (JUnit 6) needs its own launcher. Matching by content, not by file name, because jars may be renamed or
// repackaged.
internal fun engineClasspathFor(
    engineClasspath: List<Path>,
    project: List<Path>,
): List<Path> {
    // The vintage engine runs project-side, if at all (see projectClasspathFor).
    val engine = engineClasspath.filterNot { it.holds(VINTAGE_MARKER) }
    val own = platformMarkers.associateWith { marker -> project.firstOrNull { it.holds(marker) } }
    val bundled = platformMarkers.associateWith { marker -> engine.firstOrNull { it.holds(marker) } }
    val commons = own[COMMONS_MARKER]
    val newerCommons = commons.isNewerThan(bundled[COMMONS_MARKER]) && commons.sameMajorAs(bundled[COMMONS_MARKER])
    val ownMarkers =
        when {
            own.getValue(LAUNCHER) != null -> platformMarkers
            newerCommons ->
                platformMarkers.drop(1).filter { it != OPENTEST4J_MARKER || own[it].isNewerThan(bundled[it]) }
            else -> return engine
        }
    val platform =
        platformMarkers
            .map { marker ->
                own[marker].takeIf { marker in ownMarkers } ?: checkNotNull(bundled[marker]) { "No $marker" }
            }.distinct()
    return engine.filterNot { entry -> platformMarkers.any(entry::holds) } + platform
}

internal fun childClasspathFor(
    engineClasspath: List<Path>,
    project: List<Path>,
): List<Path> {
    val engine = engineClasspathFor(engineClasspath, project)
    return engine + reflectClasspathFor(engine, project)
}

private const val REFLECT_MARKER = "kotlin/reflect/jvm/internal/ReflectionFactoryImpl.class"
private const val STDLIB_MARKER = "kotlin/Unit.class"

// Gradle takes the system loader's parent for the platform loader (a TestKit build in debug mode runs in the test JVM).
// In a child that is the loader of MutKt's classpath, so its kotlin-stdlib serves the build, which then reflects only
// with kotlin-reflect beside it (ADR 0014). A jar of another version than that stdlib or one that bundles its own stays
// out.
internal fun reflectClasspathFor(
    engineClasspath: List<Path>,
    project: List<Path>,
): List<Path> {
    val stdlib = engineClasspath.firstOrNull { it.holds(STDLIB_MARKER) }?.implementationVersion() ?: return emptyList()
    val reflect = project.firstOrNull { it.holds(REFLECT_MARKER) && !it.holds(STDLIB_MARKER) }
    return listOfNotNull(reflect?.takeIf { it.implementationVersion() == stdlib })
}

// Unversioned jars (class directories, repackaged jars) never count as newer.
private fun Path?.isNewerThan(other: Path?): Boolean {
    val mine = this?.releaseNumbers()
    val theirs = other?.releaseNumbers()
    if (mine == null || theirs == null) return false
    val size = maxOf(mine.size, theirs.size)
    val order = (0 until size).map { mine.getOrElse(it) { 0 }.compareTo(theirs.getOrElse(it) { 0 }) }
    return (order.firstOrNull { it != 0 } ?: 0) > 0
}

private fun Path?.sameMajorAs(other: Path?) = this?.releaseNumbers()?.first() == other?.releaseNumbers()?.first()

private fun Path.releaseNumbers(): List<Int>? =
    implementationVersion()?.split('.')?.map { part -> part.takeWhile(Char::isDigit).toIntOrNull() ?: return null }

private fun Path.implementationVersion(): String? =
    if (Files.isRegularFile(this)) {
        JarFile(toFile()).use { it.manifest?.mainAttributes?.getValue(Attributes.Name.IMPLEMENTATION_VERSION) }
    } else {
        null
    }

internal const val VINTAGE_ENGINE = "junit-vintage"
internal const val VINTAGE_ENGINE_CLASS = "org.junit.vintage.engine.VintageTestEngine"
private val VINTAGE_MARKER = VINTAGE_ENGINE_CLASS.replace('.', '/') + ".class"

// JUnit 4 builds (Android's included) usually have no Platform engine, so the vintage engine is supplied project-side,
// where JUnit 4 is. A project's own copy wins: two engines with one id fail discovery. The bundled engine is built for
// the bundled Platform, which the child runs unless the project has its own launcher (see engineClasspathFor); a newer
// commons of the same major version of a project without launcher does not break it.
internal fun projectClasspathFor(
    engines: List<String>,
    project: List<Path>,
    engineClasspath: List<Path>,
): List<Path> {
    if (VINTAGE_ENGINE !in engines || project.any { it.holds(VINTAGE_MARKER) }) return project
    require(project.none { it.holds(LAUNCHER) }) {
        "The 'junit-vintage' engine is selected but the test runtime classpath has its own JUnit Platform and no " +
            "vintage engine: add org.junit.vintage:junit-vintage-engine matching your JUnit Platform version to " +
            "testRuntimeOnly"
    }
    val vintage = checkNotNull(engineClasspath.firstOrNull { it.holds(VINTAGE_MARKER) }) { "No $VINTAGE_MARKER" }
    // A Path is Iterable<Path>, so plus(element) would add its name parts.
    return project + listOf(vintage)
}

internal fun Path.holds(resource: String): Boolean =
    when {
        Files.isDirectory(this) -> Files.exists(resolve(resource))
        fileName.toString().endsWith(".jar") && Files.isRegularFile(this) -> jarHolds(resource)
        else -> false
    }

private fun Path.jarHolds(resource: String): Boolean =
    try {
        ZipFile(toFile()).use { it.getEntry(resource) != null }
    } catch (e: IOException) {
        throw IllegalStateException("Cannot read the classpath entry $this: ${e.message}", e)
    }
