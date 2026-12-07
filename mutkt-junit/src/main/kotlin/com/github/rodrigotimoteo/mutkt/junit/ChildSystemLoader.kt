package com.github.rodrigotimoteo.mutkt.junit

import java.net.URL
import java.net.URLClassLoader
import java.nio.file.Path
import java.util.Collections
import java.util.Enumeration

private const val SERVICES = "META-INF/services/"
private const val HANDLER = ".Handler"

/**
 * A child JVM's system class loader (ADR 0014). Its classpath holds only MutKt's jars, so resource lookups
 * (`ClassLoader.getSystemResource*`, which ASM's `ClassReader(String)` uses) go to the current run's [project] loader
 * first, as the project's classpath is the system classpath under the test task; a mutated class reads as its mutated
 * bytes. Classes are not delegated: the JVM records the system loader as the initiating loader of a class it returns,
 * so a later `Class.forName` through it would get an earlier run's class. Service files stay hidden for the same
 * reason: the JDK loads the providers they name through this loader (`FileSystemProvider.installedProviders`).
 * The one class it does find in the [project] loader is a URL stream handler named by `java.protocol.handler.pkgs`
 * (`<package>.<protocol>.Handler`, as jimfs registers), which the JDK looks up here and keeps for the JVM's life: a
 * child that served one is not reused ([servedProjectClass]), so no later run gets an earlier run's handler.
 */
internal class ChildSystemLoader(
    parent: ClassLoader,
) : URLClassLoader(arrayOf(), parent) {
    // A child serves one run at a time; JUnitTestExecutor sets it for the run and clears it after.
    @Volatile var project: ClassLoader? = null

    @Volatile var servedProjectClass: Boolean = false
        private set

    override fun getResource(name: String): URL? = projectFor(name)?.getResource(name) ?: super.getResource(name)

    override fun getResources(name: String): Enumeration<URL> {
        val project = projectFor(name)?.getResources(name)?.toList().orEmpty()
        return Collections.enumeration((project + super.getResources(name).toList()).distinctBy(URL::toExternalForm))
    }

    override fun findClass(name: String): Class<*> {
        val handler =
            project?.takeIf { name.endsWith(HANDLER) }?.let {
                try {
                    it.loadClass(name)
                } catch (_: ClassNotFoundException) {
                    // Not a project class: a handler from an agent or library jar of this loader's own classpath.
                    null
                }
            }
        if (handler != null) servedProjectClass = true
        return handler ?: super.findClass(name)
    }

    private fun projectFor(name: String) = project.takeUnless { name.startsWith(SERVICES) }

    // The JVM adds the jar of an agent attached at run time (MockK, Byte Buddy) through this method of a custom
    // system loader; without it the attach fails.
    fun appendToClassPathForInstrumentation(path: String) = addURL(Path.of(path).toUri().toURL())
}

/** True when the child's system loader returned a project class, which the JVM keeps: the child must not be reused. */
internal fun servedProjectClass(): Boolean =
    (ClassLoader.getSystemClassLoader() as? ChildSystemLoader)?.servedProjectClass == true

// No-op outside a forked child, where the system loader is not MutKt's.
internal fun exposeToSystemLoader(project: ClassLoader?) {
    (ClassLoader.getSystemClassLoader() as? ChildSystemLoader)?.project = project
}
