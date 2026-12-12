package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.junit.fork.writeClassFiles
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class LauncherSessionTest {
    @TempDir
    lateinit var dir: Path

    // Like the JUnit 5 Robolectric extension: one session per class loader, and closing it does not allow another.
    private val interceptor =
        """
        import org.junit.platform.launcher.LauncherInterceptor
        class OncePerLoader : LauncherInterceptor {
            init {
                check(!taken) { "interceptedClassLoader is already set" }
                taken = true
            }
            override fun <T> intercept(invocation: LauncherInterceptor.Invocation<T>): T = invocation.proceed()
            override fun close() {}
            private companion object { var taken = false }
        }
        """.trimIndent()

    private fun interceptorRoot(): Path {
        val classes = compileKotlin(interceptor, inheritClassPath = true)
        val root = writeClassFiles(dir.resolve("interceptor"), classes.map { ClassFile(it.key, it.value) })
        val services = Files.createDirectories(root.resolve("META-INF/services"))
        Files.writeString(services.resolve("org.junit.platform.launcher.LauncherInterceptor"), "OncePerLoader")
        Files.writeString(
            root.resolve("junit-platform.properties"),
            "junit.platform.launcher.interceptors.enabled = true",
        )
        return root
    }

    @Test
    fun `a run opens one launcher session however many test classes it discovers and executes`() {
        val source = "class ATest { @Test fun adds() {} }\nclass BTest { @Test fun adds() {} }"
        val (project, tests) = splitClasses("$IMPORTS$CALC\n$source")
        val outcome =
            JUnitTestExecutor(project, tests, runtimeJars() + listOf(interceptorRoot())).use {
                it.baseline(deadline, null) {}.outcome
            }
        assertEquals(Outcome.Survived, outcome)
    }
}
