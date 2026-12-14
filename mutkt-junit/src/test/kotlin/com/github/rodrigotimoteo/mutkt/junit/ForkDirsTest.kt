package com.github.rodrigotimoteo.mutkt.junit

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.writeText
import kotlin.time.Duration.Companion.seconds

class ForkDirsTest {
    @TempDir
    lateinit var tmp: Path

    private fun deadPid(): Long =
        ProcessBuilder(java(), "-version")
            .start()
            .also {
                it.waitFor()
            }.pid()

    private fun java() = Path.of(System.getProperty("java.home"), "bin", "java").toString()

    // What a JVM that is gone leaves: its lock file, which nobody holds.
    private fun abandoned(number: Int): Path =
        Files.createDirectory(tmp.resolve("mutkt-${deadPid()}-$number")).also {
            Files.createFile(it.resolve("owner.lock"))
        }

    private fun sweep(): Path = createForkDir(tmp).path.also(::deleteAbandonedForkDirs)

    @Test
    fun `a staging directory is named after its owner and goes away with its content`() {
        val dir = createForkDir(tmp)
        assertTrue(dir.path.name.startsWith("mutkt-${ProcessHandle.current().pid()}-"), dir.path.name)
        Files.createDirectory(dir.path.resolve("1")).resolve("native.so").writeText("x")

        dir.delete()
        dir.delete()

        assertEquals(emptyList<Path>(), tmp.listDirectoryEntries())
    }

    @Test
    fun `a staging directory is open to its owner only`() {
        val permissions = Files.getPosixFilePermissions(createForkDir(tmp).path)

        assertEquals("rwx------", PosixFilePermissions.toString(permissions))
    }

    @Test
    fun `abandoned directories are deleted with their content, own ones and others are kept`() {
        val gone = abandoned(1)
        gone.resolve("startup.properties").writeText("x")
        Files.createDirectory(gone.resolve("1")).resolve("native.so").writeText("x")
        val live = createForkDir(tmp).path
        val other = Files.createDirectory(tmp.resolve("mutkt-forked-by-someone"))
        // No lock file: nothing proves that its owner is gone.
        val unlocked = Files.createDirectory(tmp.resolve("mutkt-${deadPid()}-2"))

        deleteAbandonedForkDirs(live)

        assertEquals(setOf(live, other, unlocked), tmp.listDirectoryEntries().toSet())
    }

    // Anyone may have an owner.lock in a directory that happens to start with mutkt-.
    @Test
    fun `only directories named as MutKt names them are swept`() {
        val kept =
            listOf("mutkt-cache", "mutkt-12", "mutkt-cache-12-a", "mutkt-fork-cache").map {
                Files.createDirectory(tmp.resolve(it)).also { dir -> Files.createFile(dir.resolve("owner.lock")) }
            }
        val earlier = Files.createDirectory(tmp.resolve("mutkt-fork-${deadPid()}-123"))
        Files.createFile(earlier.resolve("owner.lock"))

        val own = sweep()

        assertEquals(kept.plusElement(own).toSet(), tmp.listDirectoryEntries().toSet())
    }

    // Another container sharing the directory: its pids name no process here.
    @Test
    fun `a directory whose owner holds the lock is kept although its pid is unknown, and deleted once it is gone`() {
        val owner =
            ProcessBuilder(
                java(),
                "-cp",
                System.getProperty("java.class.path"),
                "com.github.rodrigotimoteo.mutkt.junit.ForkDirOwner",
                tmp.toString(),
            ).redirectError(ProcessBuilder.Redirect.INHERIT)
                .start()
        try {
            val owned = awaitLockedDir(owner)
            val renamed = Files.move(owned, tmp.resolve("mutkt-${deadPid()}-1"))

            val first = sweep()

            assertTrue(Files.exists(renamed.resolve("owner.lock")))

            owner.destroyForcibly().waitFor()
            val second = sweep()

            assertEquals(setOf(first, second), tmp.listDirectoryEntries().toSet())
        } finally {
            owner.destroyForcibly()
        }
    }

    private fun awaitLockedDir(owner: Process): Path {
        val limit = System.nanoTime() + 30.seconds.inWholeNanoseconds
        while (owner.isAlive && System.nanoTime() < limit) {
            val dirs = tmp.listDirectoryEntries("mutkt-${owner.pid()}-*")
            dirs.firstOrNull { Files.exists(it.resolve("owner.lock")) }?.let { return it }
            Thread.sleep(20)
        }
        error("The owner made no locked directory")
    }

    @Test
    fun `a directory that cannot be deleted keeps its lock file, and the others are still deleted`() {
        val stuck = abandoned(1)
        val inside = Files.createDirectory(stuck.resolve("inside"))
        inside.resolve("file").writeText("x")
        val gone = (2..4).map(::abandoned)
        assertTrue(inside.toFile().setWritable(false))
        try {
            sweep()

            assertTrue(Files.exists(inside.resolve("file")))
            assertTrue(Files.exists(stuck.resolve("owner.lock")))
            assertEquals(emptyList<Path>(), gone.filter(Files::exists))
        } finally {
            inside.toFile().setWritable(true)
        }
    }

    @Test
    fun `a sweep that cannot list the temporary directory or tell the owner does not fail`() {
        val shared = Files.createDirectory(tmp.resolve("shared"))
        val own = createForkDir(shared)
        assertTrue(shared.toFile().setReadable(false))
        try {
            deleteAbandonedForkDirs(own.path)
        } finally {
            shared.toFile().setReadable(true)
        }
        own.delete()

        deleteAbandonedForkDirs(own.path)
    }

    // Windows names the owner DOMAIN\user, and a uid without a passwd entry has no name the JVM can find.
    @Test
    fun `the owner is told by a directory of this JVM, not by the user name property`() {
        val gone = abandoned(1)
        val name = System.setProperty("user.name", "?")
        try {
            sweep()

            assertTrue(Files.notExists(gone))
        } finally {
            System.setProperty("user.name", name)
        }
    }

    @Test
    fun `a link and a plain file named like an abandoned directory are kept, and a link's target is not followed`() {
        val target = Files.createDirectory(tmp.resolve("elsewhere"))
        Files.createFile(target.resolve("owner.lock"))
        target.resolve("precious.txt").writeText("x")
        val link = Files.createSymbolicLink(tmp.resolve("mutkt-${deadPid()}-1"), target)
        val file = Files.createFile(tmp.resolve("mutkt-${deadPid()}-2"))

        val own = sweep()

        assertEquals(setOf(target, link, file, own), tmp.listDirectoryEntries().toSet())
        assertTrue(Files.exists(target.resolve("precious.txt")))
    }
}
