package com.github.rodrigotimoteo.mutkt.junit

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

class RobolectricSettingsTest {
    @TempDir
    lateinit var dir: Path

    private fun properties(
        root: String,
        vararg files: Pair<String, String>,
    ): Path {
        val target = dir.resolve(root)
        files.forEach { (path, text) -> target.resolve(path).apply { parent.createDirectories() }.writeText(text) }
        return target.createDirectories()
    }

    @Test
    fun `nothing set reads as none`() {
        assertEquals(
            "\n  Robolectric system property: none\n  Robolectric properties file: none on the test classpath",
            describeRobolectric(listOf("-Dother=1"), listOf(properties("empty"), dir.resolve("missing.jar"))),
        )
    }

    @Test
    fun `values of credential-like names are hidden in system properties and properties files`() {
        val resources =
            properties(
                "resources",
                "robolectric.properties" to
                    "sdk=33\nrepo.password: hunter2\napiToken hun\\\n  ter2\n# key=kept\nofflineMode=true",
            )
        val args =
            listOf(
                "-Drobolectric.dependency.repo.username=alice",
                "-Drobolectric.dependency.repo.password=hunter2",
                "-Drobolectric.dependency.repo.url=https://repo",
            )
        assertEquals(
            listOf(
                "",
                "  Robolectric system property: robolectric.dependency.repo.password=…",
                "  Robolectric system property: robolectric.dependency.repo.url=https://repo",
                "  Robolectric system property: robolectric.dependency.repo.username=…",
                "  Robolectric properties file: ${resources.resolve("robolectric.properties")}",
                "    sdk=33",
                "    repo.password=…",
                "    apiToken=…",
                "    …",
                "    # key=kept",
                "    offlineMode=true",
            ),
            describeRobolectric(args, listOf(resources)).lines(),
        )
    }

    @Test
    fun `files are read from jars, root package first, each package's first match on the classpath`() {
        val packaged = properties("packaged", "com/example/robolectric.properties" to "sdk=34")
        val jar =
            writeJar(
                dir.resolve("config.jar"),
                emptyMap(),
                resources =
                    mapOf("robolectric.properties" to "sdk=33", "com/example/robolectric.properties" to "sdk=21"),
            )
        assertEquals(
            listOf(
                "",
                "  Robolectric system property: none",
                "  Robolectric properties file: $jar!/robolectric.properties",
                "    sdk=33",
                "  Robolectric properties file: ${packaged.resolve("com/example/robolectric.properties")}",
                "    sdk=34",
            ),
            describeRobolectric(emptyList(), listOf(packaged, jar)).lines(),
        )
    }

    @Test
    fun `an unreadable jar is named instead of failing the run`() {
        val corrupt = dir.resolve("corrupt.jar").apply { writeText("not a zip") }
        val lines = describeRobolectric(emptyList(), listOf(corrupt)).lines()
        assertEquals("  Robolectric properties file: none on the test classpath", lines[2])
        assertTrue(
            lines[3].startsWith("  Robolectric properties file: $corrupt: unreadable (java.util.zip.ZipException"),
            lines.toString(),
        )
    }
}
