package com.github.rodrigotimoteo.mutkt.junit.fork

import java.lang.management.ManagementFactory
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentLinkedQueue

private const val METASPACE_LIMIT_BYTES = 512L * 1024 * 1024
private const val LIMIT_PERCENT = 75
private const val PERCENT = 100

/** Used memory of a child JVM in bytes; [metaspaceMax] and [heapMax] are negative when there is no maximum. */
internal data class MemoryUse(
    val metaspace: Long,
    val metaspaceMax: Long,
    val heapUsed: Long,
    val heapMax: Long,
) {
    val overLimit: Boolean
        get() = metaspace > metaspaceLimit || (heapMax > 0 && heapUsed * PERCENT > heapMax * LIMIT_PERCENT)

    // A MaxMetaspaceSize at or below the fixed limit would end in an OutOfMemoryError before the limit is reached.
    private val metaspaceLimit: Long
        get() =
            when {
                metaspaceMax > 0 -> minOf(METASPACE_LIMIT_BYTES, metaspaceMax * LIMIT_PERCENT / PERCENT)
                else -> METASPACE_LIMIT_BYTES
            }
}

// A run's class loader stays reachable while a library thread or static holds it (connection pools, timers), so a
// reused child grows with every run. Collecting only when a reading is over the limit keeps the other runs fast.
// Under -XX:+DisableExplicitGC the second reading still counts garbage: children retire early, which costs only speed.
@Suppress("ExplicitGarbageCollectionCall")
internal fun needsRetirement(read: () -> MemoryUse = ::memoryUse): Boolean =
    read().overLimit &&
        run {
            System.gc()
            read().overLimit
        }

/**
 * The class loaders of earlier runs. While one is reachable, a test that looks through the heap sees that run's classes
 * and instances beside its own, and can fail for no fault of the mutant.
 */
internal class EarlierLoaders(
    private val collect: () -> Unit = System::gc,
) {
    private val loaders = ConcurrentLinkedQueue<WeakReference<ClassLoader>>()

    fun add(loader: ClassLoader) {
        // A baseline and an in-process executor never ask anyReachable, so dead references are dropped here too.
        loaders.removeIf { it.refersTo(null) }
        loaders.add(WeakReference(loader))
    }

    internal val tracked: Int get() = loaders.size

    /** True when one outlives a collection, which is only run while one has not been collected yet. */
    fun anyReachable(): Boolean {
        // refersTo, as get() would hold the loader strongly for the collection that follows.
        loaders.removeIf { it.refersTo(null) }
        if (loaders.isNotEmpty()) {
            clearAnnotationCache()
            collect()
            loaders.removeIf { it.refersTo(null) }
            // A soft reference survives a collection that sees it used since the one before, so one more clears it.
            if (loaders.isNotEmpty()) {
                collect()
                loaders.removeIf { it.refersTo(null) }
            }
        }
        return loaders.isNotEmpty()
    }
}

// A child runs the tests on its own copy of JUnit's commons (see LauncherApiLoader), whose static cache is keyed by
// annotation types of each run's loader and would hold every one. A JUnit without that field leaves them held: the
// child then reads as dirty, which costs only speed. So does any other failure here, which must not end the fork loop.
@Suppress("SwallowedException", "TooGenericExceptionCaught")
internal fun clearAnnotationCache(read: () -> Any? = ::annotationCache) {
    try {
        (read() as? MutableMap<*, *>)?.clear()
    } catch (e: ReflectiveOperationException) {
        // No such class or field here.
    } catch (e: RuntimeException) {
        // The field cannot be opened, or the cache cannot be cleared.
    }
}

private fun annotationCache(): Any? =
    Class
        .forName("org.junit.platform.commons.util.AnnotationUtils")
        .getDeclaredField("repeatableAnnotationContainerCache")
        .apply { isAccessible = true }
        .get(null)

internal fun memoryUse(): MemoryUse {
    val heap = ManagementFactory.getMemoryMXBean().heapMemoryUsage
    val metaspace = ManagementFactory.getMemoryPoolMXBeans().first { it.name == "Metaspace" }.usage
    return MemoryUse(metaspace.used, metaspace.max, heap.used, heap.max)
}
