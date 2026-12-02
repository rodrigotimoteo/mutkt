package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.BaselineFailedException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ResourceApkHintTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `the hint lists the resource APKs with their sizes and whether a Test task was in the graph`() {
        dir
            .resolve("intermediates/apk_for_local_test/debug")
            .apply {
                mkdirs()
            }.resolve("apk-for-local-test.ap_")
            .writeText("12345")
        dir.resolve("intermediates/other.txt").writeText("x")

        val hint = resourceApkHint(dir, testTaskInGraph = false, taskPath = ":app:mutkt")

        assertTrue("intermediates/apk_for_local_test/debug/apk-for-local-test.ap_ (5 bytes)" in hint, hint)
        assertTrue("other.txt" !in hint, hint)
        assertTrue("No Test task was in the task graph." in hint, hint)
        assertTrue("./gradlew <unit-test task> --tests <any test> :app:mutkt" in hint, hint)
    }

    @Test
    fun `a build without a resource APK or a graph callback says so`() {
        val hint = resourceApkHint(dir, testTaskInGraph = null, taskPath = ":mutkt")

        assertTrue("Whether a Test task was in the task graph is unknown." in hint, hint)
        assertTrue(hint.contains("\n  none\n"), hint)
    }

    @Test
    fun `only an Android baseline failure with a resource lookup error gets the hint`() {
        val project = ProjectBuilder.builder().withProjectDir(dir).build()
        val android = project.tasks.register("mutkt", MutKtAndroidTask::class.java).get()
        android.reportsDir.set(dir.resolve("reports").apply { mkdirs() })
        android.buildDirectory.set(dir)
        android.testTaskInGraph.set(false)
        val plain = project.tasks.register("plain", MutKtTask::class.java).get()
        plain.reportsDir.set(dir.resolve("reports").apply { mkdirs() })
        val traces = "FooTest\nandroid.content.res.Resources\$NotFoundException: File (null) from resource ID #0x7f"

        val withHint = android.baselineFailure(BaselineFailedException("red", traces)).message.orEmpty()
        val other = android.baselineFailure(BaselineFailedException("red", "FooTest\nboom")).message.orEmpty()
        val notAndroid = plain.baselineFailure(BaselineFailedException("red", traces)).message.orEmpty()

        assertTrue("No Test task was in the task graph." in withHint, withHint)
        assertNull(other.lines().firstOrNull { "task graph" in it })
        assertEquals(2, other.lines().size, other)
        assertTrue("task graph" !in notAndroid, notAndroid)
    }
}
