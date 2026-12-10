# MutKt

Mutation testing for Kotlin/JVM and Android. Add the Gradle plugin, run your existing JUnit tests against mutated bytecode, get a mutation score. No test changes.

Supported: JDK 17 and 21, Gradle 8.11 or later (including 9.x), and Android unit tests on AGP 8.4 through 9.x. Instrumented Android tests are not supported.

## Quick start

In `build.gradle.kts` of a project that applies `kotlin("jvm")`, `java` or an Android plugin and has JUnit 5 tests:

```kotlin
plugins {
    id("io.github.rodrigotimoteo.mutkt") version "0.6.1"
}
```

```bash
./gradlew mutkt
```

The task runs your tests once on the original classes, then once per mutant, and prints the score and the surviving mutants in the build log ([a sample report](getting-started.md#run)). Reports land in `build/reports/mutkt/`: `mutation-report.html` (one offline page), `mutation-report.json` (Stryker schema), `mutation-report.sarif` (SARIF 2.1.0, for GitHub code scanning), `mutation-report.md` (a short page for a pull request comment) and `mutkt.txt` (the printed summary).

## Next

- [Getting started](getting-started.md): setup, reading the report, CI
- [Android](ANDROID.md): variants, Robolectric, troubleshooting
- [Gradle DSL](dsl.md): every `mutkt { }` property
- [Operators](operators.md): what gets mutated
- [Survivors](survivors.md): what to do with a survivor, with real examples
- [FAQ](faq.md): statuses, timeouts, flaky tests, troubleshooting
- [Benchmark, 0.6.1](benchmark-0.6.1.md): 111 public projects, 31,584 mutants
- [Migration](migration.md): 0.6.0 to 0.6.1, and from 0.3.x
- [API reference](https://rodrigotimoteo.github.io/mutkt/api/)
