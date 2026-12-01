package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.TestNameFilter
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.nio.file.Path

class ForkSettingsTest {
    private fun settings(
        engines: List<String> = listOf("junit-jupiter"),
        includeTags: List<String> = emptyList(),
        excludeTags: List<String> = emptyList(),
        includeTests: List<String> = emptyList(),
        excludeTests: List<String> = emptyList(),
    ) = ForkSettings(
        Path.of("java"),
        emptyList(),
        emptyMap(),
        null,
        Path.of("main"),
        Path.of("test"),
        emptyList(),
        1,
        emptyList(),
        engines = engines,
        includeTags = includeTags,
        excludeTags = excludeTags,
        includeTests = includeTests,
        excludeTests = excludeTests,
    )

    @Test
    fun `the text form names the environment variables but hides their values`() {
        val text = settings().copy(environment = mapOf("API_TOKEN" to "s3cret")).toString()

        assertTrue("API_TOKEN" in text, text)
        assertFalse("s3cret" in text, text)
    }

    private fun message(block: () -> Unit) = assertThrows<IllegalArgumentException> { block() }.message.orEmpty()

    @Test
    fun `tag expressions with line breaks name their setting`() {
        assertTrue("includeTags" in message { settings(includeTags = listOf("a\nb")) })
        assertTrue("excludeTags" in message { settings(excludeTags = listOf("a\rb")) })
    }

    @Test
    fun `test class globs with line breaks or blank name their setting`() {
        assertTrue("includeTests" in message { settings(includeTests = listOf("a\nb")) })
        assertTrue("excludeTests" in message { settings(excludeTests = listOf("a\rb")) })
        assertTrue("blank" in message { settings(excludeTests = listOf(" ")) })
    }

    @Test
    fun `test filter patterns with line breaks fail`() {
        val filter = TestNameFilter(excludes = listOf("a\nb"))
        assertTrue("test filter" in message { settings().copy(testNameFilter = filter) })
    }

    @Test
    fun `paths written to the startup file reject line breaks`() {
        val broken = Path.of("a\nb")
        val expected = "must not contain line breaks: [a\nb]"
        assertTrue(expected in message { settings().copy(projectClassDir = broken) })
        assertTrue(expected in message { settings().copy(testClassDir = broken) })
        assertTrue(expected in message { settings().copy(classpath = listOf(Path.of("ok.jar"), broken)) })
        assertTrue(expected in message { settings().copy(codeSources = mapOf("Calc" to broken)) })
        assertTrue("a\rb" in message { settings().copy(codeSources = mapOf("a\rb" to Path.of("ok"))) })
    }

    @Test
    fun `a non-positive preparation limit names its setting`() {
        assertTrue("prepareMillis" in message { settings().copy(prepareMillis = 0) })
    }

    @Test
    fun `a system class loader of the build's fails fast`() {
        val message = message { settings().copy(jvmArgs = listOf("-Djava.system.class.loader=a.Loader")) }
        assertTrue("java.system.class.loader" in message, message)
    }

    @Test
    fun `empty engines name the engines setting`() {
        assertTrue("'engines'" in message { settings(engines = emptyList()) })
    }
}
