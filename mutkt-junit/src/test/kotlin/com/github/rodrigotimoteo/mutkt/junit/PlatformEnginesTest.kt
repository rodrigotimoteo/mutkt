package com.github.rodrigotimoteo.mutkt.junit

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class PlatformEnginesTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `engines registered in jars are named by their ids`() {
        val engines = platformEngines(runtimeJars())

        assertTrue("junit-jupiter" in engines, engines.toString())
        assertTrue("junit-vintage" in engines, engines.toString())
    }

    @Test
    fun `an engine of a class directory is read, an unknown one is named by its class, comments are skipped`() {
        val services = dir.resolve("META-INF/services/org.junit.platform.engine.TestEngine")
        Files.createDirectories(services.parent)
        Files.writeString(
            services,
            "# engines\nio.kotest.runner.junit.platform.KotestJunitPlatformTestEngine\n\ncom.acme.Engine # ours\n",
        )

        assertEquals(listOf("kotest", "com.acme.Engine"), platformEngines(listOf(dir, dir.resolve("missing.jar"))))
    }

    @Test
    fun `a classpath without engines names none`() {
        assertEquals(
            emptyList<String>(),
            platformEngines(runtimeJars().filterNot { "engine" in it.fileName.toString() }),
        )
    }
}
