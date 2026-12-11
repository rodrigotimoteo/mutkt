package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.testing.FakeSourceLookup

abstract class ConsoleReportTestBase {
    @Suppress("LongParameterList")
    protected fun result(
        status: MutantStatus,
        className: String = "com.acme.Foo",
        method: String = "bar",
        line: Int? = 12,
        descriptor: String = "()V",
        operator: String = "negate-conditionals",
        coveredBy: List<String>? = null,
    ): MutantResult {
        val op = OperatorId(operator)
        val id = MutantId(op, className, method, descriptor, 0)
        return MutantResult(
            Mutant(
                id,
                op,
                className,
                method,
                descriptor,
                line,
                "negated if",
                className.substringAfterLast('.') + ".kt",
            ),
            status,
            coveredBy = coveredBy,
        )
    }

    protected fun render(
        report: MutationReport,
        lines: Map<Pair<String, Int>, String> = emptyMap(),
    ): String = StringBuilder().also { ConsoleReportWriter(it, FakeSourceLookup(lines)).write(report) }.toString()
}
