package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.report.FileSourceLookup
import java.nio.file.Path

// A file outside the root has no repository path: GitHub could not place it. Real paths, so a symlinked workspace
// (macOS /tmp, a runner's work directory) still contains its sources.
internal fun repositoryPaths(
    lookup: FileSourceLookup,
    root: Path,
): (Mutant) -> String? {
    val base = root.real()
    return { mutant ->
        lookup
            .sourcePath(mutant.className, mutant.sourceFile)
            ?.real()
            ?.takeIf { it.startsWith(base) }
            ?.let { base.relativize(it).joinToString("/") }
    }
}

internal fun Path.real(): Path = runCatching { toRealPath() }.getOrElse { toAbsolutePath().normalize() }
