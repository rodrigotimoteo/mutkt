package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.work.DisableCachingByDefault

/** `mutkt` on Android: AGP's `toGet` fills these two lists, which [classesDirs] reads. */
@DisableCachingByDefault(because = "The result is a console report; tests run in forked JVMs")
internal abstract class MutKtAndroidTask : MutKtTask() {
    // Tracked through classesDirs.
    @get:Internal
    abstract val classJars: ListProperty<RegularFile>

    @get:Internal
    abstract val classDirectories: ListProperty<Directory>

    // Failure hints only, so not inputs.
    @get:Internal
    abstract val buildDirectory: DirectoryProperty

    // Named in the report only; a different variant has different classes, which are inputs.
    @get:Internal
    abstract val variant: Property<String>

    // Set when the task graph is ready; unset when the build did not run the graph callback.
    @get:Internal
    abstract val testTaskInGraph: Property<Boolean>
}
