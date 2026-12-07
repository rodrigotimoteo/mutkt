package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** A flavored build has no variant called debug: its only debug-build-type variant is used, or the choice is named. */
@Tag("agp")
class MutKtAndroidFlavorsTest {
    @TempDir
    lateinit var dir: File

    private val android get() = AndroidBuild(dir)

    @Test
    fun `the only debug variant of a flavored build is tested and announced`() {
        android.setUp(flavors("foss"))

        val result = android.runner("mutkt").build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        assertTrue(
            "MutKt tests variant fossDebug, the only debug variant; set `variant` to choose another" in result.output,
            result.output,
        )
    }

    @Test
    fun `several debug variants fail with the variants and the DSL line to set`() {
        android.setUp(flavors("foss", "play"))

        val output = android.runner().buildAndFail().output

        assertTrue(
            "MutKt found several debug variants (fossDebug, playDebug); variants with unit tests: " +
                "fossDebug, fossRelease, playDebug, playRelease. " +
                "Choose one in the build script, for example mutkt { variant = \"fossDebug\" }" in output,
            output,
        )
    }

    @Test
    fun `a debug variant the build disables is no candidate`() {
        android.setUp(
            flavors("foss", "play") +
                "\nandroidComponents { beforeVariants(selector().withName('playDebug')) { it.enable = false } }",
        )

        val result = android.runner("mutkt").build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        assertTrue("MutKt tests variant fossDebug, the only debug variant" in result.output, result.output)
    }

    @Test
    fun `the task graph check sees the unit-test task requested next to mutkt`() {
        android.setUp(
            flavors("foss") +
                "\ngradle.projectsEvaluated { gradle.taskGraph.whenReady { " +
                "println 'IN_GRAPH=' + tasks.getByName('mutkt').testTaskInGraph.get() } }" +
                "\ntasks.register('both') { dependsOn 'testFossDebugUnitTest', 'mutkt' }",
        )

        val both = android.runner("both").build().output
        val alone = android.runner("mutkt").build().output

        assertTrue("IN_GRAPH=true" in both, both)
        assertTrue("IN_GRAPH=false" in alone, alone)
    }

    @Test
    fun `a build that does not run the mutkt tasks leaves them unconfigured`() {
        val probe = "\ntasks.configureEach { if (name.startsWith('mutkt')) println 'CONFIGURED ' + name }"
        android.setUp(flavors("foss") + probe)

        val output = android.runner("help").build().output

        assertTrue("CONFIGURED" !in output, output)
    }

    @Test
    fun `a variant named in the DSL is used without an announcement`() {
        android.setUp(flavors("foss", "play") + "\nmutkt { variant = 'playDebug' }")

        val result = android.runner("mutkt").build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        assertTrue("the only debug variant" !in result.output, result.output)
    }

    private fun flavors(vararg names: String) =
        "${AndroidBuild.REPOSITORIES}\nandroid {\n    flavorDimensions 'store'\n    productFlavors {\n" +
            names.joinToString("") { "        $it { dimension 'store' }\n" } + "    }\n}"
}
