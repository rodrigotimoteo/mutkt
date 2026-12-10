package com.github.rodrigotimoteo.mutkt

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

// Directories that hold build output, tool state or code outside the published modules.
private val SKIPPED_DIRS = setOf("build", ".gradle", ".git", ".kotlin", "node_modules", "samples", "tools", "site")

// Tracked root files plus the ones .gitignore keeps untracked on a developer machine (.git is a file in a worktree).
private val ROOT_FILES =
    setOf(
        ".editorconfig",
        ".gitattributes",
        ".gitignore",
        "AGENTS.md",
        "CHANGELOG.md",
        "CLAUDE.md",
        "CONTRIBUTING.md",
        "LICENSE",
        "README.md",
        "SECURITY.md",
        "build.gradle.kts",
        "gradle.properties",
        "gradlew",
        "gradlew.bat",
        "mkdocs.yml",
        "settings.gradle.kts",
        ".DS_Store",
        ".env",
        "local.properties",
        ".git",
    )

private val OPERATOR_DECLARATION = Regex("""(?m)^(?:\w+ )*(?:object|class) [^{]*:\s*Operator\b""")
private val SYSTEM_STREAM = Regex("""System\.(out|err)\b""")

// Dependency coordinates ("group:artifact:version") and plugin versions belong in gradle/libs.versions.toml.
private val INLINE_COORDINATE = Regex(""""[\w.-]+:[\w.-]+:\d[^"]*"""")
private val INLINE_PLUGIN_VERSION = Regex("""\)\s*version\s+"[^"]*""""")

// Repository rules that need no production code; each is proven by planting a violation (see MUTKT-418).
class RepoRulesTest {
    private val root =
        generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").exists() }

    private fun files(extension: String): List<File> =
        root
            .walkTopDown()
            .onEnter { it.name !in SKIPPED_DIRS || it == root }
            .filter { it.isFile && it.extension == extension }
            .toList()

    private fun File.relative() = relativeTo(root).path

    private fun assertNone(
        violations: List<String>,
        message: String,
    ) = assertTrue(violations.isEmpty(), "$message:\n${violations.joinToString("\n")}")

    @Test
    fun `each operator file declares at most one operator`() =
        assertNone(
            files("kt")
                .filter { "/src/main/" in it.path && "/asm/operators/" in it.path }
                .filter { OPERATOR_DECLARATION.findAll(it.readText()).count() > 1 }
                .map { it.relative() },
            "Operator files declaring several operators",
        )

    @Test
    fun `main code never writes to System out or err`() =
        assertNone(
            files("kt")
                .filter { "/src/main/" in it.path && SYSTEM_STREAM.containsMatchIn(it.readText()) }
                .map { it.relative() },
            "Main files using System.out or System.err",
        )

    @Test
    fun `build scripts take versions from the version catalog`() =
        assertNone(
            files("kts")
                .filter { it.name.endsWith(".gradle.kts") }
                .filter { script ->
                    script.readText().let {
                        INLINE_COORDINATE.containsMatchIn(it) ||
                            INLINE_PLUGIN_VERSION.containsMatchIn(it)
                    }
                }.map { it.relative() },
            "Build scripts with inline versions",
        )

    @Test
    fun `the repository root holds only known files`() =
        assertNone(
            root
                .listFiles()
                .orEmpty()
                .filter { it.isFile && it.name !in ROOT_FILES }
                .map { it.name },
            "Unexpected root files (add to ROOT_FILES if intended)",
        )
}
