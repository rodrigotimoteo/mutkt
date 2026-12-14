@file:OptIn(ExperimentalPathApi::class)

package com.github.rodrigotimoteo.mutkt.junit

import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.nio.file.attribute.UserPrincipal
import java.util.concurrent.ThreadLocalRandom
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

// Short names: the children's java.io.tmpdir is below, and macOS limits a unix socket path to about 104 bytes.
private const val PREFIX = "mutkt-"
private const val SUFFIXES = 1_679_616
private const val RADIX = 36
private const val LOCK = "owner.lock"

// Also the earlier mutkt-fork-<pid>- names.
private val STAGING_NAME = Regex("""$PREFIX(fork-)?\d+-.+""")

private fun ownPrefix() = "$PREFIX${ProcessHandle.current().pid()}-"

/** A staging directory of this JVM, which holds [lock] on its lock file for as long as the directory is in use. */
internal class ForkDir(
    val path: Path,
    private val lock: FileChannel,
) {
    /** Best effort: what cannot be deleted now is left, unlocked, to a later run's sweep. */
    fun delete() {
        try {
            path.deleteHolding(lock)
        } catch (_: IOException) {
            // Already deleted, or holding a file that cannot be: no reason to fail the run.
        }
    }
}

/** A new, locked staging directory in [tmp]; none is left behind when it cannot be locked. */
internal fun createForkDir(tmp: Path = Path.of(System.getProperty("java.io.tmpdir"))): ForkDir {
    val dir = createShortDirectory(tmp)
    // Without its lock file no sweep would ever delete the directory.
    return runCatching { ForkDir(dir, dir.createLockFile()) }
        .onFailure { failure -> runCatching { dir.deleteRecursively() }.onFailure(failure::addSuppressed) }
        .getOrThrow()
}

// Not createTempDirectory, whose random suffix has up to 20 digits; the permissions are the ones it sets.
private fun createShortDirectory(tmp: Path): Path {
    val posix = "posix" in tmp.fileSystem.supportedFileAttributeViews()
    val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
    while (true) {
        val suffix = ThreadLocalRandom.current().nextInt(SUFFIXES).toString(RADIX)
        try {
            val dir = tmp.resolve(ownPrefix() + suffix)
            return if (posix) Files.createDirectory(dir, ownerOnly) else Files.createDirectory(dir)
        } catch (_: FileAlreadyExistsException) {
            // Taken: draw again.
        }
    }
}

// Locked under another name first: a sweep must never see the lock file before its owner holds it.
private fun Path.createLockFile(): FileChannel {
    val unnamed = resolve("$LOCK.new")
    val channel = FileChannel.open(unnamed, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
    return runCatching {
        channel.lock()
        Files.move(unnamed, resolve(LOCK), StandardCopyOption.ATOMIC_MOVE)
        channel
    }.onFailure { channel.close() }.getOrThrow()
}

internal fun Lazy<ForkDir>.deleteIfCreated() {
    if (isInitialized()) value.delete()
}

/**
 * Deletes the staging directories beside [own] whose owner is gone: a daemon that was killed ran no shutdown hook. A
 * free lock is the proof, as a pid says nothing about an owner in another container. Only real directories of the user
 * that owns [own]: a link must not lead the deletion elsewhere. Best effort, one directory at a time, and never
 * throws: leftovers of another run are no reason to fail this one.
 */
internal fun deleteAbandonedForkDirs(own: Path) {
    runCatching {
        // Not the user.name property: it never matches an owner named DOMAIN\user, or a uid without a passwd entry.
        val user = Files.getOwner(own)
        // This JVM's are never opened: closing any channel of a file drops all the process's POSIX locks on it.
        val ownPrefix = ownPrefix()
        own.parent
            .listDirectoryEntries("$PREFIX*")
            .filter { STAGING_NAME.matches(it.name) && !it.name.startsWith(ownPrefix) }
            .forEach { it.deleteIfAbandonedBy(user) }
    }
}

private fun Path.deleteIfAbandonedBy(user: UserPrincipal) {
    try {
        if (isDirectoryOf(user)) takeLock()?.let(::deleteHolding)
    } catch (_: IOException) {
        // No lock file, vanished (another run's sweep) or not deletable: no reason to fail this run.
    }
}

private fun Path.isDirectoryOf(user: UserPrincipal): Boolean =
    Files.isDirectory(this, LinkOption.NOFOLLOW_LINKS) && Files.getOwner(this, LinkOption.NOFOLLOW_LINKS) == user

// Null while another holds it.
private fun Path.takeLock(): FileChannel? {
    val channel = FileChannel.open(resolve(LOCK), StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)
    var taken = false
    try {
        taken = channel.tryLock() != null
    } catch (_: OverlappingFileLockException) {
        // Another sweep of this JVM is deleting it.
    } finally {
        if (!taken) channel.close()
    }
    return channel.takeIf { taken }
}

// The lock file goes last, so a deletion that stops half way can still be taken up by a later sweep. It is closed
// before it is deleted, as Windows keeps an open file.
private fun Path.deleteHolding(lock: FileChannel) {
    lock.use {
        val content = listDirectoryEntries().filterNot { entry -> entry.name == LOCK }
        content.forEach { entry -> entry.deleteRecursively() }
    }
    deleteRecursively()
}
