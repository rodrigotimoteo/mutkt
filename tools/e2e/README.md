# End-to-end suite

Runs MutKt, built from this working tree, on real open-source repos pinned in `corpus.json` and checks each mutation report against `expectations/<name>.json`. Local only: nothing here runs in CI. Run it before a release (see [release.md](../../docs/release.md)).

```bash
tools/e2e/run.sh                     # every repo in tools/e2e/corpus.json
tools/e2e/run.sh <name>              # one repo
tools/e2e/run.sh --corpus <file> [<name>]
tools/e2e/selftest/run.sh            # the runner's own test, on a local fixture
```

Needs macOS or Linux, git, `python3`, every JDK the corpus names and, for Android repos, an Android SDK (`ANDROID_HOME`) and the network. See [Linux](#linux) for the JDK layout and [Queue](#queue) for long runs.

## Linux

Each repo's `jdk` N is looked up in `$MUTKT_JDKS/jdk-<N>` (default `~/jdks/jdk-<N>`) when `/usr/libexec/java_home` is absent, or whenever `MUTKT_JDKS` is set. A missing one fails that repo with a message naming the expected directory. User-space JDKs are enough, no root needed:

```bash
ls ~/jdks            # jdk-17  jdk-21, each with bin/java
```

Android repos need an Android SDK and are skipped on a box without one.

## Queue

`tools/e2e/queue.sh <corpus.json> <reports-dir> <repo>...` runs `run.sh` on each repo in turn (output in `<reports-dir>/<name>.txt`), copies its `mutation-report.json` to `<reports-dir>/<name>.json` and appends `<name> rc=<exit> minutes=<n> report=yes|no reason=<first FAIL detail, at most 80 characters>` to `<reports-dir>/queue.log` (`reason` is empty when the run printed no FAIL row). When the copy worked and less than 30 GB is free, the repo's checkout is removed once its run has ended (builds are then not incremental). A failed repo does not stop the queue. `<reports-dir>` feeds `e2e.py operators` and `benchmark.py`.

## What a run does

1. Publishes the plugin and its modules at version `0.0.0-e2e` to `build/e2e-repo` with the repository's own wrapper, unsigned.
2. For each repo: fetches its pinned `commit` into `~/.cache/mutkt-e2e/repos/<name>` (`MUTKT_E2E_CACHE` moves the cache), checks it out over any local changes and removes untracked files; ignored files such as `build/` stay, so reruns are incremental. It then runs `git submodule update --init --recursive` (a failure is tolerated), makes `gradlew` executable and, when the repo has no `gradlew`, prints `FAIL no gradle wrapper` without building.
3. Runs `<module>:mutkt` from the repo's directory with its own `gradlew`, `JAVA_HOME` set from `jdk`, `--dependency-verification lenient` (MutKt's artifacts are in no repo's verification metadata), the init script `mutkt-e2e.init.gradle` and the entry's optional `gradleArgs`. Gradle's output goes to `~/.cache/mutkt-e2e/logs/<name>.log`.

`gradleArgs` is an array of extra Gradle arguments for every Gradle call on that repo, such as `["-PossrhToken=unused"]` for a build script that reads a publishing property at configuration time. Values are placeholders, never credentials; each must be a non-empty single-line string.
4. Checks `<module dir>/build/reports/mutkt/mutation-report.json`: the entry's `moduleDir`, or the module path with `:` read as `/` with `e2e.py check`.
5. Prints a table with one PASS or FAIL line per repo and the broken expectations under it, and exits 1 when any repo fails. A repo that fails (checkout, patch, build or check) does not stop the run.

## Build scans

The runner never publishes a build scan: scans carry the user name, host name and paths. Every Gradle call into a corpus repo gets `--no-scan`, which also beats a build's own `develocity { buildScan { publishing.onlyIf { true } } }` (checked with Develocity 3.18.2). An init script cannot do the same: Develocity publishes when any `onlyIf` holds, so adding `onlyIf { false }` changes nothing. As a guard, a repo whose log contains `Publishing build scan` or `gradle.com/s/` fails with `build scan published`: delete that scan at the URL in the log.

## Applying the plugin

The init script changes only the main build, never an included build (whose exclusive repository content would reject an added buildscript repository). It adds `build/e2e-repo`, the Plugin Portal, Google and Maven Central to `pluginManagement`. Then, by the entry's `apply`:

- `init-script`: adds `mutkt-gradle` to the root project's buildscript classpath and applies MutKt by id to `module` once its Java or Android plugin is applied. It never reads another project's model, so it works under isolated projects.
- `patch`: applies `patch` (a path relative to the corpus file) with `git apply`; the patch adds `id("io.github.rodrigotimoteo.mutkt") version "0.0.0-e2e"` to the module's `plugins { }` block.

The init script also adds the local repository (restricted to the group `io.github.rodrigotimoteo`) to the settings' `dependencyResolutionManagement` and to every project that declares its own repositories, so `mutkt-annotations` resolves in Android, KMP and plain builds.

Both modes then set the entry's `mutkt` values (`targetClasses`, `threads`, `timeoutMs`, `operators`), `variant`, and `engines` from `tests`: `jupiter` is `junit-jupiter`, `vintage` and `robolectric` are `junit-vintage`, `kotest` is `kotest`.

When the entry sets no `variant` and the module is an Android module, the init script picks it: the first variant, sorted by name, of build type `debug` with unit tests enabled (read from AGP's public `androidComponents.beforeVariants`), such as `fossDebug`, and prints `e2e: variant <name>`. With no such variant MutKt's default `debug` stays.

MutKt sees AGP's classes only when AGP is declared in the same or a parent `plugins { }` scope. Init-script mode puts MutKt in the root's class loader, so it works when the root declares AGP (`alias(libs.plugins.android.application) apply false`, as most Android projects do) or the module is the root. When only the module declares AGP, the run fails with `MutKt cannot load the Android Gradle plugin's classes` and the table says so: switch that entry to patch mode. Make the patch from a clean checkout of the pinned commit (`git diff > tools/e2e/patches/<name>.patch`).

## Expectations

`e2e.py check` fails a repo when:

- the number of mutants is outside `mutants.min..max`;
- the score, (Killed + Timeout) / (all − RuntimeError) as in the console summary, is outside `score.min..max`, or there is none;
- more than `maxError` mutants ended in ERROR (`RuntimeError`);
- an id in `operators` produced no mutant;
- a glob in `mustNotContain` (MutKt's class globs: `*` within a package segment, `**` across them) matches a mutated class;
- a `files` entry has fewer Killed, Survived or NoCoverage mutants than its `killedAtLeast`, `survivedAtLeast` or `noCoverageAtLeast`. Its `path` is the file's path in the repo; it matches the report entry it ends with (`<package dir>/<file>`).

`risks` and `note` are for people only.

## Comparing two runs

`python3 -I tools/e2e/e2e.py compare <old report> <new report>` matches mutants by id and prints how many kept their status, how many went from Survived to NoCoverage and how many ran the whole suite (no `coveredBy`), then one line per other change with the mutant's `coveredBy` and its old `killedBy`. It exits 1 when there is such a line.

## Operator statistics

`python3 -I tools/e2e/e2e.py operators <reports dir> [--sample N]` reads every `*.json` Stryker report in a directory (one per repo, for instance copied from a release gate run) and prints one row per operator: its mutants, the Killed, Survived, NoCoverage, Timeout and RuntimeError counts, and its share of all mutants in the directory. Rows are sorted by mutant count, with an `all` row for the totals. `--sample N` adds N random Survived mutants per operator with their repo, file, line and source line, for labelling equivalent mutants by hand.

## Self-test

`selftest/run.sh` turns `selftest/fixture` (a Kotlin JVM build with a `:lib` module and an included build with exclusive repository content) into a git repo with this repository's wrapper and runs `selftest/corpus.json` against it in a temporary cache with isolated projects on: `fixture-broken` (its build fails) must fail without stopping the run, `fixture-pass` must pass, `fixture-fail` (every expectation wrong) must fail, `fixture-leak` (its log fakes a scan upload) must fail with `build scan published`, and running `fixture-pass` alone must pass.

## Benchmark page

`python3 -I tools/e2e/benchmark.py <reports dir>` writes `docs/benchmark.md` from one Stryker report per repo (`<repo>.json`), `corpus.json` and `benchmark-run.json` (wall times and machine, which the reports do not hold). Run it after the release gate (docs/release.md).

## Corpus benchmark page

`python3 -I tools/e2e/benchmark_report.py --reports <reports dir> --corpus <corpus.json> --state <STATE.md> > docs/benchmark-0.6.1.md` writes the benchmark of a larger corpus run: one row per repo with a mutation report (mutants and statuses from its Stryker report, type and module from the corpus file, status and minutes from the results table of `STATE.md`), the repos that ran but stopped before a report (FAIL rows, with the causes written in the findings file), skipped repos with their reasons, totals, median and mean score and time, survivors by operator and the NO_COVERAGE share. The sections that need a person (setup, runs that did not finish, noise, what the run found, test gaps, limits) are copied from `docs/benchmark-findings-0.6.1.md` (`--findings` picks another file). The script exits 1 when the numbers do not add up (a report's counts against its own `config`, survivors by operator against the Survived total, a row that is neither PASS, FAIL nor SKIP, a PASS row without a report, a FAIL row without a report and without a cause). Its test: `python3 -I tools/e2e/selftest/benchmark_report_test.py`.
