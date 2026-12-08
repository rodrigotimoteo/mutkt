package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class KilledByHintTest {
    private fun reason(
        killedBy: String,
        coveredBy: List<String>?,
        className: String = "demo.Calc",
    ): String? {
        val op = OperatorId("arithmetic")
        val id = MutantId(op, className, "add", "(II)I", 0)
        val mutant = Mutant(id, op, className, "add", "(II)I", 4, "x", "Calc.kt")
        val result = MutantResult(mutant, MutantStatus.KILLED, killedBy = killedBy, coveredBy = coveredBy)
        return statusReason(result.copy(killKind = KillKind.ASSERTION), "x", lineReached = false)
    }

    @Test
    fun `a kill by another test class names the mutated class's own test class that also reached it`() {
        assertEquals(
            "Killed by demo.MaxTest.picks() (assertion failed); also covered by demo.CalcTest",
            reason("demo.MaxTest.picks()", listOf("demo.MaxTest", "demo.CalcTest")),
        )
    }

    @Test
    fun `a kill by the mutated class's own test class, or a class nested in it, adds nothing`() {
        val covered = listOf("demo.AaaTest", "demo.CalcTest")

        assertEquals("Killed by demo.CalcTest.adds() (assertion failed)", reason("demo.CalcTest.adds()", covered))
        val nested = "demo.CalcTest\$Sums.adds()"
        assertEquals("Killed by $nested (assertion failed)", reason(nested, covered))
        assertEquals("Killed by demo.CalcTest (assertion failed)", reason("demo.CalcTest", covered))
    }

    @Test
    fun `Tests and Spec suffixes match, from a nested class or a file facade, in any package`() {
        val covered = listOf("demo.MaxTest", "other.CalcTests", "demo.CalcSpec", "demo.CalcTestUtils")

        assertEquals(
            "Killed by demo.MaxTest.picks() (assertion failed); also covered by other.CalcTests and demo.CalcSpec",
            reason("demo.MaxTest.picks()", covered, className = "demo.Calc\$Inner"),
        )
        assertEquals(
            "Killed by demo.MaxTest.picks() (assertion failed); also covered by other.CalcTests and demo.CalcSpec",
            reason("demo.MaxTest.picks()", covered, className = "demo.CalcKt"),
        )
    }

    @Test
    fun `no hint when the own test class did not reach the mutant or coverage is unknown`() {
        val only = listOf("demo.MaxTest")

        assertEquals("Killed by demo.MaxTest.picks() (assertion failed)", reason("demo.MaxTest.picks()", only))
        assertEquals("Killed by demo.MaxTest.picks() (assertion failed)", reason("demo.MaxTest.picks()", null))
        assertEquals("Killed by JVM exit 7 (assertion failed)", reason("JVM exit 7", only))
    }

    @Test
    fun `a kill that is not a test, such as a JVM exit, adds nothing`() {
        val covered = listOf("demo.MaxTest", "demo.CalcTest")

        assertEquals("Killed by JVM exit 7 (assertion failed)", reason("JVM exit 7", covered))
        assertEquals("Killed by OutOfMemoryError (assertion failed)", reason("OutOfMemoryError", covered))
    }

    @Test
    fun `a kill by a class whose name only starts with the own test class's name still gets the hint`() {
        assertEquals(
            "Killed by demo.CalcTestSlow.adds() (assertion failed); also covered by demo.CalcTest",
            reason("demo.CalcTestSlow.adds()", listOf("demo.CalcTestSlow", "demo.CalcTest")),
        )
    }

    @Test
    fun `a kill with a reason of its own shows it whole`() {
        val op = OperatorId("arithmetic")
        val mutant = Mutant(MutantId(op, "demo.Calc", "add", "(II)I", 0), op, "demo.Calc", "add", "(II)I", 4, "x")
        val reason = "Discovering demo.CalcTest failed: " + "x".repeat(5000)
        val result = MutantResult(mutant, MutantStatus.KILLED, reason, "demo.CalcTest", killKind = KillKind.EXCEPTION)

        assertEquals(reason, statusReason(result, "x", lineReached = false))
    }
}
