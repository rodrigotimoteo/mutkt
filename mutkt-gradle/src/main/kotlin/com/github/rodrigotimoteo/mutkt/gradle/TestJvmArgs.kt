package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.provider.Provider
import org.gradle.api.tasks.testing.Test

// Coverage agents would record the mutant runs and rewrite their data files; other agents, such as a mocking
// library's, stay because the tests may not run without them. The children bring their own system class loader
// (ADR 0014), so the build's, such as the IntelliJ Platform's PathClassLoader, is dropped. So is the IntelliJ
// Platform's coroutines agent, whose Premain class lives in the project's kotlinx-coroutines-core, which a child JVM
// cannot load at startup.
internal fun MutKtTask.readTestJvmArgs(test: Provider<Test>) {
    val args = test.map { withTestWorkerHeap(it.allJvmArgs) }
    testJvmArgs.set(args.map { it.filterNot(::isLeftOut) })
    testJvmArgsLeftOut.set(args.map { it.filter(::isLeftOut) })
}

// Read when the task runs, so the lines are logged once and the configuration cache holds them.
internal fun MutKtTask.leftOutLines(): List<String> =
    testJvmArgsLeftOut.get().map { "MutKt leaves out the test task's JVM argument $it" }

// JaCoCo's jacocoagent.jar, Kover's kover-jvm-agent and the IntelliJ coverage agent Kover used.
private val COVERAGE_AGENT = Regex("jacoco|kover|intellij-coverage", RegexOption.IGNORE_CASE)

// The jar path ends at the ".jar" that the options' '=' or the argument's end follows; a directory may hold '='.
private val AGENT_JAR = Regex("""^-javaagent:(.*?\.jar)(?:=|$)""", RegexOption.IGNORE_CASE)

private fun isLeftOut(arg: String) = isSystemLoader(arg) || isDroppedAgent(arg)

// The literal repeats mutkt-junit's SYSTEM_LOADER, which is internal to that module.
private fun isSystemLoader(arg: String) = arg.startsWith("-Djava.system.class.loader=")

private fun isDroppedAgent(arg: String): Boolean =
    when (val jar = AGENT_JAR.find(arg)?.groupValues?.get(1)) {
        null -> false
        else ->
            jar.substringAfterLast('/').substringAfterLast('\\').let {
                it == "coroutines-javaagent.jar" || COVERAGE_AGENT.containsMatchIn(it)
            }
    }
