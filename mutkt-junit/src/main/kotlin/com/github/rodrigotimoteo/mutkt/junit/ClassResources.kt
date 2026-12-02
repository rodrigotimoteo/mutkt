package com.github.rodrigotimoteo.mutkt.junit

import java.net.URL
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap

// The URLs of the class files a MutantClassLoader defines. A test that reads its own bytecode must see the definition
// loadClass gives, never a parent copy, and libraries resolve the URL with Paths.get(url.toURI()), so it is a real one:
// the classpath's own [original] when its bytes are the definition, else a copy staged under its resource name (a
// mutant, a probed class, a class that is not on the classpath). Staged copies are deleted by [close].
internal class ClassResources(
    private val definitions: Map<String, ByteArray>,
    private val original: (String) -> URL?,
) : AutoCloseable {
    private val urls = ConcurrentHashMap<String, URL>()
    private val staging = lazy { Files.createTempDirectory("mutkt-resources") }

    @Volatile private var closed = false

    /** The URL of the class file [resource] (`a/b/C.class`), whose definition is [definitions] of [className]. */
    fun url(
        resource: String,
        className: String,
    ): URL =
        urls.computeIfAbsent(resource) {
            val bytes = definitions.getValue(className)
            original(resource)?.takeIf { url -> url.readBytes().contentEquals(bytes) } ?: stage(resource, bytes)
        }

    private fun URL.readBytes() = openConnection().apply { useCaches = false }.getInputStream().use { it.readBytes() }

    private fun stage(
        resource: String,
        bytes: ByteArray,
    ): URL {
        check(!closed) { "Class loader is closed, cannot stage $resource" }
        val file = staging.value.resolve(resource)
        Files.createDirectories(file.parent)
        return Files.write(file, bytes).toUri().toURL()
    }

    override fun close() {
        closed = true
        if (staging.isInitialized()) staging.value.toFile().deleteRecursively()
    }
}
