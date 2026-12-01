package com.github.rodrigotimoteo.mutkt.junit

import java.net.URL
import java.net.URLClassLoader
import java.nio.file.Path
import java.util.Collections
import java.util.Enumeration

private const val SERVICES = "META-INF/services/"

/**
 * A child JVM's system class loader (ADR 0014). Its classpath holds only MutKt's jars, so resource lookups
 * (`ClassLoader.getSystemResource*`, which ASM's `ClassReader(String)` uses) go to the current run's [project] loader
 * first, as the project's classpath is the system classpath under the test task; a mutated class reads as its mutated
 * bytes. Classes are not delegated: the JVM records the system loader as the initiating loader of a class it returns,
 * so a later `Class.forName` through it would get an earlier run's class. Service files stay hidden for the same
 * reason: the JDK loads the providers they name through this loader (`FileSystemProvider.installedProviders`).
 */
internal class ChildSystemLoader(
    parent: ClassLoader,
) : URLClassLoader(arrayOf(), parent) {
    // A child serves one run at a time; JUnitTestExecutor sets it for the run and clears it after.
    @Volatile var project: ClassLoader? = null

    override fun getResource(name: String): URL? = projectFor(name)?.getResource(name) ?: super.getResource(name)

    override fun getResources(name: String): Enumeration<URL> {
        val project = projectFor(name)?.getResources(name)?.toList().orEmpty()
        return Collections.enumeration((project + super.getResources(name).toList()).distinctBy(URL::toExternalForm))
    }

    private fun projectFor(name: String) = project.takeUnless { name.startsWith(SERVICES) }

    // The JVM adds the jar of an agent attached at run time (MockK, Byte Buddy) through this method of a custom
    // system loader; without it the attach fails.
    fun appendToClassPathForInstrumentation(path: String) = addURL(Path.of(path).toUri().toURL())
}

// No-op outside a forked child, where the system loader is not MutKt's.
internal fun exposeToSystemLoader(project: ClassLoader?) {
    (ClassLoader.getSystemClassLoader() as? ChildSystemLoader)?.project = project
}
