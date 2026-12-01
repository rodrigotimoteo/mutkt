package com.github.rodrigotimoteo.mutkt.junit.fork

/** A child that reported a failure of its own ([ForkReply.Failed]) before it exited. */
internal class ChildFailed(
    failure: IllegalStateException,
) : IllegalStateException(failure.message, failure.cause)
