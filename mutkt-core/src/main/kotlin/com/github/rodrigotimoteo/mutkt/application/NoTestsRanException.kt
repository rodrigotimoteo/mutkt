package com.github.rodrigotimoteo.mutkt.application

/** The baseline ran no test, so every mutant would be NO_COVERAGE; the caller adds why (engines, test filters). */
public class NoTestsRanException : IllegalStateException("No test ran in the baseline, so no mutant was scored")
