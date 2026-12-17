package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import org.gradle.api.tasks.testing.Test as GradleTest

class MutKtProjectModelTest {
    private fun javaProject(
        parent: Project? = null,
        name: String = "p",
    ): Project =
        ProjectBuilder.builder().withName(name).apply { parent?.let { withParent(it) } }.build().also {
            it.pluginManager.apply("java")
            it.pluginManager.apply(MutKtPlugin::class.java)
        }

    private fun Project.sourceSet(name: String) =
        extensions.getByType(JavaPluginExtension::class.java).sourceSets.getByName(name)

    private fun Project.testTask() = tasks.getByName("test") as GradleTest

    private fun Project.names(files: Iterable<File>) = files.map { it.relativeTo(projectDir).path }.toSet()

    @Test
    fun `resolves directories and classpath from the java source sets`() {
        val project = javaProject()
        project.sourceSet("main").java.setSrcDirs(listOf("src/main/kotlin"))
        val model = requireNotNull(project.mutktModel())

        assertEquals(
            project
                .sourceSet("main")
                .output.classesDirs.files,
            model.mainClasses.files,
        )
        assertEquals(setOf("src/main/kotlin"), project.names(model.mainSources.files))
        assertEquals(
            project
                .sourceSet("test")
                .output.classesDirs.files,
            model.testClasses.files,
        )
        assertEquals(project.sourceSet("test").runtimeClasspath.files, model.testRuntimeClasspath.files)
        assertEquals(project.sourceSet("main").compileClasspath.files, model.mainCompileClasspath.files)
        project.testTask().classpath += project.files("extra")
        assertTrue(File(project.projectDir, "extra") in model.testRuntimeClasspath.files)
        assertTrue(model.testRuntimeClasspath.files.containsAll(model.mainClasses.files))
    }

    @Test
    fun `test sources are those of the source sets the test task takes its classes from`() {
        val project = javaProject()
        val sourceSets = project.extensions.getByType(JavaPluginExtension::class.java).sourceSets
        project.sourceSet("test").java.setSrcDirs(listOf("src/test/kotlin"))
        val model = requireNotNull(project.mutktModel())
        val integration = sourceSets.create("integration")
        integration.java.setSrcDirs(listOf("src/integration/kotlin"))

        assertEquals(setOf("src/test/kotlin"), project.names(model.testSources.files))

        project.testTask().testClassesDirs += integration.output.classesDirs
        assertEquals(setOf("src/test/kotlin", "src/integration/kotlin"), project.names(model.testSources.files))
    }

    @Test
    fun `support classes are the other source sets on the test classpath, as a jar or as directories`() {
        val project = javaProject()
        val model = requireNotNull(project.mutktModel())
        val sourceSets = project.extensions.getByType(JavaPluginExtension::class.java).sourceSets

        project.pluginManager.apply("java-test-fixtures")
        val shared = sourceSets.create("testCommon")
        sourceSets.create("unrelated")
        project.sourceSet("test").runtimeClasspath += shared.output

        val fixtures = project.sourceSet("testFixtures").output
        assertEquals(fixtures.classesDirs.files + shared.output.classesDirs.files, model.supportClasses.files)
        assertTrue(requireNotNull(javaProject(name = "plain").mutktModel()).supportClasses.isEmpty)
    }

    @Test
    fun `external jars and other projects' fixtures are left out of the support classes`() {
        val root = ProjectBuilder.builder().build()
        val other = javaProject(root, "other").also { it.pluginManager.apply("java-test-fixtures") }
        val project = javaProject(root, "app").also { it.pluginManager.apply("java-test-fixtures") }
        project.dependencies.add("testImplementation", project.dependencies.testFixtures(other))
        project.dependencies.add("testRuntimeOnly", project.files("libs/external.jar"))
        val model = requireNotNull(project.mutktModel())

        val names = model.testRuntimeClasspath.files.map { it.name }
        assertTrue("external.jar" in names && names.any { it.startsWith("other-test-fixtures") }, names.toString())
        val fixtures = project.sourceSet("testFixtures").output
        assertEquals(fixtures.classesDirs.files, model.supportClasses.files)
    }

    @Test
    fun `testTask picks the Test task whose classpath and test classes are read`() {
        val project = javaProject()
        val model = requireNotNull(project.mutktModel())
        val integration =
            project.extensions
                .getByType(JavaPluginExtension::class.java)
                .sourceSets
                .create("integration")
        project.tasks.register("integrationTest", GradleTest::class.java) { task ->
            task.testClassesDirs = integration.output.classesDirs
            task.classpath = integration.runtimeClasspath + project.sourceSet("test").output + project.files("db")
        }
        project.extensions
            .getByType(MutKtExtension::class.java)
            .testTask
            .set("integrationTest")

        assertEquals(integration.output.classesDirs.files, model.testClasses.files)
        assertTrue(File(project.projectDir, "db") in model.testRuntimeClasspath.files)
        // The Test task's own classes are its tests; the test source set on its classpath is support code.
        assertEquals(
            project
                .sourceSet("test")
                .output.classesDirs.files,
            model.supportClasses.files,
        )
    }

    @Test
    fun `is lazy about source set changes made after apply`() {
        val project = javaProject()
        val model = requireNotNull(project.mutktModel())
        project.sourceSet("main").java.srcDir("src/extra")

        assertTrue(project.names(model.mainSources.files).contains("src/extra"))
    }

    @Test
    fun `subprojects have independent models`() {
        val root = ProjectBuilder.builder().build()
        val a = javaProject(root, "a")
        val b = javaProject(root, "b")
        val modelA = requireNotNull(a.mutktModel())
        val modelB = requireNotNull(b.mutktModel())

        assertTrue(modelA.mainClasses.files.all { it.startsWith(a.projectDir) })
        assertTrue(modelB.mainClasses.files.all { it.startsWith(b.projectDir) })
        assertTrue(modelA.testRuntimeClasspath.files.none { it.startsWith(b.projectDir) })
    }

    @Test
    fun `java plugin applied after mutkt still yields a model`() {
        val project = ProjectBuilder.builder().build()
        project.pluginManager.apply(MutKtPlugin::class.java)
        assertNull(project.mutktModel())
        project.pluginManager.apply("java")

        requireNotNull(project.mutktModel())
    }

    @Test
    fun `without the java plugin there is no model`() {
        val project = ProjectBuilder.builder().build()
        project.pluginManager.apply(MutKtPlugin::class.java)

        assertNull(project.mutktModel())
    }
}
