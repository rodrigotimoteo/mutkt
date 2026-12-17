package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.report.FileSourceLookup
import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ChangedFilesTest {
    @TempDir
    lateinit var dir: File

    private val nul = Char(0)
    private val root by lazy { dir.toPath().toRealPath() }

    // Answers by command; a command it does not know exits non-zero, as git does without a repository.
    private fun git(
        vararg answers: Pair<String, String>,
        stderr: String = "",
    ): Git {
        val known = answers.toMap()
        return { args ->
            known[args.joinToString(" ")]?.let(Result.Companion::success)
                ?: Result.failure(IllegalStateException(stderr))
        }
    }

    private fun repo(
        committed: String = "",
        uncommitted: String = "",
        untracked: String = "",
    ) = git(
        "rev-parse --show-toplevel" to "$root\n",
        "rev-parse --verify --quiet origin/master^{commit}" to "abc\n",
        "diff --no-relative --name-only -z origin/master...HEAD" to committed,
        "diff --no-relative --name-only -z HEAD" to uncommitted,
        "ls-files --others --exclude-standard --full-name -z -- :/" to untracked,
    )

    private fun fails(
        git: Git,
        ref: String = "origin/master",
    ) = assertThrows(GradleException::class.java) { changedFiles(git, ref) }.message.orEmpty()

    @Test
    fun `committed, uncommitted and untracked files are resolved against the repository root`() {
        val files =
            changedFiles(
                repo("a/One.kt${nul}b/Two.kt$nul", "b/Two.kt${nul}c/Three.kt$nul", "d/Four.kt$nul"),
                "origin/master",
            )

        assertEquals(setOf("a/One.kt", "b/Two.kt", "c/Three.kt", "d/Four.kt").map(root::resolve).toSet(), files)
    }

    @Test
    fun `a project outside a git repository fails with one message`() {
        assertEquals("since = 'origin/master' needs the project to be in a git repository", fails(git()))
    }

    @Test
    fun `git's own message is part of the failure`() {
        val said = "fatal: detected dubious ownership in repository at '/p'"

        assertEquals(
            "since = 'origin/master' needs the project to be in a git repository; git says: $said",
            fails(git(stderr = said)),
        )
    }

    @Test
    fun `a failing git command reports what it wrote to stderr`() {
        // A broken .git stops the search here, even when the temporary directory sits inside a repository.
        dir
            .resolve(".git")
            .also { it.mkdirs() }
            .resolve("HEAD")
            .writeText("not a repository")

        val message = fails(processGit(dir))

        assertTrue("; git says: fatal:" in message, message)
    }

    @Test
    fun `an unknown ref fails with one message`() {
        val message = fails(git("rev-parse --show-toplevel" to "$dir\n"))

        assertTrue("since = 'origin/master' is not a commit of this repository" in message, message)
    }

    @Test
    fun `a ref without a merge base fails with one message`() {
        val message =
            fails(
                git(
                    "rev-parse --show-toplevel" to "$dir\n",
                    "rev-parse --verify --quiet origin/master^{commit}" to "abc\n",
                ),
            )

        assertTrue("has no merge base with HEAD" in message, message)
    }

    @Test
    fun `a blank ref or one that looks like an option never reaches git`() {
        listOf("", "  ", "--output=x").forEach { assertTrue("must name a git ref" in fails(repo(), it), it) }
    }

    @Test
    fun `a class is changed when the file it was compiled from is`() {
        val sources = dir.resolve("src/main/kotlin").also { it.resolve("a/b").mkdirs() }
        sources.resolve("a/b/Foo.kt").writeText("class Foo")
        sources.resolve("a/b/Bar.kt").writeText("class Bar")
        val git = repo("src/main/kotlin/a/b/Foo.kt$nul")

        val scope = changeScope("origin/master", git, FileSourceLookup(listOf(sources.toPath())))

        assertEquals("origin/master", scope.ref)
        assertTrue(scope.isChanged("a.b.Foo", "Foo.kt"))
        assertFalse(scope.isChanged("a.b.Bar", "Bar.kt"))
        assertFalse(scope.isChanged("a.b.Gone", "Gone.kt"))
    }

    private fun runGit(vararg args: String) {
        val command = listOf("git", "-c", "user.name=t", "-c", "user.email=t@t") + args
        val process = ProcessBuilder(command).directory(dir).redirectErrorStream(true).start()
        process.inputStream.readBytes()
        check(process.waitFor() == 0) { command.joinToString(" ") }
    }

    @Test
    fun `an untracked file in a subproject is found from the subproject directory`() {
        val app = dir.resolve("app").also { it.mkdirs() }
        app.resolve("Kept.kt").writeText("class Kept")
        runGit("init", "-q")
        runGit("add", ".")
        runGit("commit", "-q", "-m", "first")
        app.resolve("Fresh.kt").writeText("class Fresh")

        val files = changedFiles(processGit(app), "HEAD")

        assertEquals(setOf(app.resolve("Fresh.kt").toPath().toRealPath()), files)
    }
}
