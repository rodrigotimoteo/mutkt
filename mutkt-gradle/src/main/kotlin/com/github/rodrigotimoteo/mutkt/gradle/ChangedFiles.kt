package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.ChangeScope
import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.domain.SinceMode
import com.github.rodrigotimoteo.mutkt.report.FileSourceLookup
import org.gradle.api.GradleException
import java.io.File
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.CompletableFuture

/** Runs `git <args>` in the project directory: its output, or a failure with its stderr when it exits non-zero. */
internal typealias Git = (List<String>) -> Result<String>

internal fun processGit(dir: File): Git =
    { args ->
        val builder = ProcessBuilder(listOf("git") + args).directory(dir)
        val process =
            try {
                builder.start()
            } catch (e: IOException) {
                throw GradleException("since needs git on the PATH: ${e.message}", e)
            }
        // Both pipes are read to the end before waiting, side by side, so neither can fill and stall git.
        val errors = CompletableFuture.supplyAsync { process.errorStream.readBytes().toString(Charsets.UTF_8) }
        val output = process.inputStream.readBytes().toString(Charsets.UTF_8)
        if (process.waitFor() == 0) {
            Result.success(output)
        } else {
            Result.failure(IllegalStateException(errors.join().trim()))
        }
    }

/**
 * The real paths of the files that changed since [ref]: committed on this branch since its merge base with [ref],
 * staged, modified or untracked. Fails with one message when [git] is missing, the project is not in a repository or
 * [ref] is not a commit there.
 */
internal fun changedFiles(
    git: Git,
    ref: String,
): Set<Path> {
    // A ref starting with '-' would be read as an option.
    if (ref.isBlank() || ref.startsWith("-")) throw GradleException("since must name a git ref, not '$ref'")
    val root = git.output("since = '$ref' needs the project to be in a git repository", "rev-parse", "--show-toplevel")
    git.output(
        "since = '$ref' is not a commit of this repository (fetch it in a shallow clone)",
        "rev-parse",
        "--verify",
        "--quiet",
        "$ref^{commit}",
    )
    val committed =
        git.output(
            "since = '$ref' has no merge base with HEAD (fetch more history in a clone)",
            "diff",
            "--no-relative",
            "--name-only",
            "-z",
            "$ref...HEAD",
        )
    val uncommitted = git(listOf("diff", "--no-relative", "--name-only", "-z", "HEAD")).getOrNull().orEmpty()
    return listOf(committed, uncommitted, git.untracked())
        .flatMap { it.split(Char(0)) }
        .filter(String::isNotEmpty)
        .mapTo(HashSet()) { Path.of(root.trim()).resolve(it).real() }
}

// --full-name and the top-level pathspec give repository-relative paths, as `diff` prints, from any directory.
internal fun Git.untracked(): String =
    invoke(listOf("ls-files", "--others", "--exclude-standard", "--full-name", "-z", "--", ":/")).getOrNull().orEmpty()

internal fun Git.output(
    failure: String,
    vararg args: String,
): String =
    invoke(args.toList()).getOrElse {
        val said = it.message.orEmpty()
        throw GradleException(if (said.isEmpty()) failure else "$failure; git says: $said")
    }

// A class is changed when the project file it was compiled from is, found as the report finds a survivor's source.
// With [byLines], a mutant must also lie on a line its file changed (see [changedLines]). A [mode] other than
// `changes` also names the test classes [tests] finds among the changed files.
@Suppress("LongParameterList")
internal fun changeScope(
    ref: String,
    git: Git,
    lookup: FileSourceLookup,
    byLines: Boolean = false,
    mode: SinceMode = SinceMode.CHANGES,
    tests: (Set<Path>) -> Set<String> = { emptySet() },
): ChangeScope {
    val files = changedFiles(git, ref)
    val lines = if (byLines) changedLines(git, ref) else null
    val changedTests = if (mode == SinceMode.CHANGES) emptySet() else tests(files)
    return ChangeScope(ref, lines?.let { it.rangesOf(lookup) }, mode, changedTests) { className, sourceFile ->
        lookup.sourcePath(className, sourceFile)?.real() in files
    }
}

private fun Map<Path, List<IntRange>>.rangesOf(lookup: FileSourceLookup): (String, String) -> List<IntRange> =
    { className, sourceFile ->
        lookup
            .sourcePath(className, sourceFile)
            ?.real()
            ?.let(::get)
            .orEmpty()
    }

internal fun MutKtTask.sinceChanges(testClasses: List<ClassFile> = emptyList()): ChangeScope? {
    val ref = since.orNull
    if (ref == null && sinceScope.isPresent) throw GradleException("sinceScope needs since: set it to a git ref")
    if (ref == null && sinceMode.isPresent) throw GradleException("sinceMode needs since: set it to a git ref")
    val lookup = FileSourceLookup(sourceDirs.files.map(File::toPath))
    val testLookup = FileSourceLookup(testSourceDirs.files.map(File::toPath))
    val git = processGit(projectDirectory.get().asFile)
    return ref?.let {
        changeScope(
            it,
            git,
            lookup,
            sinceByLines(),
            sinceSelection(),
        ) { files -> changedTests(testClasses, testLookup, files) }
    }
}
