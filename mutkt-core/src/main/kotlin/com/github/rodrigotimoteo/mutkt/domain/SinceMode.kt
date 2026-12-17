package com.github.rodrigotimoteo.mutkt.domain

/** What a `since` run selects: mutants of the changed sources, of the tests that changed, or of either. */
public enum class SinceMode { CHANGES, TESTS, BOTH }
