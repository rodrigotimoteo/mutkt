# MutKt

Mutation testing for Kotlin/JVM and Android. Add the Gradle plugin, run your existing JUnit tests against mutated bytecode, get a mutation score. No test changes.

Supported: JDK 17 and 21, Gradle 8.11 or later (including 9.x; older versions are unsupported and may work, with a warning), Android unit tests on AGP 8.4 through 9.x, and (since 0.7.0) the JVM target of Kotlin Multiplatform projects. Instrumented Android tests are not supported.

These pages describe 0.7.0, the latest release; changes since 0.6.1 are marked "since 0.7.0" ([versions](versions.md)).

## Why MutKt

Kotlin compiles much more bytecode than you wrote, and a tool that sees only bytecode mutates all of it. MutKt recognises the generated shapes and leaves them out, so a survivor points at code you wrote.

| Skipped | Examples |
|---|---|
| Compiler-generated members and checks | data class members, enum `values`/`valueOf`, `assert` guards, the suspend state machine, `when` dispatch on strings and enums, SAM wrappers, delegation and `@JvmOverloads` forwarders |
| Compiler plugin and generated sources | kotlinx.serialization, Parcelize, Compose bookkeeping, classes from `build/generated` (KSP, kapt, protobuf) |
| Koin definition lambdas (0.8.0) | the lambdas passed to `single`, `factory`, `scoped`, `viewModel` and `worker` |
| Log-only code (0.7.0) | message lambdas and guards around slf4j, `android.util.Log`, Timber, kotlin-logging and `java.util.logging` calls |

[Noise filters](operators.md#noise-filters) lists every rule and what is still mutated. From 0.7.0 the summary counts what was skipped (`Skipped as noise: ...`, [skipped-site counts](operators.md#skipped-site-counts)).

## Quick start

In `build.gradle.kts` of a project that applies `kotlin("jvm")`, `java` or an Android plugin and has JUnit 5 tests:

```kotlin
plugins {
    id("io.github.rodrigotimoteo.mutkt") version "0.7.0"
}
```

```bash
./gradlew mutkt
```

The task runs your tests once on the original classes, then against each mutant, and prints the score and the surviving mutants in the build log ([a sample report](getting-started.md#run)). Reports land in `build/reports/mutkt/` ([reading the results](results.md)).

## Where to go

| You want to | Page |
|---|---|
| Set it up | [JVM](getting-started.md), [Android](ANDROID.md), [Kotlin Multiplatform](kmp.md) |
| Understand a result | [Mutants](mutants.md), [statuses and score](statuses.md), [survivors](survivors.md) |
| Run it on pull requests | [CI and pull requests](ci.md) |
| Look up a setting or operator | [Gradle DSL](dsl.md), [operators](operators.md), [API reference](https://rodrigotimoteo.github.io/mutkt/api/) |
| Fix a failure | [Troubleshooting](troubleshooting.md), [errors and exit codes](errors.md), [FAQ](faq.md) |
| Upgrade | [Migration](migration.md), [changelog](changelog.md) |
