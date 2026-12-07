package com.github.rodrigotimoteo.mutkt.asm

// Plumbing kotlinc writes for suspend functions, property accessors and enum members; the rebuild does not mutate it.
private val Row.inGeneratedEnumMember get() = inClass("Color", "Dir") && inMethod("values", "valueOf", "getEntries")

// Getters kotlinc writes for the parity classes' properties: legacy rows on a getter that returns its own field.
private val Row.inGeneratedAccessor: Boolean
    get() {
        val getter =
            inMethod(*PROPERTY_GETTERS) &&
                inClass("Box", "Circle", "Num", "Pair2", "ParityNulls", "ParityReturns", "Point", "Square")
        return getter || inClass("ParityIdioms\$runIt\$done\$1") && inMethod("getContext")
    }

private val PROPERTY_GETTERS = arrayOf("getValue", "getR", "getV", "getA", "getB", "getX", "getY", "getS", "getSink")

private const val ENUM_MEMBER_REASON =
    "legacy mutates the members kotlinc generates for an enum; the rebuild skips them"

internal val PLUMBING_DEVIATIONS: List<Deviation> =
    listOf(
        legacyOnly("D18a", "empty-returns", ENUM_MEMBER_REASON) { it.inGeneratedEnumMember },
        legacyOnly("D18b", "non-void-method-calls", ENUM_MEMBER_REASON) { it.inGeneratedEnumMember },
        legacyOnly("D18c", "null-returns", ENUM_MEMBER_REASON) { it.inGeneratedEnumMember },
        legacyOnly(
            "D20a",
            "return-vals",
            "legacy mutates the getter kotlinc writes for a property; the rebuild skips it",
        ) {
            it.inGeneratedAccessor
        },
        legacyOnly(
            "D20b",
            "null-returns",
            "legacy mutates the getter kotlinc writes for a property; the rebuild skips it",
        ) {
            it.inGeneratedAccessor
        },
        legacyOnly(
            "D21",
            "constructor-calls",
            "legacy mutates the continuation constructed in a suspend function's prologue and by the create of " +
                "a suspend lambda (rows without a line); both are plumbing the rebuild skips",
        ) {
            it.line == -1 && it.inMethod("fetchTwice", "create")
        },
    )
