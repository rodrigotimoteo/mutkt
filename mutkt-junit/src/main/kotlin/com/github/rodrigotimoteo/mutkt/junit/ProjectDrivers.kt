package com.github.rodrigotimoteo.mutkt.junit

import java.net.URLClassLoader
import java.nio.file.Path
import java.sql.Driver
import java.sql.DriverManager
import java.util.ServiceLoader
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.function.Consumer

private const val DRIVER_SERVICE = "META-INF/services/java.sql.Driver"

// The JDBC drivers of one run. Created, it loads the drivers its loader's service files name (each registers itself as
// its class initialises); closed, it deregisters them, so DriverManager does not keep the run's loader alive. The run's
// project loader defines its own copy: DriverManager lets only a class whose loader sees a driver deregister it. JDK
// classes only, as that loader may lack the Kotlin stdlib. The first run of a JVM has no copy (see [JdbcDrivers]): its
// drivers are DriverManager's own and stay registered, with that run's loader, until the JVM ends.
internal class ProjectDrivers(
    failed: Consumer<String>?,
) : AutoCloseable {
    init {
        // As DriverManager does, the lookup ends at the first driver that fails to load; the failure is only reported.
        @Suppress("TooGenericExceptionCaught")
        try {
            val providers = ServiceLoader.load(Driver::class.java, javaClass.classLoader).stream().iterator()
            while (providers.hasNext()) providers.next().get()
        } catch (e: Throwable) {
            failed?.accept("Stopped loading the JDBC drivers of $DRIVER_SERVICE at one that cannot load: $e")
        }
    }

    override fun close() {
        val drivers = DriverManager.getDrivers()
        while (drivers.hasMoreElements()) {
            val driver = drivers.nextElement()
            if (driver.javaClass.classLoader === javaClass.classLoader) DriverManager.deregisterDriver(driver)
        }
    }
}

/**
 * The JDBC drivers of one executor's runs. DriverManager reads the driver service files once per JVM, through the
 * context loader of that moment, and gives a caller only the drivers its loader can see, so it finds no driver in a run
 * after the one that made it read them. The first run leaves the lookup to DriverManager; each later run defines
 * [ProjectDrivers] in its loader, unless the [classpath] declares no driver or the project has a class of that name
 * (MutKt testing itself). Only the first load failure is reported.
 */
internal class JdbcDrivers(
    classpath: List<Path>,
    projectClasses: Set<String>,
) {
    private val helper: Pair<String, ByteArray>? =
        URLClassLoader(classpath.map { it.toUri().toURL() }.toTypedArray(), null).use { found ->
            val name = ProjectDrivers::class.java.name
            val own = name in projectClasses || found.findResource(name.replace('.', '/') + ".class") != null
            if (own || found.findResource(DRIVER_SERVICE) == null) null else name to helperBytes()
        }
    private val runs = AtomicInteger()
    private val reported = AtomicBoolean()

    // The class a new run's loader must define: none for the first run or when no driver needs reloading.
    fun forRun(): Map<String, ByteArray> = helper?.takeIf { runs.getAndIncrement() > 0 }?.let { mapOf(it) }.orEmpty()

    // Loads the drivers of [loader] when it defines ProjectDrivers (forRun); closing deregisters them.
    fun open(
        loader: MutantClassLoader,
        failed: (String) -> Unit,
    ): AutoCloseable {
        val name = helper?.first?.takeIf(loader::defines) ?: return AutoCloseable {}
        val report = Consumer<String> { if (reported.compareAndSet(false, true)) failed(it) }
        return loader.loadClass(name).getConstructor(Consumer::class.java).newInstance(report) as AutoCloseable
    }
}

private fun helperBytes(): ByteArray =
    ProjectDrivers::class.java.let { type ->
        checkNotNull(type.getResourceAsStream("${type.simpleName}.class")) { "MutKt's ${type.name} is missing" }
            .use { it.readBytes() }
    }
