# Errors and exit codes

Messages that fail the `mutkt` task or the build, by stage. Find the start of your message here; for symptoms without a message, see [troubleshooting](troubleshooting.md). Text in `<...>` varies.

## Exit codes

MutKt defines no exit codes of its own: a failed task fails the build, and Gradle exits non-zero. The codes in messages are those of a child test JVM.

| Child JVM ends with | Result |
|---|---|
| A `System.exit` of the mutant, once tests started | KILLED, `JVM exit <code>` |
| Code 3 after an error in MutKt's own code | ERROR `Forked test JVM failed (exit code 3) while running a mutant: ...` |
| A signal (code above 128, such as 137) | ERROR `killed by signal <n>` |
| `OutOfMemoryError` (0.7.0) | ERROR `the test JVM ran out of memory` |

An ERROR for a child that ended abnormally (an exit code 3, a signal, a child that fails to start) ends with `. Last stderr: <line> | <line> | ...`: the last 20 lines the child wrote to stderr since the mutant started, without stack frames (`\tat ...`, `... n more`) or control characters, at most 2048 characters with the oldest cut first, joined with ` | ` so the report keeps it on one line. Nothing is added when the child wrote nothing to stderr, and a test's stdout is never included. The child's stderr may hold whatever the tests print there, such as paths.

An `OutOfMemoryError` reads the same before or after the tests start (0.7.0); a child that served earlier mutants runs that mutant once more on a fresh one first. A Test task's `-XX:+ExitOnOutOfMemoryError` and `-XX:+CrashOnOutOfMemoryError` are turned off in child JVMs (0.7.0), since either ends the JVM before MutKt sees the error.

`-XX:OnOutOfMemoryError=<cmd>` stays in place: the child runs the command at its first `OutOfMemoryError`, even one a test catches. A command that kills the JVM, such as `kill -9 %p`, reads as ERROR `killed by signal <n>`; remove the flag from the Test task for MutKt runs to get the results above.

Code 117 is the status of a child too short of memory to report it, so a `System.exit(117)` or `halt(117)`, before or after the tests start, also reads as `the test JVM ran out of memory`.

Details: [what counts as killed](faq.md#what-counts-as-killed).

## Configuration

| Message | Fix |
|---|---|
| `MutKt requires Android Gradle plugin 8.4 or later` (0.7.0) | Upgrade the plugin; the message also says the version it found |
| Warning `MutKt supports Gradle 8.11 or later and this build runs Gradle <v>` (0.7.0) | Not an error: older Gradle is untested and unsupported but may work. Upgrade if the build fails |
| `MutKt requires the Java, Kotlin JVM, Kotlin Multiplatform or Android plugin` | Apply one of them (0.6.1 does not list Multiplatform) |
| `MutKt cannot load the Android Gradle plugin's classes` (or `the Kotlin Gradle plugin's`) | [Declare both plugins in the same or a parent block](faq.md#android-mutkt-cannot-load-the-android-gradle-plugins-classes) |
| `MutKt variant '<v>' has no unit tests`, `MutKt cannot find variant`, `MutKt found several debug variants` | [Set `variant`](ANDROID.md) to one the message lists |
| `MutKt found several JVM targets`, `MutKt needs a JVM target` (0.7.0) | [Set `target`](kmp.md#choosing-the-target) |
| `MutKt cannot find testTask`, `... is not a Test task` | [Name a Test task of the project](dsl.md#test-task) |
| `failBelowScore must be between 0 and 100`, `samplePercent must be between 1 and 100`, `timeBudgetMinutes must be at least 1` | Fix the value |

## Before the tests run

| Message | Fix |
|---|---|
| `MutKt runs the tests on the test task's Java launcher, which is Java <n>` | [Use a Java 17 or newer test toolchain](dsl.md#child-jvms) |
| `The test runtime classpath registers no JUnit Platform engine` | Add the engine, or for JUnit 4 [select vintage](faq.md#junit-4-cannot-create-launcher-without-at-least-one-testengine) |
| `engines contains <id>, but the test runtime classpath ...` | [Remove the id or add the engine](dsl.md#engines) |
| `The 'junit-vintage' engine is selected but the test runtime classpath has its own JUnit Platform` | Add `junit-vintage-engine` of your Platform version to `testRuntimeOnly` |
| `Every target class was skipped, so there is nothing to mutate` (0.7.0) | Read the warnings above it: each skipped class names its reason ([Why was a class skipped?](faq.md#why-was-a-class-skipped)) |
| `No test class matches the include patterns` | [Fix the Test task's filter](dsl.md#the-test-tasks-filter) |
| `The test JVM arguments set java.system.class.loader` | Only 0.6.1 fails on this: [IntelliJ Platform](troubleshooting.md#intellij-platform-plugins) |
| `Classes defined both in main and in another source set`, `Class <path> is in both` | Rename or remove one copy ([test JVMs](dsl.md#child-jvms)) |
| `since needs git`, `since = '<ref>' ...` (0.7.0), `sinceScope must be 'lines' or 'classes'`, `sinceScope needs since`, `sinceMode must be 'changes', 'tests' or 'both'`, `sinceMode needs since` (0.8.0) | [Fetch the ref](dsl.md#changed-classes-only) |
| `No such mutant`, `mutkt.mutants ...` (0.7.0) | [Copy an id from the latest JSON report](dsl.md#replaying-mutants) |

## Baseline and test JVMs

| Message | Fix |
|---|---|
| `The tests fail on the original classes, so no mutant was scored` | Read `baseline-failures.txt`; [why the `test` task can pass](faq.md#why-do-tests-pass-with-the-test-task-but-fail-in-mutkt) |
| `No test ran in the baseline, so no mutant was scored` | [The message names the setting that left no test](dsl.md#baseline) |
| `the test JVM exited with code <n> on the original classes` | A test or the code calls `System.exit`: [exclude it](dsl.md#test-classes) |
| `Forked test JVM failed to start <n> times in a row`, `... for <n> mutants in a row` | Check the Test task's JVM arguments and memory; the message ends with the child's last output |

## After the mutants

| Message | Fix |
|---|---|
| `Mutation score <x>% is below the threshold` | [Score gate](dsl.md#score-gate) |
| `<n> survivors are not in the MutKt survivor baseline` | Kill them or [update the baseline](dsl.md#survivor-baseline) |
| `timeoutMs (<t>) is shorter than the tests` | [Raise or unset `timeoutMs`](tuning.md#timeouts) |
| `Skipped a <operator> mutant of <class>: Method too large: …` (or `Class too large: …`) | Not a failure: that mutant is in no report and not scored; [why](faq.md#why-was-a-mutant-skipped-as-too-large) |
| `All <n> mutants ended in ERROR` | Read the causes in the report ([troubleshooting](troubleshooting.md#results-that-look-wrong)) |
| `The MutKt result history <path> is corrupt` | [Delete the file](dsl.md#result-history) |
| `The MutKt survivor baseline <path> is corrupt` | [Fix it or regenerate it](dsl.md#survivor-baseline) |
