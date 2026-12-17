package com.github.rodrigotimoteo.mutkt.junit.fork

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.URLClassLoader

class DirtyChildTest {
    private val killed = Outcome.Killed("CalcTest.adds", KillKind.ASSERTION)

    private fun dirty(outcome: Outcome) = ForkReply.Result(outcome, 1, dirty = true)

    @Test
    fun `a kill by a dirty child may be a leftover, a kill by a clean one is not`() {
        assertTrue(dirty(killed).mayBeLeftover())
        assertFalse(ForkReply.Result(killed, 1).mayBeLeftover())
        assertFalse(dirty(killed).keepsChild(reused = true))
        // A fresh child holds no earlier run, so its own result stands.
        assertTrue(dirty(killed).keepsChild(reused = false))
    }

    @Test
    fun `no other result of a dirty child is rerun`() {
        listOf(Outcome.Survived, Outcome.NoTests, Outcome.LoadError("java.lang.VerifyError"), Outcome.Timeout)
            .forEach { assertFalse(dirty(it).mayBeLeftover(), "$it") }
        assertTrue(dirty(Outcome.Survived).keepsChild(reused = true))
    }

    @Test
    fun `with no earlier loader nothing is collected`() {
        var collections = 0
        assertFalse(EarlierLoaders { collections++ }.anyReachable())
        assertEquals(0, collections)
    }

    @Test
    fun `a loader still held after a collection is reachable`() {
        var collections = 0
        val loader = URLClassLoader(arrayOf())
        val earlier = EarlierLoaders { collections++ }.apply { add(loader) }
        assertTrue(earlier.anyReachable())
        // The second collection is for a soft reference, which survives a collection that sees it newly used.
        assertEquals(2, collections)
        loader.close()
    }

    @Test
    fun `a loader nothing holds is gone after the collection`() {
        val earlier = EarlierLoaders().apply { add(URLClassLoader(arrayOf())) }
        assertFalse(earlier.anyReachable())
    }

    @Test
    @Suppress("ExplicitGarbageCollectionCall")
    fun `adding a loader drops the ones already collected`() {
        val earlier = EarlierLoaders().apply { add(URLClassLoader(arrayOf())) }
        System.gc()
        val loader = URLClassLoader(arrayOf())
        earlier.add(loader)
        assertEquals(1, earlier.tracked)
        loader.close()
    }

    @Test
    fun `a cache that cannot be read or cleared is left alone`() {
        clearAnnotationCache { "not a map" }
        clearAnnotationCache { java.util.Collections.unmodifiableMap(mapOf(1 to 2)) }
        clearAnnotationCache { throw SecurityException() }
        clearAnnotationCache { throw NoSuchFieldException() }
    }
}
