# MutKt and PITest

Both tools run on the same module of 14 public Kotlin projects, with each project's own tests. PITest produced a report for 13 of them, so totals cover those 13.

The short version: PITest made 4.3 times as many mutants and was faster on most repos. In a sample, about 4 in 10 of its mutants and about 1 in 30 of MutKt's were low-value or generated.

## Method

- **MutKt**: a development build of 0.7.0, built from commit `2cd86ddb`, default operators.
- **PITest**: 1.30.2 with its default mutators. Plugins: `info.solidsoft.pitest` 1.19.0, or the community Android fork `pl.droidsonroids.pitest` 0.3.0, since PITest's Gradle plugin has no Android support. `pitest-junit5-plugin` 1.2.3 where the module uses JUnit 5 or Kotest.
- **No Kotlin plugin for PITest.** The maintained one, [Arcmutate](https://docs.arcmutate.com/docs/kotlin.html), needs a purchased or granted licence; the open-source `pitest/pitest-kotlin` is archived. Arcmutate says it removes much of the Kotlin noise counted here. **It was not measured.**
- **Same inputs**: module, `targetClasses`, JDK (17 or 21, per repo), 4 threads each, all tests of the module. Both are injected by init script, so the checkouts are not edited.
- **Timeouts**: defaults, except that MutKt ran Tusky with the corpus setting `timeoutMs = 120000`.
- **History off**: MutKt's result history was deleted before each timed run; PITest's was not enabled.
- **Wall time**: one Gradle invocation with `--no-daemon --no-build-cache --no-configuration-cache`, after an untimed run of the unit tests under the same init script, so compilation is excluded. Gradle startup and configuration are included.
- **Machine**: Apple M3 Pro, 11 cores, 18 GB, macOS 26. Runs were sequential, one tool at a time, but the machine was shared: the 1-minute load average after a run was between 2.3 and 12.11. Times are single runs. An earlier pass gave MutKt times within 4 s (nine repos) and PITest times within 3 s (six repos) of the ones below.
- **Score**, the same formula for both: (killed + timeout) / (mutants - errors), no-coverage mutants included.
- **Low-value or generated**: a seeded random sample of 20 mutants per tool and repo (260 per tool over the 13 repos), each read against its source line and, where unclear, the bytecode. A mutant counts when the mutated instruction was emitted by the compiler or a code generator, or copied from a library inline function, and the source line has no counterpart: null-check intrinsics, generated property accessors, `Unit` returns, coroutine machinery, generated classes, inlined loops, Compose runtime calls and bit tests. It also counts when it only removes a log call, which is written code but rarely worth a test. A `?.`, `?:`, `when` branch or the condition of `takeIf` or `check` is written code.

## Results

M is MutKt, P is PITest. Low-value is the count of low-value or generated mutants in the sample of 20.

| Repo | Module | Mutants M | Mutants P | Low-value M | Low-value P | Survived M | Survived P | Score M | Score P | Seconds M | Seconds P |
|---|---|---|---|---|---|---|---|---|---|---|---|
| [http4k](https://github.com/http4k/http4k) | :http4k-security-digest | 51 | 120 | 0 | 5 | 4 | 23 | 88.2% | 75.0% | 21 | 16 |
| [strikt](https://github.com/robfletcher/strikt) | :strikt-core | 366 | 940 | 0 | 7 | 14 | 1 | 83.1% | 82.3% | 75 | 34 |
| [spring-petclinic-kotlin](https://github.com/spring-petclinic/spring-petclinic-kotlin) | : | 44 | 114 | 0 | 8 | 7 | 29 | 72.7% | 63.2% | 113 | 41 |
| [gradle-semver-plugin](https://github.com/figureai/gradle-semver-plugin) | : | 147 | 374 | 0 | 6 | 0 | 3 | 18.4% | 9.1% | 18 | 284 |
| [diffuse](https://github.com/JakeWharton/diffuse) | :formats | 204 | 453 | 0 | 9 | 8 | 50 | 25.0% | 21.0% | 9 | 11 |
| [nowinandroid](https://github.com/android/nowinandroid) (Android) | :core:data | 35 | 314 | 5 | 16 | 10 | 65 | 48.6% | 21.7% | 16 | 44 |
| [architecture-samples](https://github.com/android/architecture-samples) (Android) | :app | 78 | 4019 | 3 | 18 | 2 | 72 | 52.6% | 4.1% | 18 | 55 |
| [pluto](https://github.com/androidPluto/pluto) (Android) | :pluto:lib | 291 | 1453 | 0 | 7 | 0 | 7 | 1.4% | 1.4% | 14 | 12 |
| [chucker](https://github.com/ChuckerTeam/chucker) (Android) | :library | 592 | 2375 | 0 | 10 | 27 | 513 | 40.4% | 17.1% | 373 | 124 |
| [Tusky](https://github.com/tuskyapp/Tusky) (Android) | :app | 703 | 1250 | 0 | 4 | 45 | 64 | 26.6% | 22.6% | 312 | 126 |
| [detekt](https://github.com/detekt/detekt) | :detekt-rules-complexity | 170 | 452 | 1 | 7 | 17 | 85 | 88.8% | 75.4% | 150 | 34 |
| [dgs-codegen](https://github.com/Netflix/dgs-codegen) | :graphql-dgs-codegen-shared-core | 70 | 182 | 0 | 9 | 0 | 36 | 98.6% | 68.1% | 29 | 14 |
| [ktor-openapi-tools](https://github.com/smiley4/ktor-openapi-tools) | :ktor-openapi | 148 | 535 | 0 | 2 | 52 | 117 | 45.9% | 62.1% | 57 | 31 |
| **Total, 13 repos** | | **2899** | **12581** | **9/260** | **108/260** | **186** | **1065** | | | **1205** | **826** |
| [kotlin-process](https://github.com/pgreze/kotlin-process) | : | 34 | did not finish | 3 | | 6 | | 82.4% | | 268 | |

Low-value or generated mutants by cause, over the same 13 repos:

| Cause | MutKt | PITest |
|---|---|---|
| Compiler or generator output | 7 | 68 |
| Library inline function | 0 | 24 |
| Compose | 2 | 14 |
| Logging | 0 | 2 |

Scores are not comparable across the two tools: they score different sets of mutants. Survivors were not audited as a group, so the table does not say how many of either tool's survivors are worth a test.

Over all 14 repos, MutKt's low-value or generated mutants were of four kinds: a branch kotlinc adds when it passes a `Boolean` on inside a coroutine or suspend lambda, Compose `$changed` tests in the lambda of a lazy list's `items`, a `Unit` result of a suspend lambda, and a companion object's property getter.

## What it took to run PITest

| Where | What happened with the defaults | What the script does |
|---|---|---|
| all | Default `targetTests` looks only inside `targetClasses` | `targetTests = ['*']` |
| spring-petclinic-kotlin | `Coverage generation minion exited abnormally`; the log says `OutputDirectoryCreator not available; probably due to unaligned versions` | Lets the project pick the JUnit Platform launcher |
| nowinandroid, chucker, Tusky | `tests did not pass without mutation`: 15, 14 and 45 tests | Gives PITest the unit test task's classpath (Android modules) |
| chucker, Tusky, with `excludeMockableAndroidJar` (the fork's advice for Robolectric) | `Could not find class definition for android/view/View` (or another `android` class) | Not used |
| kotlin-process | Coverage run never finished: a `cat` process started by a test never returned, and the run was stopped by hand after 10 hours | Nothing |

MutKt needed no per-repo change beyond the corpus entry (the repo's test engines and `targetClasses`, and Tusky's timeout). The script turns isolated projects off for both tools, for nowinandroid.

## Why not PITest?

PITest is the established mutation testing tool for the JVM, and for some projects it is the better choice.

Where PITest does better:

- **Speed.** It was faster on 9 of the 13 repos and took 31% less time in total, on 4.3 times as many mutants. On chucker it took 124 s against MutKt's 373 s. MutKt was faster on diffuse, nowinandroid, architecture-samples and gradle-semver-plugin.
- **More mutators by default.** It removes `void` calls out of the box, which can show a setter or a listener registration that no test checks. MutKt has this as the opt-in [`void-method-calls`](operators.md).
- **Little noise on some code.** On ktor-openapi-tools, where many of its mutants remove setter calls, only 2 of 20 sampled mutants were low-value or generated.
- **Beyond Gradle and Kotlin.** PITest runs from Maven, Ant and the command line, and from Gradle through third-party plugins. MutKt runs only as a Gradle plugin. Not measured here.

Where MutKt differs, on these runs:

- **Less noise without a licence.** 3% of sampled mutants were low-value or generated, against 42% for PITest without a Kotlin plugin.
- **Android and coroutine modules.** PITest needed a community plugin and, on three of five Android repos, a classpath change.

## Limits

- **The repos favour MutKt.** They come from the corpora its noise filters were developed on. Its share of low-value or generated mutants on code it has not seen is likely higher.
- **One auditor**, an AI assistant working on MutKt, not blind to which tool made a mutant. Every verdict is in [vs-pitest-audit.json](https://github.com/rodrigotimoteo/mutkt/blob/master/tools/e2e/vs-pitest-audit.json), by sample number.
- **Small samples**: 20 per tool and repo. The totals weigh every repo the same, whatever its mutant count.
- **Not measured**: Arcmutate, PITest's stronger mutator groups, MutKt's opt-in operators, incremental runs, memory, equivalent mutants, and whether the two tools agree on the same source change.

## Reproduce

Needs JDK 17 and 21, an Android SDK for the Android repos, and network access. The script finds JDKs with macOS `java_home`, or else at `$MUTKT_JDKS/jdk-<N>` (default `~/jdks`). The pinned commits are in [corpus.json](https://github.com/rodrigotimoteo/mutkt/blob/master/tools/e2e/corpus.json) and [vs-pitest-extra.json](https://github.com/rodrigotimoteo/mutkt/blob/master/tools/e2e/vs-pitest-extra.json).

```bash
tools/e2e/vs-pitest.sh http4k strikt spring-petclinic-kotlin gradle-semver-plugin diffuse \
  nowinandroid architecture-samples pluto chucker tusky
tools/e2e/vs-pitest.sh --corpus tools/e2e/vs-pitest-extra.json detekt dgs-codegen ktor-openapi
```

Reports, logs and times land in `~/.cache/mutkt-vs-pitest/results`. To read a sample beside its source:

```bash
python3 -I tools/e2e/vs-pitest.py sample ~/.cache/mutkt-vs-pitest/results strikt ~/.cache/mutkt-vs-pitest/repos/strikt
```

The audit's sample numbers hold for the reports of this run; a tool version or a filter change gives another sample. `kotlin-process` is left out of the command: in its PITest run a `cat` process started by a test never returned.
