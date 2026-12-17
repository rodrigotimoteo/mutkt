package com.github.rodrigotimoteo.mutkt.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ChangedLinesTest {
    @TempDir
    lateinit var dir: File

    private fun diff(
        path: String,
        vararg hunks: String,
    ) = "diff --git a/$path b/$path\nindex 1..2 100644\n--- a/$path\n+++ b/$path\n" + hunks.joinToString("")

    @Test
    fun `a hunk gives the lines of the new file, one line when the count is omitted`() {
        val text =
            diff(
                "A.kt",
                "@@ -3,2 +3,2 @@\n-a\n-b\n+c\n+d\n",
                "@@ -9 +9 @@\n-x\n+y\n",
                "@@ -20,0 +21,3 @@\n+1\n+2\n+3\n",
            )

        assertEquals(mapOf("A.kt" to listOf(3..4, 9..9, 21..23)), parseChangedLines(text))
    }

    @Test
    fun `a deletion only selects no line`() {
        assertEquals(
            mapOf("A.kt" to emptyList<IntRange>()),
            parseChangedLines(diff("A.kt", "@@ -4,2 +3,0 @@\n-a\n-b\n")),
        )
    }

    @Test
    fun `a new file has all its lines and a deleted one none`() {
        val added = "diff --git a/N.kt b/N.kt\nnew file mode 100644\n--- /dev/null\n+++ b/N.kt\n@@ -0,0 +1,5 @@\n+a\n"
        val deleted = "diff --git a/D.kt b/D.kt\ndeleted file mode 1\n--- a/D.kt\n+++ /dev/null\n@@ -1,2 +0,0 @@\n-a\n"

        assertEquals(mapOf("N.kt" to listOf(1..5)), parseChangedLines(added + deleted))
    }

    @Test
    fun `a rename with edits is keyed by its new path and a pure rename or a binary file has no lines`() {
        val renamed =
            "diff --git a/Old.kt b/New.kt\nsimilarity index 90%\nrename from Old.kt\nrename to New.kt\n" +
                "--- a/Old.kt\n+++ b/New.kt\n@@ -2 +2 @@\n-a\n+b\n"
        val pure = "diff --git a/P.kt b/Q.kt\nsimilarity index 100%\nrename from P.kt\nrename to Q.kt\n"
        val binary = "diff --git a/i.png b/i.png\nindex 1..2 100644\nBinary files a/i.png and b/i.png differ\n"

        assertEquals(mapOf("New.kt" to listOf(2..2)), parseChangedLines(renamed + pure + binary))
    }

    @Test
    fun `an added line that reads like a file header is content, not a new file`() {
        val text = diff("A.kt", "@@ -1 +1,2 @@\n-a\n++++ b/Other.kt\n+b\n\\ No newline at end of file\n")

        assertEquals(mapOf("A.kt" to listOf(1..2)), parseChangedLines(text))
    }

    @Test
    fun `a path with a space keeps it and drops the tab git appends`() {
        assertEquals(
            mapOf("my dir/A B.kt" to listOf(1..1)),
            parseChangedLines(diff("my dir/A B.kt", "@@ -1 +1 @@\n-a\n+b\n").replace("A B.kt\n@@", "A B.kt\t\n@@")),
        )
    }

    @Test
    fun `a quoted path is unquoted and a non-ASCII one is read as it is`() {
        val quoted = diff("x", "@@ -1 +1 @@\n-a\n+b\n").replace("+++ b/x", "+++ \"b/a\\\"b.kt\"")
        val accents = diff("caf\u00e9/\u00fcber.kt", "@@ -2 +2 @@\n-a\n+b\n")

        assertEquals(mapOf("a\"b.kt" to listOf(1..1)), parseChangedLines(quoted))
        assertEquals(mapOf("caf\u00e9/\u00fcber.kt" to listOf(2..2)), parseChangedLines(accents))
    }

    private fun repoGit(vararg args: String) {
        val command = listOf("git", "-c", "user.name=t", "-c", "user.email=t@t") + args
        val process = ProcessBuilder(command).directory(dir).redirectErrorStream(true).start()
        process.inputStream.readBytes()
        check(process.waitFor() == 0) { command.joinToString(" ") }
    }

    @Test
    fun `lines changed since the merge base cover commits, uncommitted edits and untracked files`() {
        val text = (1..10).joinToString("\n") { "line $it" } + "\n"
        dir.resolve("Kept.kt").writeText(text)
        dir.resolve("Moved.kt").writeText(text)
        dir.resolve("Edited.kt").writeText(text)
        repoGit("init", "-q", "-b", "main")
        repoGit("add", ".")
        repoGit("commit", "-q", "-m", "base")
        repoGit("checkout", "-q", "-b", "feature")
        dir.resolve("Kept.kt").writeText(text.replace("line 2\n", "two\n"))
        repoGit("commit", "-q", "-am", "committed")
        repoGit("mv", "Moved.kt", "Renamed.kt")
        dir.resolve("Edited.kt").writeText(text.replace("line 8\n", "eight\nnine\n"))
        dir.resolve("Fresh.kt").writeText("a\nb\n")

        val lines = changedLines(processGit(dir), "main")

        val root = dir.toPath().toRealPath()
        assertEquals(listOf(2..2), lines[root.resolve("Kept.kt")])
        assertEquals(listOf(8..9), lines[root.resolve("Edited.kt")])
        assertEquals(listOf(1..2), lines[root.resolve("Fresh.kt")])
        assertTrue(lines[root.resolve("Renamed.kt")].orEmpty().isEmpty())
        assertFalse(root.resolve("Moved.kt") in lines)
    }
}
