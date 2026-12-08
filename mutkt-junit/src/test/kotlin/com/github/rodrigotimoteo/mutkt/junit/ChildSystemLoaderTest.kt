package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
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

    private fun projectWith(classes: List<ClassFile>): URLClassLoader =
        URLClassLoader(
            arrayOf(writeClasses(Files.createDirectory(dir.resolve("project")), classes).toUri().toURL()),
            null,
        )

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
}
