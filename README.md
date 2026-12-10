# MutKt

Mutation testing for Kotlin/JVM and Android. Add the Gradle plugin, run your existing JUnit tests against mutated bytecode, get a mutation score. No test changes.

**Status:** pre-1.0. Releases are on Maven Central and the [Gradle Plugin Portal](https://plugins.gradle.org/plugin/io.github.rodrigotimoteo.mutkt); the latest version is the top entry of the [changelog](CHANGELOG.md). The previous implementation is tag `v0.3.3` (branch `old-master`); [docs/migration.md](docs/migration.md) lists what changed.

## Quick start

Supported: JDK 17 and 21, Gradle 8.11 or later (including 9.x), Android unit tests on AGP 8.4 through 9.x ([Android setup](docs/ANDROID.md)), and the JVM target of Kotlin Multiplatform projects on KGP 2.1.10 or later ([Kotlin Multiplatform](docs/kmp.md)). Instrumented Android tests, and native, JS and wasm targets, are not supported.

In `build.gradle.kts` of a project that applies `kotlin("jvm")`, `kotlin("multiplatform")`, `java` or an Android plugin and has JUnit 5 tests, replace `<version>` with the latest release:

```kotlin
plugins {
    id("io.github.rodrigotimoteo.mutkt") version "<version>"
}
```

```bash
./gradlew mutkt
```

For Kotlin-specific mutants (`when` branches, null checks, `copy`, stdlib calls) on top of the default operators, add one line ([operators](docs/operators.md#kotlin-preset)):

```kotlin
mutkt {
    operators.addAll(kotlinOperators)
}
```

The task runs your tests once on the original classes, then once per mutant, and prints the score and the surviving mutants:

```text
Mutation report
Mutants: 16
  KILLED       13
  SURVIVED     2
  TIMEOUT      1
  NO_COVERAGE  0
  ERROR        0
Killed 13 (assertions 11, exceptions 2)
Score: 87.5% (13 killed, 1 timed out)

Class                Detected  Score
com.example.Parser       9/10  90.0%
com.example.Pricing       5/6  83.3%

Survivors (2 in 2 files)
com/example/Parser.kt  1 survivor
  line 42  negate-conditionals  ifeq -> ifne  covered by ParserTest
        41 | val text = input.trim()
    >   42 | if (text.isEmpty()) {
...
```

Reports land in `build/reports/mutkt/`: `mutation-report.html` (one offline page), `mutation-report.json` (Stryker schema), `mutation-report.sarif` (SARIF 2.1.0, for GitHub code scanning), `mutation-report.md` (a short page for a pull request comment) and `mutkt.txt` (the printed summary). A survivor is a change to your code that no test noticed; [getting started](docs/getting-started.md) covers reading the report, Groovy DSL and CI.

## Benchmark

MutKt 0.6.1 produced reports for 111 public Kotlin projects, 31,584 mutants in all, each run on a slice of one module with the project's own tests: [docs/benchmark-0.6.1.md](docs/benchmark-0.6.1.md). The 0.6.0 gate repos are in [docs/benchmark.md](docs/benchmark.md).

## Docs

The guides and the API reference are published at <https://rodrigotimoteo.github.io/mutkt/>.

- [Getting started](docs/getting-started.md)
- [Android](docs/ANDROID.md)
- [Kotlin Multiplatform](docs/kmp.md)
- [DSL reference](docs/dsl.md)
- [Operators](docs/operators.md)
- [FAQ](docs/faq.md)
- [Migration](docs/migration.md)
- [API reference](https://rodrigotimoteo.github.io/mutkt/api/)

Contributor and agent rules: [AGENTS.md](AGENTS.md). License: [LICENSE](LICENSE).