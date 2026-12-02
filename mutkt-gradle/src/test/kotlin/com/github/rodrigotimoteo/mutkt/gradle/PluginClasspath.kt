package com.github.rodrigotimoteo.mutkt.gradle

import java.io.File
import java.util.Properties

/** What withPluginClasspath() would inject: the plugin and its runtime dependencies, for a buildscript classpath. */
internal val MUTKT_PLUGIN_CLASSPATH: List<File> =
    Properties()
        .apply {
            TestKitProject::class.java
                .getResourceAsStream("/plugin-under-test-metadata.properties")
                .use(::load)
        }.getProperty("implementation-classpath")
        .split(File.pathSeparator)
        .map(::File)

internal fun mutktPluginClasspath() =
    "classpath files(${MUTKT_PLUGIN_CLASSPATH.joinToString { "'${it.invariantSeparatorsPath}'" }})"
