package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.gradle.AndroidBuild.Companion.BUILT_IN_KOTLIN
import com.github.rodrigotimoteo.mutkt.gradle.AndroidBuild.Companion.JUPITER_JARS
import com.github.rodrigotimoteo.mutkt.gradle.AndroidBuild.Companion.KGP
import com.github.rodrigotimoteo.mutkt.gradle.AndroidBuild.Companion.REPOSITORIES
import com.github.rodrigotimoteo.mutkt.gradle.TestKitProject.Companion.assertSummaryLines
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.File

/** Kotlin Multiplatform modules with an Android target, on real AGP and KGP; run by `agpTest`. */
@Tag("agp")
class MutKtAndroidKmpTest {
    @TempDir
    lateinit var dir: File

    private val android get() = AndroidBuild(dir)

    @BeforeEach
    fun androidLibraryPluginAcceptsMultiplatform() =
        assumeFalse(BUILT_IN_KOTLIN, "AGP 9 rejects com.android.library with Kotlin Multiplatform")

    // The plugins' order in the build script is free, and decides which side is wired first.
    @ParameterizedTest
    @ValueSource(
        strings = [
            "$ANDROID $MULTIPLATFORM $MUTKT",
            "$MULTIPLATFORM $ANDROID $MUTKT",
            "$MUTKT $ANDROID $MULTIPLATFORM",
        ],
    )
    fun `mutkt tests the JVM target and leaves the Android one out`(plugins: String) {
        setUp(plugins.split(' '), "androidTarget()\n    jvm()")
        // Named like an Android generated class, which a JVM target does not have.
        android.write(
            "src/commonMain/kotlin/demo/BuildConfig.kt",
            "package demo\n\nclass BuildConfig {\n    fun add(a: Int, b: Int): Int = a + b\n}\n",
        )
        android.write("src/jvmTest/kotlin/demo/BuildConfigTest.kt", BUILD_CONFIG_TEST)

        val result = android.runner("mutkt").build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":mutkt")?.outcome, result.output)
        assertSummaryLines(dir.resolve("build/reports/mutkt/mutkt.txt").readText(), "Mutants: 1", "KILLED       1")
    }

    @Test
    fun `an Android target without a JVM one fails naming the targets`() {
        setUp(listOf(ANDROID, MULTIPLATFORM, MUTKT), "androidTarget()")

        val output = android.runner().buildAndFail().output

        assertTrue("MutKt needs a JVM target in the Kotlin Multiplatform plugin" in output, output)
        assertTrue("this project's targets: android" in output, output)
    }

    private fun setUp(
        plugins: List<String>,
        targets: String,
    ) {
        android.write("settings.gradle", "rootProject.name = 'sample'\n")
        android.write(
            "build.gradle",
            """
            |buildscript {
            |    $REPOSITORIES
            |    dependencies {
            |        ${android.mutktClasspath()}
            |        ${android.agpClasspath()}
            |        $KGP
            |    }
            |}
            |${plugins.joinToString("\n") { "apply plugin: '$it'" }}
            |$REPOSITORIES
            |android {
            |    namespace = 'demo'
            |    compileSdk = 34
            |}
            |kotlin {
            |    $targets
            |}
            |tasks.withType(Test) { useJUnitPlatform() }
            |mutkt { operators = ['arithmetic'] }
            |if (kotlin.targets.findByName('jvm')) {
            |    kotlin { sourceSets { jvmTest { dependencies { implementation files($JUPITER_JARS) } } } }
            |}
            """.trimMargin(),
        )
    }

    private companion object {
        const val ANDROID = "com.android.library"
        const val MULTIPLATFORM = "org.jetbrains.kotlin.multiplatform"
        const val MUTKT = "io.github.rodrigotimoteo.mutkt"

        val BUILD_CONFIG_TEST =
            """
            package demo

            import org.junit.jupiter.api.Assertions.assertEquals
            import org.junit.jupiter.api.Test

            class BuildConfigTest {
                @Test
                fun add() = assertEquals(5, BuildConfig().add(2, 3))
            }
            """.trimIndent()
    }
}
