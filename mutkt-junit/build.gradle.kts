plugins {
    id("mutkt.published-library")
}

description = "Isolated JUnit Platform test executor of MutKt."

// Jupiter and Platform of other version lines, as a project on other JUnit than the bundled one would have them.
fun platformLine(name: String) =
    configurations.create(name) {
        isCanBeConsumed = false
        isCanBeResolved = true
    }

val otherPlatform = platformLine("otherPlatform")
val platform6 = platformLine("platform6")

dependencies {
    implementation(project(":mutkt-core"))
    // Only the child JVMs run JUnit, on jars the caller passes (ForkSettings.engineClasspath): as dependencies they
    // would join the buildscript classpath of every build that applies the plugin.
    compileOnly(platform(libs.junit.bom))
    compileOnly(libs.junit.platform.launcher)

    testImplementation(project(":mutkt-testing"))
    testImplementation(libs.junit.platform.launcher)
    // The vintage engine of the tests' engine classpath (derivedEngineClasspath).
    testRuntimeOnly(libs.junit.vintage.engine)
    // Of the stdlib's version, as a project with gradleTestKit() has it (ForkedSystemParentTest).
    testRuntimeOnly(libs.kotlin.reflect)

    otherPlatform(platform(libs.junit.bom.other))
    otherPlatform(libs.junit.jupiter)
    otherPlatform(libs.junit.platform.launcher)
    platform6(platform(libs.junit.bom.six))
    platform6(libs.junit.jupiter)
    platform6(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform { excludeTags("platformCompat") }
}

// Kover would otherwise run every Test task for the coverage report, pulling this network-bound one into build.
kover {
    currentProject {
        instrumentation {
            disabledForTestTasks.add("platformCompatTest")
        }
    }
}

// Needs the network to resolve the second version line, so it is not in check; CI runs it as its own job.
tasks.register<Test>("platformCompatTest") {
    description = "Runs the forked executor on other JUnit Platform versions (libs.versions.junitOther, junit6)."
    group = "verification"
    val testSources = sourceSets.test.get()
    testClassesDirs = testSources.output.classesDirs
    classpath = testSources.runtimeClasspath
    useJUnitPlatform { includeTags("platformCompat") }
    // Test.systemProperty does not resolve providers, so the values are read when the JVM arguments are built.
    listOf(otherPlatform, platform6).forEach { line ->
        inputs.files(line)
        val jars = line.elements.map { files -> files.joinToString(File.pathSeparator) { it.asFile.path } }
        jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Dmutkt.${line.name}=${jars.get()}") })
    }
}
