# Getting started

From install to reading the first report, for a JVM project. [Android](ANDROID.md) and [Kotlin Multiplatform](kmp.md) have their own pages. Items marked 0.7.0 are not in 0.6.1 ([versions](versions.md)).

## Requirements

- JDK 17 or 21, Gradle 8.11 or later, including 9.x (older Gradle is unsupported and may work: `mutkt` only warns). The `test` task must run on Java 17 or newer too: a JDK 8 or 11 test toolchain fails `mutkt` with a message naming its version.
- The `java`, `kotlin("jvm")` or an Android plugin (AGP 8.4 to 9.x, see [Android](#android)); MutKt fails the build without one.
- Tests on the JUnit Platform. Unset `engines` runs every engine on the test runtime classpath since 0.7.0 (0.6.1 runs `junit-jupiter`); a JVM build with JUnit 4 and no engine needs `engines = setOf("junit-vintage")` ([faq](faq.md#junit-4-cannot-create-launcher-without-at-least-one-testengine)).
- The configuration cache and isolated projects are supported ([faq](faq.md#does-mutkt-work-with-isolated-projects)).
- A green test suite: MutKt runs it once on the original classes first and stops if anything fails ([faq](faq.md#what-about-flaky-tests)). A module without test classes logs `No test classes, nothing to analyse` and writes no report, so the plugin can be applied to every subproject.

## Apply the plugin

From the Gradle Plugin Portal, which Gradle searches by default (the snippets use the latest release, 0.7.0; the [plugin page](https://plugins.gradle.org/plugin/io.github.rodrigotimoteo.mutkt) shows the current version and the [changelog](changelog.md) what each one changed). In `build.gradle.kts`:

```kotlin
plugins {
    kotlin("jvm") version "<kotlin version>"
    id("io.github.rodrigotimoteo.mutkt") version "0.7.0"
}
```

In `build.gradle`:

```groovy
plugins {
    id 'org.jetbrains.kotlin.jvm' version '<kotlin version>'
    id 'io.github.rodrigotimoteo.mutkt' version '0.7.0'
}
```

To try an unreleased change, clone this repository and include it in `settings.gradle.kts` (the setup [dogfood.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/dogfood.md) uses):

```kotlin
pluginManagement {
    includeBuild("../mutkt")
}
// Only needed for @SuppressMutations: resolves io.github.rodrigotimoteo:mutkt-annotations to the clone.
includeBuild("../mutkt")
```

Then apply `id("io.github.rodrigotimoteo.mutkt")` without a version (in `settings.gradle` and `build.gradle`, the same calls with single quotes).

To use Maven Local instead, run `./gradlew publishToMavenLocal -Pmutkt.version=<v>` in the clone, add `mavenLocal()` to `pluginManagement.repositories` (and to `repositories` for `mutkt-annotations`), and apply the plugin with version `<v>`. Without `-Pmutkt.version` the artefacts are published as `0.0.0-SNAPSHOT`.

The mutants run on your project's JUnit Platform. Gradle 9 adds no `junit-platform-launcher` to the test runtime classpath and Gradle 8 adds it to the `test` task only, so when it is missing, `mutkt` resolves it from your repositories at the version of your `junit-platform-engine`. Declaring it skips that lookup:

```kotlin
dependencies {
    testImplementation(platform("org.junit:junit-bom:<junit version>"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
```

If the launcher cannot be resolved (offline, for instance), the mutants run on the Platform bundled with MutKt (1.10.2), which may be older than your engine, and the build logs a warning naming the dependency to add.

## Run

```bash
./gradlew mutkt
```

MutKt mutates the `main` classes with the eight default operators and runs the `test` classes against each mutant, in child JVMs set up like the `test` task. The build log shows the counts per status, the score, a table per class and the survivors grouped by source file, worst first, with their source lines, covering test classes, a hint per operator and the files to add tests to first. Since 0.7.0, while it runs the log also shows a progress line every 15 seconds or 5% of the mutants ([dsl.md](dsl.md#progress)). A summary (the 0.7.0 layout; 0.6.1 groups survivors by method):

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

Hints
  negate-conditionals: no test checks what happens on both sides of the condition

Next: add tests for Parser.kt (1 survivor), Pricing.kt (1 survivor)
```

Score = (KILLED + TIMEOUT) / (all mutants − ERROR). A survivor is a change to your code that no test noticed: add or tighten a test, or, if the change cannot alter behavior, suppress it (see [faq.md](faq.md#equivalent-mutants)). [Survivors](survivors.md) walks through real ones, and [reading the results](results.md) goes through each file.

## Reports

All in `build/reports/mutkt/`, rewritten on every run (a run that fails before scoring, such as on a red test suite, leaves none):

| File | Content |
|---|---|
| `mutation-report.html` | One offline page: source with each mutant and its status |
| `mutation-report.json` | Stryker mutation-testing-elements schema 2, sources included |
| `mutation-report.sarif` | SARIF 2.1.0: survivors and uncovered mutants at their source lines, for code scanning |
| `mutation-report.md` | (0.7.0) Score, status counts and survivors by file, under 60 KB, for a pull request comment |
| `mutkt.txt` | The summary printed in the build log |

The task is up to date until classes, sources, the test classpath or the settings change; an up-to-date run prints nothing.

## GitHub Actions

Warning annotations, SARIF upload and a pull request comment are in [CI and pull requests](ci.md#github-actions).

## Android

MutKt runs on Android application and library modules with AGP 8.4 through 9.x, mutating one variant and running its local unit tests. The build file setup, multi-module builds, JUnit 4 with Robolectric and the unsupported Android module types are on [the Android page](ANDROID.md).

## Configure

```kotlin
mutkt {
    targetClasses.add("com.example.**")
    excludedClasses.add("com.example.generated.**")
    failBelowScore = 80
}
```

In Groovy, the same block works as written (`failBelowScore = 80` assigns the property).

Every property is in [dsl.md](dsl.md); the operators and their ids are in [operators.md](operators.md). `operators.addAll(kotlinOperators)` (0.7.0) adds the Kotlin-specific ones to the defaults ([Kotlin preset](operators.md#kotlin-preset)).

`check` does not run `mutkt`, since it executes the tests once per mutant ([faq](faq.md#why-doesnt-check-run-it)). To opt in:

```kotlin
tasks.check { dependsOn("mutkt") }
```

```groovy
tasks.named('check') { dependsOn 'mutkt' }
```

## Mutate only what a pull request changes

**Since 0.7.0.** `mutkt -Pmutkt.since=origin/master` mutates only what changed against that ref: since 0.8.0 the mutants on the changed lines (`sinceScope = "lines"`, the default), before that every mutant of the changed classes (`sinceScope = "classes"` keeps that) ([CI](ci.md#mutate-only-what-a-pull-request-changes)). A pull request that only edits tests needs `sinceMode = "tests"` (or `"both"`), which mutates the code the changed tests cover ([dsl.md](dsl.md#changed-tests)).

## Keep results between CI runs

`build/mutkt/history.json` holds the results of the last run; cache it on CI ([how](ci.md#keep-results-between-ci-runs)).
