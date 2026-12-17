package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.MutantGenerator
import com.github.rodrigotimoteo.mutkt.application.port.SourceLookup
import com.github.rodrigotimoteo.mutkt.domain.Mutant

// A file by its package and name: two files of one name may sit in different packages.
internal data class Place(
    val packageName: String,
    val file: String,
)

internal fun place(
    className: String,
    file: String,
) = Place(className.substringBeforeLast('.', ""), file)

internal fun Mutant.place() = sourceFile?.let { place(className, it) }

/** The source text of each file of [targets], read once for every rule that looks at source. */
internal fun textsOf(
    targets: List<ClassFile>,
    generator: MutantGenerator,
    sources: SourceLookup,
): Map<Place, String> =
    targets
        .mapNotNull { target -> generator.sourceFile(target)?.let { place(target.name, it) to target.name } }
        .distinctBy { it.first }
        .mapNotNull { (place, className) -> sources.sourceText(className, place.file)?.let { place to it } }
        .toMap()
