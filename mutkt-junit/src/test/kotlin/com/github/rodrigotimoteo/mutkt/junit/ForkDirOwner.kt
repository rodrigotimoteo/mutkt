@file:JvmName("ForkDirOwner")

package com.github.rodrigotimoteo.mutkt.junit

import java.nio.file.Path

/** Stands in for another run: owns a staging directory in `args[0]` until its input ends. */
internal fun main(args: Array<String>) {
    val dir = createForkDir(Path.of(args[0]))
    System.`in`.read()
    dir.delete()
}
