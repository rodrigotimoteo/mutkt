package com.github.rodrigotimoteo.mutkt.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

// A test engine jar on the plugin's classpath joins the buildscript classpath of every build that applies it, so a
// build that locks that classpath fails at configuration with "not part of the dependency lock state".
private val testEnginePrefixes = listOf("junit-", "hamcrest", "opentest4j", "apiguardian")

class PluginClasspathTest {
    @Test
    fun `the plugin brings no test engine jars to the build that applies it`() {
        val metadata = Properties()
        // Written from the jar and runtimeClasspath, the dependencies the published plugin declares.
        checkNotNull(javaClass.getResourceAsStream("/plugin-under-test-metadata.properties")).use(metadata::load)
        val names = metadata.getProperty("implementation-classpath").split(File.pathSeparator).map { File(it).name }
        assertEquals(emptyList<String>(), names.filter { name -> testEnginePrefixes.any(name::startsWith) })
    }
}
