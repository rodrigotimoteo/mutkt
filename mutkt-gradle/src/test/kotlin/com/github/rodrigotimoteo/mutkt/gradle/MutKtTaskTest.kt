package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.CompileClasspath
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.LocalState
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

class MutKtTaskTest {
    private fun project(vararg plugins: String): Project =
        ProjectBuilder.builder().build().also { project ->
            plugins.forEach(project.pluginManager::apply)
            project.pluginManager.apply(MutKtPlugin::class.java)
        }

    private fun Project.mutkt(): MutKtExtension = extensions.getByType(MutKtExtension::class.java)

    private fun Project.task(): MutKtTask = tasks.getByName("mutkt") as MutKtTask

    @Test
    fun `is registered in the verification group when the java plugin is present`() {
        val task = project("java").task()

        assertEquals("verification", task.group)
        assertNotNull(task.description)
    }

    @Test
    fun `is not registered without the java plugin`() {
        assertNull(project().tasks.findByName("mutkt"))
    }

    @Test
    fun `is registered when the java plugin comes after MutKt`() {
        val project = ProjectBuilder.builder().build()
        project.pluginManager.apply(MutKtPlugin::class.java)
        project.pluginManager.apply("java")

        assertNotNull(project.tasks.findByName("mutkt"))
    }

    @Test
    fun `is not attached to check`() {
        val project = project("java")
        val check = project.tasks.getByName("check")

        assertFalse(check.taskDependencies.getDependencies(check).any { it.name == "mutkt" })
    }

    @Test
    fun `declares class, source and classpath file inputs`() {
        assertEquals(
            setOf("classesDirs", "testClassesDirs", "projectSupportClassesDirs", "testRuntimeClasspath"),
            annotated(Classpath::class.java),
        )
        assertEquals(setOf("compileClasspath"), annotated(CompileClasspath::class.java))
        assertEquals(
            setOf("sourceDirs", "testSourceDirs", "survivorBaseline", "exclusionsFile"),
            annotated(InputFiles::class.java),
        )
        assertEquals(
            PathSensitivity.RELATIVE,
            MutKtTask::class.java
                .getMethod("getSourceDirs")
                .getAnnotation(PathSensitive::class.java)
                .value,
        )
    }

    private fun annotated(annotation: Class<out Annotation>): Set<String> =
        MutKtTask::class.java.methods
            .filter { it.isAnnotationPresent(annotation) }
            .map { it.name.removePrefix("get").replaceFirstChar(Char::lowercase) }
            .toSet()

    // What the task copies from the Test task and the environment.
    private val testSettings =
        setOf(
            "testJvmArgs",
            "testWorkingDir",
            "testJavaExecutable",
            "testJavaRuntime",
            "testJavaVersion",
            "testIncludePatterns",
            "testExcludePatterns",
            "testFailOnNoMatchingTests",
            "testClassIncludes",
            "testClassExcludes",
            "repositoryRoot",
        )

    @Test
    fun `declares the extension and test task settings as value inputs`() {
        val task = project("java").task()

        assertEquals(
            setOf(
                "targetClasses",
                "excludedClasses",
                "excludedMethods",
                "operators",
                "logFunctions",
                "engines",
                "includeTags",
                "excludeTags",
                "includeTests",
                "excludeTests",
                "failBelowScore",
                "since",
                "sinceScope",
                "sinceMode",
                "onlyMutants",
                "failOnNewSurvivors",
                "threads",
                "maxMutantsPerClass",
                "samplePercent",
                "timeBudgetMinutes",
                "timeoutMs",
                "consoleReport",
            ) + testSettings,
            task.inputs.properties.keys,
        )
    }

    // Read from the environment, so the expectation holds on a GitHub runner too.
    @Test
    fun `report paths start at GITHUB_WORKSPACE or the project and annotations follow GITHUB_ACTIONS`() {
        val project = project("java")
        val task = project.task()

        assertEquals(System.getenv("GITHUB_WORKSPACE") ?: project.projectDir.absolutePath, task.repositoryRoot.get())
        assertEquals(System.getenv("GITHUB_ACTIONS") == "true", task.githubAnnotations.get())
    }

    @Test
    fun `keeps the result history under build mutkt as local state, not as an output`() {
        val project = project("java")
        val task = project.task()

        val build =
            project.layout.buildDirectory
                .get()
                .asFile
        assertEquals(File(build, "mutkt/history.json"), task.historyFile.get().asFile)
        assertNotNull(MutKtTask::class.java.getMethod("getHistoryFile").getAnnotation(LocalState::class.java))
        project.mutkt().historyFile.set(project.file("ci/history.json"))
        assertEquals(project.file("ci/history.json"), task.historyFile.get().asFile)
    }

    @Test
    fun `reports go to build reports mutkt`() {
        val project = project("java")

        assertEquals(
            listOf(
                File(
                    project.layout.buildDirectory
                        .get()
                        .asFile,
                    "reports/mutkt",
                ),
            ),
            project
                .task()
                .outputs.files.files
                .toList(),
        )
    }

    @Test
    fun `an unset timeoutMs is the default, a value is a hard bound even when it equals the default`() {
        val project = project("java")
        val unset = project.task().timeoutSetting()
        assertEquals(TimeoutSetting(60.seconds, isDefault = true), unset)

        project.mutkt().timeoutMs.set(60_000L)
        assertEquals(TimeoutSetting(60.seconds, isDefault = false), project.task().timeoutSetting())
    }

    @Test
    fun `maps the extension values`() {
        val project = project("java")
        project.mutkt().apply {
            targetClasses.add("a.*")
            excludedClasses.add("a.Gen*")
            excludedMethods.add("toString")
            timeoutMs.set(500L)
            threads.set(3)
            maxMutantsPerClass.set(7)
            samplePercent.set(20)
            timeBudgetMinutes.set(20)
            reports { it.console.set(false) }
        }
        val task = project.task()

        assertEquals(listOf("a.*"), task.targetClasses.get())
        assertEquals(listOf(GENERATED_SOURCES, "a.Gen*"), task.excludedClasses.get())
        assertEquals(listOf("toString"), task.excludedMethods.get())
        assertEquals(500L, task.timeoutMs.get())
        assertEquals(3, task.threads.get())
        assertEquals(7, task.maxMutantsPerClass.get())
        assertEquals(20, task.samplePercent.get())
        assertEquals(20, task.timeBudgetMinutes.get())
        assertFalse(task.consoleReport.get())
    }

    @Test
    fun `leaves threads and the mutant cap unset by default`() {
        val task = project("java").task()

        assertFalse(task.threads.isPresent)
        assertFalse(task.maxMutantsPerClass.isPresent)
        assertFalse(task.samplePercent.isPresent)
        assertFalse(task.timeBudgetMinutes.isPresent)
        assertTrue(task.consoleReport.get())
    }

    @Test
    fun `does not depend on the test task`() {
        val project = project("java")
        val task = project.task()

        assertFalse(task.taskDependencies.getDependencies(task).any { it.name == "test" })
    }

    @Test
    fun `selection settings are wired from the extension`() {
        val project = project("java")
        project.mutkt().operators.add("arithmetic")
        project.mutkt().logFunctions.add("com.example.LogKt#debug")
        project.mutkt().engines.set(setOf("junit-jupiter", "junit-vintage"))
        project.mutkt().includeTags.add("fast")
        project.mutkt().excludeTags.add("slow")
        project.mutkt().includeTests.add("demo.**")
        project.mutkt().excludeTests.add("**Screenshot*")
        val task = project.task()

        assertEquals(setOf("arithmetic"), task.operators.get())
        assertEquals(setOf("com.example.LogKt#debug"), task.logFunctions.get())
        assertEquals(setOf("junit-jupiter", "junit-vintage"), task.engines.get())
        assertEquals(setOf("fast"), task.includeTags.get())
        assertEquals(setOf("slow"), task.excludeTags.get())

        val main = Staged(Path.of("main"), mapOf("Calc" to Path.of("build/classes/kotlin/main")))
        val test = Staged(Path.of("test"), mapOf("CalcTest" to Path.of("build/classes/kotlin/test")))
        val settings = task.forkSettings(main, test, emptyList(), 1, emptySet())

        assertEquals(listOf("junit-jupiter", "junit-vintage"), settings.engines)
        assertEquals(listOf("fast"), settings.includeTags)
        assertEquals(listOf("slow"), settings.excludeTags)
        assertEquals(listOf("demo.**"), settings.includeTests)
        assertEquals(listOf("**Screenshot*"), settings.excludeTests)
        assertEquals(Path.of("main"), settings.projectClassDir)
        assertEquals(main.origins + test.origins, settings.codeSources)
    }

    @Test
    fun `reads the survivor baseline only with failOnNewSurvivors, and the update ignores failBelowScore`() {
        val project = project("java")
        project.mutkt().failBelowScore.set(80)
        val update = project.tasks.getByName("mutktUpdateBaseline") as MutKtTask
        val baseline = project.file("mutkt-baseline.json")

        assertFalse(project.task().survivorBaseline.isPresent)
        project.mutkt().failOnNewSurvivors.set(true)
        assertEquals(
            baseline,
            project
                .task()
                .survivorBaseline
                .get()
                .asFile,
        )
        assertEquals(baseline, update.updatedSurvivorBaseline.get().asFile)
        assertFalse(update.failOnNewSurvivors.get() || update.failBelowScore.isPresent)
        assertEquals(80, project.task().failBelowScore.get())
    }

    @Test
    fun `the exclusion file is an optional input in the project directory, for both tasks`() {
        val project = project("java")
        val file = project.file("mutkt-exclusions.txt")

        assertEquals(
            file,
            project
                .task()
                .exclusionsFile
                .get()
                .asFile,
        )
        assertEquals(file, (project.tasks.getByName("mutktUpdateBaseline") as MutKtTask).exclusionsFile.get().asFile)
        assertEquals(
            PathSensitivity.RELATIVE,
            MutKtTask::class.java
                .getMethod("getExclusionsFile")
                .getAnnotation(PathSensitive::class.java)
                .value,
        )
        assertTrue(MutKtTask::class.java.getMethod("getExclusionsFile").isAnnotationPresent(Optional::class.java))
    }

    @Test
    fun `rejects a threshold outside 0 to 100 before running`() {
        val project = project("java")
        project.mutkt().failBelowScore.set(101)

        val failure = assertThrows<GradleException> { project.task().runAnalysis() }

        assertTrue("between 0 and 100" in failure.message.orEmpty(), failure.message)
    }

    @Test
    fun `rejects a sample or a time budget out of range before running`() {
        listOf(
            { m: MutKtExtension -> m.samplePercent.set(0) } to "samplePercent must be between 1 and 100, but is 0",
            { m: MutKtExtension -> m.samplePercent.set(101) } to "samplePercent must be between 1 and 100, but is 101",
            { m: MutKtExtension -> m.timeBudgetMinutes.set(0) } to "timeBudgetMinutes must be at least 1, but is 0",
        ).forEach { (set, message) ->
            val project = project("java")
            set(project.mutkt())

            assertEquals(message, assertThrows<GradleException> { project.task().runAnalysis() }.message)
        }
    }

    @Test
    fun `classes are wired from the main and test source sets`() {
        val project = project("java")
        val task = project.task()
        val model = checkNotNull(project.mutktModel())

        assertEquals(model.mainClasses.files, task.classesDirs.files)
        assertEquals(model.testClasses.files, task.testClassesDirs.files)
        assertEquals(model.supportClasses.files, task.projectSupportClassesDirs.files)
        assertEquals(model.mainCompileClasspath.files, task.compileClasspath.files)
        assertTrue(task.classesDirs.files.isNotEmpty())
    }
}
