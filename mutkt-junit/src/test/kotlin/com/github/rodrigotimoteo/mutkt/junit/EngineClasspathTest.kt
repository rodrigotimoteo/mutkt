package com.github.rodrigotimoteo.mutkt.junit

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EngineClasspathTest {
    @TempDir
    lateinit var dir: Path

    private fun jar(
        name: String,
        vararg entries: String,
    ): Path =
        dir.resolve(name).also { path ->
            ZipOutputStream(Files.newOutputStream(path)).use { zip ->
                entries.forEach { zip.putNextEntry(ZipEntry(it)) }
            }
        }

    private fun versioned(
        name: String,
        version: String,
        vararg entries: String,
    ): Path {
        val manifest = mapOf("Implementation-Version" to version)
        return writeJar(dir.resolve(name), emptyMap(), manifest, entries.associateWith { "" })
    }

    private fun bundled(suffix: String = "bundled") =
        listOf(
            jar("launcher-$suffix.jar", "org/junit/platform/launcher/core/LauncherFactory.class"),
            jar("engine-$suffix.jar", "org/junit/platform/engine/TestEngine.class"),
            jar("commons-$suffix.jar", "org/junit/platform/commons/JUnitException.class"),
            jar("opentest4j-$suffix.jar", "org/opentest4j/AssertionFailedError.class"),
        )

    private val jupiterOnly = listOf("junit-jupiter")

    private val own by lazy { listOf(jar("mutkt.jar", "mutkt/ForkedTestExecutor.class")) }

    private val vintage by lazy {
        jar("junit-vintage-engine.jar", "org/junit/vintage/engine/VintageTestEngine.class")
    }

    @Test
    fun `the project's platform jars replace the bundled ones, placed last`() {
        val project = bundled("project")
        val result = engineClasspathFor(own + bundled(), project + jar("app.jar", "App.class"), jupiterOnly)
        assertEquals(own + project, result)
    }

    @Test
    fun `a project without the launcher keeps the bundled platform, even with its own engine`() {
        val engine = own + bundled()
        val project = listOf(bundled("project")[1], jar("jupiter.jar", "org/junit/jupiter/api/Test.class"))
        assertEquals(engine, engineClasspathFor(engine, project, jupiterOnly))
    }

    private fun platform(
        version: String,
        classFilter: Boolean = true,
    ) = listOf(
        versioned("engine-$version.jar", version, "org/junit/platform/engine/TestEngine.class"),
        versioned(
            "commons-$version.jar",
            version,
            *listOfNotNull(
                "org/junit/platform/commons/JUnitException.class",
                "org/junit/platform/commons/util/ClassFilter.class".takeIf { classFilter },
            ).toTypedArray(),
        ),
        versioned("opentest4j-$version.jar", "1.3.0", "org/opentest4j/AssertionFailedError.class"),
    )

    private val bundledLauncher by lazy {
        versioned("launcher.jar", "1.10.2", "org/junit/platform/launcher/core/LauncherFactory.class")
    }

    @Test
    fun `a project without the launcher but with a newer platform runs it under the bundled launcher`() {
        val engine = own + listOf(bundledLauncher) + platform("1.10.2")
        val project = platform("1.11.4")
        // opentest4j is not newer (1.3.0 both), so the bundled one stays.
        val expected = own + listOf(bundledLauncher) + project.take(2) + listOf(engine.last())
        assertEquals(expected, engineClasspathFor(engine, project, jupiterOnly))
    }

    private val vintageOnly = listOf("junit-vintage")
    private val withBundledPlatform by lazy { own + listOf(bundledLauncher) + platform("1.10.2") }

    @Test
    fun `a commons without ClassFilter keeps the bundled one when the bundled vintage engine runs`() {
        assertEquals(
            withBundledPlatform,
            engineClasspathFor(withBundledPlatform, platform("1.12.0", false), vintageOnly),
        )
    }

    @Test
    fun `a commons with ClassFilter replaces the bundled one for the bundled vintage engine`() {
        val project = platform("1.11.4")
        val expected = own + listOf(bundledLauncher) + project.take(2) + listOf(withBundledPlatform.last())
        assertEquals(expected, engineClasspathFor(withBundledPlatform, project, vintageOnly))
    }

    @Test
    fun `a commons without ClassFilter replaces the bundled one when the project supplies the vintage engine`() {
        val project = platform("1.12.0", false) + listOf(vintage)
        val expected = own + listOf(bundledLauncher) + project.take(2) + listOf(withBundledPlatform.last())
        assertEquals(expected, engineClasspathFor(withBundledPlatform, project, vintageOnly))
    }

    @Test
    fun `a commons without ClassFilter replaces the bundled one when Jupiter runs`() {
        val project = platform("1.12.0", false)
        val expected = own + listOf(bundledLauncher) + project.take(2) + listOf(withBundledPlatform.last())
        assertEquals(expected, engineClasspathFor(withBundledPlatform, project, jupiterOnly))
        assertEquals(
            expected,
            engineClasspathFor(withBundledPlatform, project, jupiterOnly + vintageOnly),
        )
    }

    @Test
    fun `a commons without ClassFilter replaces the bundled one when another engine runs beside vintage`() {
        val project = platform("1.12.0", false)
        val expected = own + listOf(bundledLauncher) + project.take(2) + listOf(withBundledPlatform.last())
        assertEquals(expected, engineClasspathFor(withBundledPlatform, project, vintageOnly + "kotest"))
    }

    @Test
    fun `a commons without ClassFilter replaces the bundled one when the vintage engine is not selected`() {
        val project = platform("1.12.0", false)
        val expected = own + listOf(bundledLauncher) + project.take(2) + listOf(withBundledPlatform.last())
        assertEquals(expected, engineClasspathFor(withBundledPlatform, project, emptyList()))
    }

    @Test
    fun `a project without the launcher on another major platform keeps the bundled one`() {
        val engine = own + listOf(bundledLauncher) + platform("1.10.2")
        assertEquals(engine, engineClasspathFor(engine, platform("6.0.1"), jupiterOnly))
    }

    @Test
    fun `a project without the launcher and unversioned jars keeps the bundled platform`() {
        val engine = own + listOf(bundledLauncher) + platform("1.10.2")
        assertEquals(engine, engineClasspathFor(engine, bundled("project").drop(1), jupiterOnly))
        val unversionedBundled = own + bundled()
        assertEquals(unversionedBundled, engineClasspathFor(unversionedBundled, platform("1.11.4"), jupiterOnly))
    }

    @Test
    fun `a project without the launcher and an older opentest4j keeps the bundled opentest4j`() {
        val engine = own + listOf(bundledLauncher) + platform("1.10.2")
        val project =
            platform("1.11.4").take(2) +
                versioned("opentest4j-old.jar", "1.2.0", "org/opentest4j/AssertionFailedError.class")
        val expected = own + listOf(bundledLauncher) + project.take(2) + listOf(engine.last())
        assertEquals(expected, engineClasspathFor(engine, project, jupiterOnly))
    }

    @Test
    fun `a project without the launcher and an equal or older platform keeps the bundled one`() {
        val engine = own + listOf(bundledLauncher) + platform("1.10.2")
        assertEquals(engine, engineClasspathFor(engine, platform("1.10.2"), jupiterOnly))
        assertEquals(engine, engineClasspathFor(engine, platform("1.9.3"), jupiterOnly))
    }

    @Test
    fun `a platform piece the project lacks still comes from the bundled jars`() {
        val bundled = bundled()
        val project = bundled("project").take(3)
        assertEquals(own + project + listOf(bundled[3]), engineClasspathFor(own + bundled, project, jupiterOnly))
    }

    private val reflectMarker = "kotlin/reflect/jvm/internal/ReflectionFactoryImpl.class"

    private val stdlib by lazy { listOf(versioned("kotlin-stdlib.jar", "2.0.21", "kotlin/Unit.class")) }

    @Test
    fun `the project's kotlin-reflect joins, a jar that bundles its own stdlib does not`() {
        val fat = versioned("fat.jar", "2.0.21", reflectMarker, "kotlin/Unit.class")
        val reflect = versioned("kotlin-reflect.jar", "2.0.21", reflectMarker)
        val other = versioned("other-reflect.jar", "2.0.21", reflectMarker)
        assertEquals(listOf(reflect), reflectClasspathFor(stdlib, listOf(fat, reflect, other)))
        assertEquals(emptyList<Path>(), reflectClasspathFor(stdlib, listOf(fat)))
    }

    @Test
    fun `a kotlin-reflect of another version than the engine's stdlib stays out`() {
        val newer = versioned("newer-reflect.jar", "2.1.0", reflectMarker)
        assertEquals(emptyList<Path>(), reflectClasspathFor(own + stdlib, listOf(newer)))
        val unversioned = jar("unversioned-reflect.jar", reflectMarker)
        assertEquals(emptyList<Path>(), reflectClasspathFor(stdlib, listOf(unversioned)))
        assertEquals(emptyList<Path>(), reflectClasspathFor(own, listOf(unversioned)))
    }

    @Test
    fun `an unreadable jar fails naming the file`() {
        val corrupt = dir.resolve("broken.jar").also { Files.writeString(it, "not a zip") }
        val error =
            assertThrows(IllegalStateException::class.java) { engineClasspathFor(own, listOf(corrupt), jupiterOnly) }
        assertTrue(error.message.orEmpty().contains(corrupt.toString()), error.message)
    }

    @Test
    fun `class directories are searched too`() {
        val launcherDir = Files.createDirectories(dir.resolve("classes/org/junit/platform/launcher/core"))
        Files.createFile(launcherDir.resolve("LauncherFactory.class"))
        val project = dir.resolve("classes")
        assertEquals(
            own + listOf(project) + bundled().drop(1),
            engineClasspathFor(own + bundled(), listOf(project), jupiterOnly),
        )
    }

    @Test
    fun `the vintage engine stays off the child's own classpath`() {
        val engine = own + bundled()
        assertEquals(engine, engineClasspathFor(engine + listOf(vintage), emptyList(), jupiterOnly))
    }

    @Test
    fun `a vintage run of a project without the vintage engine gets the supplied one, last`() {
        val project = listOf(jar("junit.jar", "junit/framework/Test.class"))
        val result =
            projectClasspathFor(
                listOf("junit-jupiter", "junit-vintage"),
                project,
                own + listOf(vintage) + bundled(),
            )
        assertEquals(project + listOf(vintage), result)
    }

    @Test
    fun `the vintage engine of the default engine classpath is MutKt's own`() {
        val project = listOf(jar("junit.jar", "junit/framework/Test.class"))
        val result = projectClasspathFor(listOf("junit-vintage"), project, derivedEngineClasspath())
        assertTrue(result.last().holds("org/junit/vintage/engine/VintageTestEngine.class"), result.toString())
    }

    @Test
    fun `a vintage run of a project with its own platform but no vintage engine fails naming the dependency`() {
        val project = bundled("project") + jar("junit.jar", "junit/framework/Test.class")
        val error =
            assertThrows(IllegalArgumentException::class.java) {
                projectClasspathFor(listOf("junit-vintage"), project, own + listOf(vintage))
            }
        assertTrue("org.junit.vintage:junit-vintage-engine" in error.message.orEmpty(), error.message)
    }

    @Test
    fun `vintage beside another engine on a commons without ClassFilter fails naming the dependency`() {
        val error =
            assertThrows(IllegalArgumentException::class.java) {
                val engines = jupiterOnly + vintageOnly
                projectClasspathFor(engines, platform("1.12.0", false), withBundledPlatform + listOf(vintage))
            }
        assertTrue("org.junit.vintage:junit-vintage-engine" in error.message.orEmpty(), error.message)
    }

    @Test
    fun `vintage runs when the commons it calls stays or the project brings the engine`() {
        val engines = jupiterOnly + vintageOnly
        val newer = platform("1.12.0", false)
        // A Path is Iterable<Path>, so plus(element) would add its name parts.
        val engine = withBundledPlatform + listOf(vintage)
        val runs =
            listOf(
                engines to platform("1.11.4"),
                engines to platform("6.0.1", false),
                engines to newer + listOf(vintage),
                vintageOnly to newer,
            )
        runs.forEach { (selected, project) ->
            val classpath = projectClasspathFor(selected, project, engine)
            assertEquals(1, classpath.count { it.holds(VINTAGE_MARKER) }, "$selected $classpath")
        }
    }

    @Test
    fun `the project's own vintage engine is not doubled`() {
        val project = listOf(jar("vintage.jar", "org/junit/vintage/engine/VintageTestEngine.class"))
        assertEquals(project, projectClasspathFor(listOf("junit-vintage"), project, own + listOf(vintage)))
    }

    @Test
    fun `a run without the vintage engine keeps the project classpath`() {
        val project = listOf(jar("app.jar", "App.class"))
        assertEquals(project, projectClasspathFor(listOf("junit-jupiter"), project, own))
    }
}
