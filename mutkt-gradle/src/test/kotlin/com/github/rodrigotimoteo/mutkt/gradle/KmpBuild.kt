package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.testkit.runner.GradleRunner
import java.io.File

/** A throwaway Kotlin Multiplatform build on real KGP for `kmpTest`, which sets the KGP and Gradle versions. */
internal class KmpBuild(
    private val dir: File,
) {
    // Both plugins go on one buildscript classpath, as with a plugins { } block, so MutKt sees KGP's classes.
    fun setUp(
        kotlin: String,
        dsl: String = "",
    ) {
        write("settings.gradle", "rootProject.name = 'sample'\n")
        write(
            "build.gradle",
            build(classpath = mutktPluginClasspath() + "\n" + kgpClasspath(), kotlin = kotlin, dsl = dsl),
        )
    }

    fun build(
        classpath: String,
        kotlin: String,
        dsl: String = "",
    ) = """
        |buildscript {
        |    repositories { mavenCentral() }
        |    dependencies {
        |        $classpath
        |    }
        |}
        |apply plugin: 'org.jetbrains.kotlin.multiplatform'
        |apply plugin: 'io.github.rodrigotimoteo.mutkt'
        |repositories { mavenCentral() }
        |kotlin {
        |$kotlin
        |}
        |$dsl
        """.trimMargin()

    fun kgpClasspath() = "classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:$KGP_VERSION'"

    fun write(
        path: String,
        text: String,
    ) = dir.resolve(path).apply { parentFile.mkdirs() }.writeText(text)

    fun runner(vararg tasks: String = arrayOf("help")): GradleRunner =
        GradleRunner
            .create()
            .withProjectDir(dir)
            .withTestKitDir(TEST_KIT_DIR)
            .withGradleVersion(GRADLE_VERSION)
            .withArguments(*tasks, "--configuration-cache", "--console=plain", "--stacktrace", "--warning-mode=fail")

    companion object {
        val KGP_VERSION: String = checkNotNull(System.getProperty("mutkt.kgpVersion")) { "mutkt.kgpVersion is not set" }

        private val GRADLE_VERSION: String =
            checkNotNull(System.getProperty("mutkt.kmpGradleVersion")) { "mutkt.kmpGradleVersion is not set" }

        val TEST_KIT_DIR = File(checkNotNull(System.getProperty("mutkt.testKitDir")) { "mutkt.testKitDir is not set" })

        /** Jupiter from this JVM's jars. */
        val JUPITER_JARS: String =
            TestKitProject(
                File("."),
            ).jars(Regex("^(junit-jupiter|junit-platform-(engine|commons|launcher)|opentest4j|apiguardian)"))
    }
}
