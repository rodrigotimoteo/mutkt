package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.lang.ref.WeakReference
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path

class ChildSystemLoaderTest {
    @TempDir
    lateinit var dir: Path

    private val handler =
        compileKotlin(
            """
            package fake.proto

            class Handler : java.net.URLStreamHandler() {
                override fun openConnection(url: java.net.URL): java.net.URLConnection = error("unused")
            }
            """.trimIndent(),
        ).map { ClassFile(it.key, it.value) }

    private fun projectWith(
        classes: List<ClassFile>,
        services: Map<String, String> = emptyMap(),
    ): URLClassLoader {
        val root = writeClasses(Files.createDirectory(dir.resolve("project")), classes)
        services.forEach { (service, content) ->
            Files.writeString(Files.createDirectories(root.resolve("META-INF/services")).resolve(service), content)
        }
        return URLClassLoader(arrayOf(root.toUri().toURL()), null)
    }

    @Test
    fun `a handler in the project is served from it, and the loader remembers`() {
        val loader = ChildSystemLoader(ClassLoader.getPlatformClassLoader())
        loader.project = projectWith(handler)

        val served = loader.loadClass("fake.proto.Handler")

        assertEquals(loader.project, served.classLoader)
        assertTrue(loader.servedProjectClass)
    }

    @Test
    fun `a handler that only the loader's own classpath has is found when the project has none`() {
        val loader = ChildSystemLoader(ClassLoader.getPlatformClassLoader())
        loader.appendToClassPathForInstrumentation(
            writeClasses(Files.createDirectory(dir.resolve("agent")), handler).toString(),
        )
        loader.project = projectWith(emptyList())

        assertEquals(loader, loader.loadClass("fake.proto.Handler").classLoader)
        assertFalse(loader.servedProjectClass)
    }

    @Test
    fun `a missing handler is still a ClassNotFoundException`() {
        val loader = ChildSystemLoader(ClassLoader.getPlatformClassLoader())
        loader.project = projectWith(emptyList())

        assertThrows<ClassNotFoundException> { loader.loadClass("fake.proto.Handler") }
    }

    @Test
    fun `only the FileSystemProvider service file of the project is shown`() {
        val loader = ChildSystemLoader(ClassLoader.getPlatformClassLoader())
        loader.project =
            projectWith(
                emptyList(),
                mapOf(
                    "other.Service" to "fake.Other\n",
                    "java.nio.file.spi.FileSystemProvider" to "fake.Provider\n",
                ),
            )

        assertNull(loader.getResource("META-INF/services/other.Service"))
        assertNotNull(loader.getResource("META-INF/services/java.nio.file.spi.FileSystemProvider"))
    }

    @Test
    fun `a project class that no provider file names and is not a handler is not served`() {
        val loader = ChildSystemLoader(ClassLoader.getPlatformClassLoader())
        loader.project =
            projectWith(
                compileKotlin("package fake\n\nclass Plain").map { ClassFile(it.key, it.value) },
                mapOf("java.nio.file.spi.FileSystemProvider" to "fake.Provider\n"),
            )

        assertThrows<ClassNotFoundException> { loader.loadClass("fake.Plain") }
        assertFalse(loader.servedProjectClass)
    }

    // A loader still held reads as an earlier run's leftover, and every later kill in the child is rerun.
    @Test
    @Suppress("ExplicitGarbageCollectionCall")
    fun `a finished run's loader is not held after a class the loader did not have`() {
        val loader = ChildSystemLoader(ClassLoader.getPlatformClassLoader())
        var project: URLClassLoader? = projectWith(emptyList())
        val finished = WeakReference(project)
        loader.project = project
        assertThrows<ClassNotFoundException> { loader.loadClass("fake.Missing") }

        loader.project = null
        project = null
        // One collection is a request, not a promise.
        repeat(GC_ATTEMPTS) { if (finished.get() != null) System.gc() }

        assertNull(finished.get())
    }

    private companion object {
        const val GC_ATTEMPTS = 20
    }
}
