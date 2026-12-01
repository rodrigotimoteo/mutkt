package com.github.rodrigotimoteo.mutkt.junit

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile

/** The JUnit Platform engines registered on [classpath] (META-INF/services), by engine id when known, else by class. */
public fun platformEngines(classpath: List<Path>): List<String> =
    classpath
        .flatMap { it.engineServices() }
        .map { KNOWN_ENGINES[it] ?: it }
        .distinct()

private const val ENGINE_SERVICES = "META-INF/services/org.junit.platform.engine.TestEngine"

// The ids engines report, which the engines setting takes; reading them would mean loading each engine.
private val KNOWN_ENGINES =
    mapOf(
        "org.junit.jupiter.engine.JupiterTestEngine" to "junit-jupiter",
        VINTAGE_ENGINE_CLASS to "junit-vintage",
        "org.junit.platform.suite.engine.SuiteTestEngine" to "junit-platform-suite",
        "io.kotest.runner.junit.platform.KotestJunitPlatformTestEngine" to "kotest",
        "org.spekframework.spek2.junit.SpekTestEngine" to "spek2",
        "net.jqwik.engine.JqwikTestEngine" to "jqwik",
        "org.spockframework.runtime.SpockEngine" to "spock",
        "io.cucumber.junit.platform.engine.CucumberTestEngine" to "cucumber",
    )

private fun Path.engineServices(): List<String> =
    servicesText()
        ?.lineSequence()
        ?.map { it.substringBefore('#').trim() }
        ?.filter(String::isNotEmpty)
        ?.toList()
        .orEmpty()

private fun Path.servicesText(): String? =
    when {
        Files.isDirectory(this) -> resolve(ENGINE_SERVICES).takeIf(Files::isRegularFile)?.let(Files::readString)
        fileName.toString().endsWith(".jar") && Files.isRegularFile(this) -> jarServicesText()
        else -> null
    }

private fun Path.jarServicesText(): String? =
    try {
        ZipFile(toFile()).use { it.text(ENGINE_SERVICES) }
    } catch (e: IOException) {
        throw IllegalStateException("Cannot read the classpath entry $this: ${e.message}", e)
    }

private fun ZipFile.text(name: String): String? =
    getEntry(name)?.let { entry -> getInputStream(entry).use { String(it.readBytes()) } }
