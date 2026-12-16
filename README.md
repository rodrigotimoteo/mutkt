# MutKt

[![Gradle Plugin Portal](https://img.shields.io/gradle-plugin-portal/v/io.github.rodrigotimoteo.mutkt?label=plugin)](https://plugins.gradle.org/plugin/io.github.rodrigotimoteo.mutkt)

Mutation testing for Kotlin/JVM and Android. Add the Gradle plugin, run your existing JUnit tests against mutated bytecode, get a mutation score. No test changes.

**Status:** pre-1.0. Releases are on Maven Central and the [Gradle Plugin Portal](https://plugins.gradle.org/plugin/io.github.rodrigotimoteo.mutkt); the latest version is in the badge above and is the top released entry of the [changelog](CHANGELOG.md). The previous implementation is tag `v0.3.3` (branch `old-master`); [docs/migration.md](docs/migration.md) lists what changed.

## What MutKt skips

Kotlin compiles much more bytecode than you wrote, and a tool that sees only bytecode mutates all of it. MutKt recognises the generated shapes and leaves them out, so a survivor points at code you wrote. Your own branches and calls are never filtered, except code that only logs. Examples (the filter table is in [operators](docs/operators.md#noise-filters); entries marked 0.7.0 are in the next release, not in 0.6.1):

- **Compose plumbing.** In a `@Composable`, the `Composer` calls, the `$changed` and `$default` bit tests and the `remember` cache; your conditions and calls stay.
- **Inlined library code.** The bodies kotlinc copies into your methods from inline functions such as `map` and `filter`, and (0.7.0) from `@InlineOnly` functions such as `isEmpty` and `takeIf`; the lambdas you pass stay.
- **Coroutine state machines.** The continuation prologue and the `COROUTINE_SUSPENDED` checks of a suspend function.
- **Generated members.** `equals`, `hashCode`, `toString`, `copy` and `componentN` of a data class, an enum's `values()`, and (0.7.0) getters and setters that only read or write their field.
- **Generated sources and plugin output.** Classes from KSP and kapt, kotlinx.serialization `$$serializer` classes and Parcelize creators, and (0.7.0) classes from antlr and jooq and Koin compiler plugin modules.
- **Log-only code (0.7.0).** The lambda of `log.info { ... }` and a guard that only builds a message and logs (slf4j, `android.util.Log`, Timber, kotlin-logging, `java.util.logging`); `logFunctions` adds your own loggers.

From 0.7.0, each skip is counted in the summary (`Skipped as noise: ...`) and in `config.skipped` of the JSON report. For example, in a run of a development build of 0.7.0 (the report predates the version field), with `samplePercent` at 25, on [teja2495/quick-search](https://github.com/teja2495/quick-search), a Compose app from a corpus of public projects, the rules left out 40,131 Compose plumbing sites, 22,653 data class member sites, 6,930 inlined-body sites and 2,177 coroutine plumbing sites (72,349 sites over all rules), and the module has 36,129 mutants (9,033 ran, 27,096 were left out by the sample). A site is counted once per enabled operator ([skipped-site counts](docs/operators.md#skipped-site-counts)).

## Quick start

Supported: JDK 17 and 21, Gradle 8.11 or later (including 9.x; older versions are unsupported and may work, with a warning), Android unit tests on AGP 8.4 through 9.x ([Android setup](docs/ANDROID.md)), and the JVM target of Kotlin Multiplatform projects on KGP 2.1.10 or later ([Kotlin Multiplatform](docs/kmp.md)). Instrumented Android tests, and native, JS and wasm targets, are not supported.

In `build.gradle.kts` of a project that applies `kotlin("jvm")`, `kotlin("multiplatform")`, `java` or an Android plugin and has JUnit 5 tests, add the plugin (0.7.0 is the latest release, see the badge above):

```kotlin
plugins {
    id("io.github.rodrigotimoteo.mutkt") version "0.7.0"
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

MutKt 0.7.0 produced reports for 421 public Kotlin and Android projects, 361,459 mutants in all (mean score 29.9%, median 21.4%), each run on a slice of one module with the project's own tests and a 6-minute budget. Of the 719 entries of the corpus, 642 ran before time ran out and 221 of those stopped before a report, mostly on their own builds or tests: [docs/benchmark-0.7.0.md](docs/benchmark-0.7.0.md). The 0.6.1 run (111 projects, 31,584 mutants) is in [docs/benchmark-0.6.1.md](docs/benchmark-0.6.1.md), and the 0.6.0 gate repos are in [docs/benchmark.md](docs/benchmark.md).

Against PITest 1.30.2 with its default mutators and no Kotlin plugin (Arcmutate's needs a licence and was not measured), on 13 public projects with a development build of 0.7.0 (the projects come from MutKt's own tuning corpus, and the one auditor of the sample, an AI assistant working on MutKt, was not blind; PITest did not finish on a 14th project; [method, per-repo numbers and where PITest does better](docs/vs-pitest.md)):

| Total over 13 repos | MutKt | PITest |
|---|---|---|
| Mutants | 2,899 | 12,581 |
| Low-value or generated, in a sample of 260 | 9 (3%) | 108 (42%) |
| Wall time, 4 threads | 1205 s | 826 s |

## Docs

The guides and the API reference are published at <https://rodrigotimoteo.github.io/mutkt/>.

- [Getting started](docs/getting-started.md)
- [Android](docs/ANDROID.md)
- [Kotlin Multiplatform](docs/kmp.md)
- [DSL reference](docs/dsl.md)
- [Operators](docs/operators.md)
- [What to do with a survivor](docs/survivors.md)
- [FAQ](docs/faq.md)
- [Migration](docs/migration.md)
- [API reference](https://rodrigotimoteo.github.io/mutkt/api/)

Contributor and agent rules: [AGENTS.md](AGENTS.md). License: [LICENSE](LICENSE).