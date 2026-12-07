import org.gradle.plugin.compatibility.compatibility

plugins {
    id("mutkt.published-library")
    `java-gradle-plugin`
    alias(libs.plugins.pluginPublish)
    id("mutkt.dokka")
}

description = "Gradle plugin that runs mutation testing on the compiled bytecode of a Kotlin/JVM build."

gradlePlugin {
    website = "https://github.com/rodrigotimoteo/mutkt"
    vcsUrl = "https://github.com/rodrigotimoteo/mutkt.git"
    plugins {
        create("mutkt") {
            id = "io.github.rodrigotimoteo.mutkt"
            implementationClass = "com.github.rodrigotimoteo.mutkt.gradle.MutKtPlugin"
            displayName = "MutKt mutation testing"
            description = "Mutates compiled Kotlin bytecode and runs your existing JUnit tests against each mutant."
            tags = listOf("mutation-testing", "kotlin", "testing", "junit")
            // Every TestKit scenario runs with --configuration-cache.
            compatibility {
                features {
                    configurationCache = true
                }
            }
        }
    }
}

// The reports name the plugin version and the commit it was built from, read from this resource at run time. Without a
// git checkout the commit is empty and reports carry the version only. A new commit rewrites the resource and so the
// jar, whatever changed in it: the commit is the input.
val gitCommit =
    providers
        .exec {
            commandLine("git", "rev-parse", "--short=12", "HEAD")
            workingDir = rootProject.projectDir
            isIgnoreExitValue = true
        }.standardOutput.asText
        .map(String::trim)

tasks.processResources {
    val version = project.version.toString()
    inputs.property("version", version)
    inputs.property("gitCommit", gitCommit)
    filesMatching("**/mutkt-build.properties") { expand("version" to version, "commit" to gitCommit.get()) }
}

// TestKit loads the plugin from its jar, as a build that applies it does, so the build resource resolves.
tasks.pluginUnderTestMetadata {
    pluginClasspath.setFrom(tasks.jar, configurations.runtimeClasspath)
}

// The JUnit Platform and vintage engine the child JVMs fall back to, packed into the plugin jar rather than declared as
// dependencies: those would join the buildscript classpath of every build that applies the plugin, where dependency
// locking rejects them.
val bundledPlatform =
    configurations.create("bundledPlatform") {
        isCanBeConsumed = false
        isCanBeResolved = true
        // JUnit 4 comes from the project; the API annotations are not needed at run time.
        exclude(group = "junit")
        exclude(group = "org.apiguardian")
    }

tasks.processResources {
    from(bundledPlatform) {
        into("com/github/rodrigotimoteo/mutkt/gradle/platform")
        // Version-free names, so the plugin finds them without an index.
        rename("""(.+?)-\d[^-]*\.jar""", "$1.jar")
    }
}

tasks.withType<Test>().configureEach {
    val dslDoc = rootProject.layout.projectDirectory.file("docs/dsl.md")
    systemProperty("mutkt.dslDoc", dslDoc.asFile.absolutePath)
    val readme = rootProject.layout.projectDirectory.file("README.md")
    systemProperty("mutkt.readme", readme.asFile.absolutePath)
    systemProperty("mutkt.pluginVersion", project.version.toString())
    // Absolute paths in system properties are not tracked, so a docs-only change would leave the tests up to date.
    inputs
        .files(readme, rootProject.layout.projectDirectory.dir("docs"))
        .withPropertyName("userDocs")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // The end-to-end golden file is rewritten with -Dmutkt.updateGolden=true.
    val goldenDir = layout.projectDirectory.dir("src/test/resources/e2e")
    systemProperty("mutkt.goldenDir", goldenDir.asFile.absolutePath)
    providers.systemProperty("mutkt.updateGolden").orNull?.let { systemProperty("mutkt.updateGolden", it) }
}

tasks.test {
    useJUnitPlatform { excludeTags("e2e", "agp", "kmp") }
}

// Own JVM: the end-to-end timeout mutant leaves a spinning thread that must not outlive its test JVM's other tests.
tasks.register<Test>("e2eTest") {
    testClassesDirs = tasks.test.get().testClassesDirs
    classpath = tasks.test.get().classpath
    useJUnitPlatform { includeTags("e2e") }
}

// Same scenarios as e2eTest on other Gradle versions; needs the network to fetch distributions, so it is not in check.
// The wrapper is 9.x, so e2eTest already covers it: the default adds the minimum supported Gradle and the latest 8.x.
tasks.register<Test>("matrixTest") {
    description =
        "Runs the TestKit scenarios on the Gradle versions of -Pmutkt.gradleVersions (default: minimum and latest 8.x)."
    group = "verification"
    testClassesDirs = tasks.test.get().testClassesDirs
    classpath = tasks.test.get().classpath
    useJUnitPlatform { includeTags("matrix") }
    // Read at configuration, so a new version list is a new task input rather than an up-to-date skip.
    systemProperty("mutkt.gradleVersions", providers.gradleProperty("mutkt.gradleVersions").getOrElse("8.11.1,8.14.3"))
}

// Android builds on real AGP; needs ANDROID_HOME and the network (google()), so it is not in check.
tasks.register<Test>("agpTest") {
    description = "Runs the Android TestKit scenarios on -Pmutkt.agp and -Pmutkt.agpGradle (default: minimum AGP)."
    group = "verification"
    testClassesDirs = tasks.test.get().testClassesDirs
    classpath = tasks.test.get().classpath
    useJUnitPlatform { includeTags("agp") }
    // Read at configuration, so a new cell is a new task input rather than an up-to-date skip.
    systemProperty("mutkt.agpVersion", providers.gradleProperty("mutkt.agp").getOrElse(libs.versions.agp.get()))
    // A Jupiter newer than the bundled Platform, for the scenario without a launcher.
    systemProperty("mutkt.junitOtherVersion", libs.versions.junitOther.get())
    // The Kotlin Android plugin of the scenario that mutates a Kotlin class.
    systemProperty("mutkt.kotlinVersion", libs.versions.kotlinAndroid.get())
    // MutKt's minimum Gradle (ADR 0005), which AGP 8.4 supports.
    systemProperty("mutkt.agpGradleVersion", providers.gradleProperty("mutkt.agpGradle").getOrElse("8.11.1"))
    // A fixed Gradle user home for the scenarios, so CI can cache what they download (AGP, Kotlin) between runs.
    val testKitDir =
        layout.buildDirectory
            .dir("testkit")
            .get()
            .asFile
    systemProperty("mutkt.testKitDir", testKitDir.absolutePath)
    // Run only on request, so a missing SDK is an error rather than a silent pass.
    val androidHome = providers.environmentVariable("ANDROID_HOME")
    doFirst {
        if (!androidHome.isPresent) throw GradleException("agpTest needs an Android SDK: set ANDROID_HOME")
    }
}

// Kotlin Multiplatform builds on real KGP; needs the network (Maven Central), so it is not in check.
tasks.register<Test>("kmpTest") {
    description =
        "Runs the Kotlin Multiplatform TestKit scenarios on -Pmutkt.kgp and -Pmutkt.kmpGradle (default: minimum KGP)."
    group = "verification"
    testClassesDirs = tasks.test.get().testClassesDirs
    classpath = tasks.test.get().classpath
    useJUnitPlatform { includeTags("kmp") }
    // Read at configuration, so a new cell is a new task input rather than an up-to-date skip.
    systemProperty("mutkt.kgpVersion", providers.gradleProperty("mutkt.kgp").getOrElse(libs.versions.kgp.get()))
    // MutKt's minimum Gradle (ADR 0005), which KGP 2.1 supports.
    systemProperty("mutkt.kmpGradleVersion", providers.gradleProperty("mutkt.kmpGradle").getOrElse("8.11.1"))
    // A fixed Gradle user home for the scenarios, so CI can cache what they download (KGP, the stdlib) between runs.
    val testKitDir =
        layout.buildDirectory
            .dir("testkit")
            .get()
            .asFile
    systemProperty("mutkt.testKitDir", testKitDir.absolutePath)
}

tasks.check {
    dependsOn("e2eTest")
}

// Kover would otherwise run every Test task for the coverage report, pulling this network-bound one into build.
kover {
    currentProject {
        instrumentation {
            disabledForTestTasks.addAll("matrixTest", "agpTest", "kmpTest")
        }
    }
    reports {
        filters {
            excludes {
                // Covered by agpTest, which needs an Android SDK and runs in its own CI job (ROD-217).
                classes("com.github.rodrigotimoteo.mutkt.gradle.MutKtAndroid*")
                // Covered by kmpTest, which needs the network and runs in its own CI job.
                classes("com.github.rodrigotimoteo.mutkt.gradle.MutKtKmp*")
            }
        }
    }
}

dependencies {
    implementation(project(":mutkt-core"))
    implementation(project(":mutkt-annotations"))
    implementation(project(":mutkt-asm"))
    implementation(project(":mutkt-junit"))
    implementation(project(":mutkt-report"))
    // Reads the test classes' supertypes and test methods for the result history.
    implementation(libs.asm)
    implementation(libs.asm.tree)
    compileOnly(libs.agp.api)
    compileOnly(libs.kgp.api)

    bundledPlatform(platform(libs.junit.bom))
    bundledPlatform(libs.junit.platform.launcher)
    bundledPlatform(libs.junit.vintage.engine)

    testImplementation(project(":mutkt-testing"))
    testImplementation(gradleTestKit())
    // Jars handed to the Koin TestKit scenario, read from this JVM's classpath.
    testRuntimeOnly(libs.koin.core)
    // Jars handed to the JUnit 4 TestKit scenarios (junit:junit, hamcrest-core and the project's own vintage engine).
    testRuntimeOnly(libs.junit.vintage.engine)
}
