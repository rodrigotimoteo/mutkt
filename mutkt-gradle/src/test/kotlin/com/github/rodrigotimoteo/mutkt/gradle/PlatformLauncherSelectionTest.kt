package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** An Android build that selects vintage unasked gets the bundled Platform, as with `engines = ['junit-vintage']`. */
class PlatformLauncherSelectionTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `unset engines on Android with only JUnit 4 add no launcher of the project's Platform`() {
        assertEquals(emptyList<String>(), launcher(android = true, JUNIT4, ENGINE_API))
    }

    @Test
    fun `unset engines off Android add the launcher at the engine API's version`() {
        assertEquals(listOf(LAUNCHER_JAR), launcher(android = false, JUNIT4, ENGINE_API))
    }

    @Test
    fun `unset engines on Android with an engine of the project's own add its launcher`() {
        assertEquals(listOf(LAUNCHER_JAR), launcher(android = true, JUNIT4, "demo:engine:1.0"))
    }

    private fun launcher(
        android: Boolean,
        vararg dependencies: String,
    ): List<String> {
        publish(JUNIT4)
        publish(ENGINE_API)
        publish("org.junit.platform:junit-platform-launcher:$VERSION")
        publish("demo:engine:1.0", ENGINE_API)
        val project = ProjectBuilder.builder().withProjectDir(dir.resolve("project")).build()
        project.repositories.maven { it.url = dir.resolve("repo").toURI() }
        val declared = dependencies.map { project.dependencies.create(it) }.toTypedArray()
        val configuration = project.configurations.detachedConfiguration(*declared)
        return project
            .missingPlatformLauncher(
                project.provider { configuration },
                project.provider { emptySet<String>() },
                android,
            ).files
            .map { it.name }
    }

    // Empty jars: only the dependency graph and the file names are read.
    private fun publish(
        notation: String,
        dependency: String? = null,
    ) {
        val (group, name, version) = notation.split(":")
        val module = dir.resolve("repo/${group.replace('.', '/')}/$name/$version").apply { mkdirs() }
        module.resolve("$name-$version.jar").writeBytes(ByteArray(0))
        val dependencies =
            dependency
                ?.split(":")
                ?.let { (g, a, v) ->
                    "<dependencies><dependency><groupId>$g</groupId><artifactId>$a</artifactId>" +
                        "<version>$v</version></dependency></dependencies>"
                }.orEmpty()
        module.resolve("$name-$version.pom").writeText(
            "<project><modelVersion>4.0.0</modelVersion><groupId>$group</groupId><artifactId>$name</artifactId>" +
                "<version>$version</version>$dependencies</project>\n",
        )
    }

    private companion object {
        const val VERSION = "1.99.0"
        const val JUNIT4 = "junit:junit:4.13.2"
        const val ENGINE_API = "org.junit.platform:junit-platform-engine:$VERSION"
        const val LAUNCHER_JAR = "junit-platform-launcher-$VERSION.jar"
    }
}
