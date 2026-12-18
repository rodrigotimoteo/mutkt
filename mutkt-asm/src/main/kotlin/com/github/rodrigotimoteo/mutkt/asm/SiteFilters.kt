package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.asm.filters.AssertionGuardFilter
import com.github.rodrigotimoteo.mutkt.asm.filters.BooleanSpillFilter
import com.github.rodrigotimoteo.mutkt.asm.filters.ComposeFilter
import com.github.rodrigotimoteo.mutkt.asm.filters.ContinuationFilter
import com.github.rodrigotimoteo.mutkt.asm.filters.InlineOnlyIdioms
import com.github.rodrigotimoteo.mutkt.asm.filters.InlinedClassFilter
import com.github.rodrigotimoteo.mutkt.asm.filters.InlinedFinallyFilter
import com.github.rodrigotimoteo.mutkt.asm.filters.ResumeMessageFilter
import com.github.rodrigotimoteo.mutkt.asm.filters.StringWhenFilter
import com.github.rodrigotimoteo.mutkt.asm.filters.SuspendMarkerFilter
import com.github.rodrigotimoteo.mutkt.asm.filters.SuspendUnitResultFilter
import com.github.rodrigotimoteo.mutkt.asm.filters.UnlinedFilter
import com.github.rodrigotimoteo.mutkt.asm.filters.WhenMappingsFilter

/** Every site filter that needs only the method; they are independent, so their order does not matter. */
internal object SiteFilters {
    val all: List<SiteFilter> =
        listOf(
            AssertionGuardFilter,
            BooleanSpillFilter,
            ComposeFilter,
            ContinuationFilter,
            InlineOnlyIdioms,
            InlinedClassFilter,
            InlinedFinallyFilter,
            ResumeMessageFilter,
            StringWhenFilter,
            SuspendMarkerFilter,
            SuspendUnitResultFilter,
            UnlinedFilter,
            WhenMappingsFilter,
        )
}
