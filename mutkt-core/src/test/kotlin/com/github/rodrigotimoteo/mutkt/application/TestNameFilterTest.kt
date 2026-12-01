package com.github.rodrigotimoteo.mutkt.application

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class TestNameFilterTest {
    @Test
    fun `no patterns accept every class and test`() {
        val filter = TestNameFilter()

        assertTrue(filter.mayIncludeClass("demo.CalcTest"))
        assertTrue(filter.acceptsTest("demo.CalcTest", "adds"))
    }

    @Test
    fun `a class pattern selects the class and all its tests, with a star that crosses dots`() {
        val filter = TestNameFilter(includes = listOf("demo.*Test"))

        assertTrue(filter.mayIncludeClass("demo.sub.CalcTest"))
        assertTrue(filter.acceptsTest("demo.sub.CalcTest", "adds"))
        // A method named like *Test could still complete the pattern, as in Gradle.
        assertTrue(filter.mayIncludeClass("demo.CalcTests"))
        assertFalse(filter.acceptsTest("demo.CalcTests", "adds"))
        assertFalse(filter.mayIncludeClass("other.CalcTest"))
    }

    @Test
    fun `a method pattern may include its class but accepts only that method`() {
        val filter = TestNameFilter(includes = listOf("demo.CalcTest.adds"))

        assertTrue(filter.mayIncludeClass("demo.CalcTest"))
        assertFalse(filter.mayIncludeClass("demo.CalcTestX"))
        assertTrue(filter.acceptsTest("demo.CalcTest", "adds"))
        assertFalse(filter.acceptsTest("demo.CalcTest", "positive"))
    }

    @Test
    fun `a pattern that starts with an upper-case letter matches the class name without its package`() {
        val filter = TestNameFilter(includes = listOf("CalcTest"), excludes = listOf("Screenshot*"))

        assertTrue(filter.mayIncludeClass("demo.CalcTest"))
        assertFalse(filter.mayIncludeClass("demo.ScreenshotTest"))
        assertTrue(TestNameFilter(includes = listOf("CalcTest.adds")).acceptsTest("demo.CalcTest", "adds"))
    }

    @Test
    fun `an excluded class is never included and an excluded method leaves the rest of its class`() {
        val filter = TestNameFilter(excludes = listOf("demo.ScreenshotTest", "*CalcTest.unrelated"))

        assertFalse(filter.mayIncludeClass("demo.ScreenshotTest"))
        assertTrue(filter.mayIncludeClass("demo.CalcTest"))
        assertTrue(filter.acceptsTest("demo.CalcTest", "adds"))
        assertFalse(filter.acceptsTest("demo.CalcTest", "unrelated"))
    }

    @Test
    fun `excludes win over includes`() {
        val filter = TestNameFilter(includes = listOf("demo.*"), excludes = listOf("demo.CalcTest"))

        assertFalse(filter.mayIncludeClass("demo.CalcTest"))
        assertFalse(filter.acceptsTest("demo.CalcTest", "adds"))
    }

    @Test
    fun `a test of a nested class follows the patterns of its enclosing classes`() {
        val include = TestNameFilter(includes = listOf("demo.OuterTest"))
        val exclude = TestNameFilter(excludes = listOf("demo.OuterTest"))

        assertTrue(include.acceptsTest("demo.OuterTest\$Inner", "runs", listOf("demo.OuterTest")))
        assertFalse(exclude.acceptsTest("demo.OuterTest\$Inner", "runs", listOf("demo.OuterTest")))
        assertFalse(include.acceptsTest("demo.OtherTest\$Inner", "runs", listOf("demo.OtherTest")))
    }

    @Test
    fun `a nested class may be included by a pattern on its enclosing class, and the other way round`() {
        assertTrue(TestNameFilter(listOf("demo.OuterTest")).mayIncludeClass("demo.OuterTest\$Inner"))
        assertTrue(TestNameFilter(listOf("OuterTest.adds")).mayIncludeClass("demo.OuterTest\$Inner"))
        assertTrue(TestNameFilter(listOf("demo.OuterTest\$Inner.adds")).mayIncludeClass("demo.OuterTest"))
        assertFalse(TestNameFilter(listOf("demo.OtherTest")).mayIncludeClass("demo.OuterTest\$Inner"))
    }

    @Test
    fun `a method pattern on the enclosing class selects that method of a nested class`() {
        val filter = TestNameFilter(listOf("OuterTest.adds"))

        assertTrue(filter.acceptsTest("demo.OuterTest\$Inner", "adds", listOf("demo.OuterTest")))
        assertFalse(filter.acceptsTest("demo.OuterTest\$Inner", "other", listOf("demo.OuterTest")))
    }

    @Test
    fun `only the star is a wildcard`() {
        val filter = TestNameFilter(includes = listOf("demo.Outer\$Static", "demo.A+Test"))

        assertTrue(filter.mayIncludeClass("demo.Outer\$Static"))
        assertTrue(filter.mayIncludeClass("demo.A+Test"))
        assertFalse(filter.mayIncludeClass("demo.AATest"))
    }

    @Test
    fun `a test without a method is matched by its class`() {
        val filter = TestNameFilter(includes = listOf("demo.SpecTest"))

        assertTrue(filter.acceptsTest("demo.SpecTest", null))
        assertFalse(filter.acceptsTest("demo.OtherSpec", null))
    }

    @Test
    fun `blank patterns are rejected`() {
        assertThrows<IllegalArgumentException> { TestNameFilter(includes = listOf(" ")) }
        assertThrows<IllegalArgumentException> { TestNameFilter(excludes = listOf("")) }
    }
}
