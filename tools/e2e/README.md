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

`tools/e2e/queue.sh <corpus.json> <reports-dir> <repo>...` publishes MutKt once (output in `<reports-dir>/publish.txt`), then runs `run.sh` on each repo in turn without publishing again (`MUTKT_E2E_PUBLISH`, set by the queue only), for unattended runs on macOS and Linux. Use a new `<reports-dir>` for each run; it feeds `e2e.py operators` and `benchmark.py`. Per repo it writes:

- `<name>.txt`: the output of `run.sh`.
- `<name>.json`: this run's `mutation-report.json`, when it wrote one. A report left in the checkout by an earlier run is deleted first.
- `<name>.timings.json`: this run's `timings.json` (the per-phase timings, see `docs/json-schema.md`), when it wrote one; a stale one is deleted first like the report.
- one line in `queue.log`: `<name> status=PASS|FAIL rc=<exit> minutes=<n> seconds=<n> report=yes|no reason=<free text to the end of the line>`. `seconds` is the repo's wall time in whole seconds, checkout included (`minutes` is that divided by 60, rounded down; logs of earlier runs have no `seconds`). `reason` is empty for PASS, `timeout after <n> s` (with `rc=124`) for a repo stopped at its limit, otherwise the first FAIL detail, at most 80 characters.

| Variable | Default | Meaning |
|---|---|---|
| `MUTKT_REPO_TIMEOUT` | `2700` | Wall-clock seconds per repo, checkout included; also bounds each publish attempt |
| `MUTKT_E2E_TIME_BUDGET_MINUTES` | `20` | `timeBudgetMinutes` for entries that set no `mutkt.timeBudgetMinutes` |
| `MUTKT_E2E_SAMPLE_PERCENT` | unset | `samplePercent` for entries that set no `mutkt.samplePercent` |
| `MUTKT_MIN_FREE_GB` | `10` | The queue stops below this free space on the cache, reports or Gradle user home disk |

A partial report from a spent time budget or a sample can break an entry's expectations: the line then says FAIL with `report=yes`.

- **Resume.** A repo with a line in `queue.log` is skipped, so rerun the same command after a stop. Delete a line to run that repo again.
- **Timeout.** Each repo runs in its own session; its builds use `--no-daemon` and compile Kotlin in-process, so no Kotlin daemon is shared with other builds. At the limit, and after every repo, the queue sends TERM to the session's process group, to every process that inherited the repo's `MUTKT_E2E_RUN` marker (forked Gradle daemons) and to their children, then KILL to what is still in the group or carries the marker. Daemons started outside the queue are left alone. Ctrl-C or TERM on the queue does the same for the current repo.
- **Disk.** Below `MUTKT_MIN_FREE_GB` the queue exits 3 with a message; a repo that failed while the disk was that full gets no line. Below 30 GB free, each finished repo's checkout is removed (its log stays in the cache). The queue never prunes the Gradle user home.
- **Publish failure.** When MutKt does not publish in 3 attempts, the queue exits 4 and records nothing.

A failed repo does not stop the queue.

## What a run does

1. Publishes the plugin and its modules at version `$MUTKT_E2E_VERSION` (default `0.0.0-e2e`) to `build/e2e-repo` with the repository's own wrapper, unsigned. A fix worktree sets its own version so its publish does not replace the artifact a frozen corpus run resolves.
2. For each repo: fetches its pinned `commit` into `~/.cache/mutkt-e2e/repos/<name>` (`MUTKT_E2E_CACHE` moves the cache), adds an `origin` remote with the entry's `url` when it has none (some builds read it), checks it out over any local changes and removes untracked files; ignored files such as `build/` stay, so reruns are incremental. It then runs `git submodule update --init --recursive` (a failure is tolerated) and makes `gradlew` executable; a repo without `gradlew` is built with MutKt's own wrapper. Last, it writes the entry's optional `files` into the checkout.
3. Runs `<module>:mutkt` from the repo's directory with its own `gradlew`, `JAVA_HOME` set from `jdk`, `--dependency-verification lenient` (MutKt's artifacts are in no repo's verification metadata), the init script `mutkt-e2e.init.gradle` and the entry's optional `gradleArgs`. Gradle's output goes to `~/.cache/mutkt-e2e/logs/<name>.log`.

`gradleArgs` is an array of extra Gradle arguments for every Gradle call on that repo, such as `["-PossrhToken=unused"]` for a build script that reads a publishing property at configuration time. Values are placeholders, never credentials; each must be a non-empty single-line string.

`files` is an object of path to content, written into the checkout after every checkout and over any file there, such as `{"local.properties": ""}` for a build that requires the file. Paths are relative to the checkout; an absolute path, a `..` segment or a symlink leading outside fails the repo before anything is written. Values are placeholders, never credentials. A file dropped from the entry stays in the cached checkout when the repo ignores it.
4. Checks `<module dir>/build/reports/mutkt/mutation-report.json`: the entry's `moduleDir`, or the module path with `:` read as `/` with `e2e.py check`.
5. Prints a table with one PASS or FAIL line per repo and the broken expectations under it, and exits 1 when any repo fails. A repo that fails (checkout, patch, build or check) does not stop the run.

The version isolates only the published artifact. Checkouts and logs under `MUTKT_E2E_CACHE` are shared too: a run resets each cached checkout to its pinned commit and rewrites its log. A worktree that runs the corpus next to a frozen run needs its own `MUTKT_E2E_CACHE`.

## Build scans

The runner never publishes a build scan: scans carry the user name, host name and paths. Every Gradle call into a corpus repo gets `--no-scan`, which also beats a build's own `develocity { buildScan { publishing.onlyIf { true } } }` (checked with Develocity 3.18.2). An init script cannot do the same: Develocity publishes when any `onlyIf` holds, so adding `onlyIf { false }` changes nothing. As a guard, a repo whose log contains `Publishing build scan` or `gradle.com/s/` fails with `build scan published`: delete that scan at the URL in the log.

## Applying the plugin

The init script changes only the main build, never an included build (whose exclusive repository content would reject an added buildscript repository). It adds `build/e2e-repo`, the Plugin Portal, Google and Maven Central to `pluginManagement`. Then, by the entry's `apply`:

- `init-script`: adds the MutKt plugin marker (`io.github.rodrigotimoteo.mutkt`, which resolves to `mutkt-gradle`, as a `plugins { }` block does) to the root project's buildscript classpath and applies MutKt by id to `module` once its Java, Kotlin Multiplatform or Android plugin is applied. It never reads another project's model, so it works under isolated projects. A build with exclusive repository content in `pluginManagement` rejects added buildscript repositories: `run.sh` sees that error and builds once more without them, so Gradle resolves MutKt from the `pluginManagement` repositories, which include the local one.
- `patch`: applies `patch` (a path relative to the corpus file) with `git apply`; the patch adds `id("io.github.rodrigotimoteo.mutkt") version "0.0.0-e2e"` to the module's `plugins { }` block. The init script pins that version to `$MUTKT_E2E_VERSION` with `eachPlugin`, so the patch needs no edit per version.

The init script also adds the local repository (restricted to the group `io.github.rodrigotimoteo`) to the settings' `dependencyResolutionManagement` and to every project that declares its own repositories, so `mutkt-annotations` resolves in Android, KMP and plain builds.

Both modes then set the entry's `mutkt` values (`targetClasses`, `threads`, `timeoutMs`, `samplePercent`, `timeBudgetMinutes`, `operators`), `variant`, and `engines` from `tests`: `jupiter` is `junit-jupiter`, `vintage` and `robolectric` are `junit-vintage`, `kotest` is `kotest`.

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

## Against PITest

`tools/e2e/vs-pitest.sh <repo>...` runs MutKt and PITest on the same module of each corpus repo and keeps reports, logs and wall times under `~/.cache/mutkt-vs-pitest` (its own checkouts). `--corpus vs-pitest-extra.json` picks the repos outside `corpus.json`. `vs-pitest.py sample` prints a seeded sample of each tool's mutants with their source lines; the verdicts of the published audit are in `vs-pitest-audit.json`. Results and method: [docs/vs-pitest.md](../../docs/vs-pitest.md).

## Performance set

`perf/set.json` pins 12 repos of `perf/corpus.json` (3 per size bucket: small, medium, large, xlarge; why: its `selected` field) to measure run-to-run variance per phase. Every later performance change compares against a run of this set and counts only when it moves a phase beyond the noise band.

```bash
tools/e2e/perf-run.sh <out dir>                           # 12 repos x 3 repeats x cold and warm = 72 runs, one after another
PERF_DRY_RUN=1 tools/e2e/perf-run.sh <out dir>            # prints the planned runs ("<name> <mode> <n>") and runs nothing
python3 -I tools/e2e/phase_table.py --runs <out dir>      # markdown table
python3 -I tools/e2e/phase_table.py --runs <new> --baseline <old>
```

Each run goes through `queue.sh` (so the timeout, the process kill and the single publish of MutKt are its), unsampled with a 60 minute budget. `cold` first deletes the checkout's ignored files (build outputs and the project's `.gradle` cache; the Gradle user home keeps downloaded dependencies); `warm` re-runs the same checkout straight after, with those present but its result history (`build/mutkt/history.json`) deleted, since with the history every mutant is reused and the `mutation` phase is about 0.02 s. Both build with `--no-daemon`. Results are `<out>/<name>/<mode>-<n>.timings.json` (plus the report and run.sh output); a run with a timings file is skipped on the next call, one without is run again. The runner prints `name mode n seconds` per run (wall time, checkout included).

`phase_table.py` prints, per bucket, repo and mode, the median seconds of each phase and `wallSeconds` with the noise band `(max - min) / median` in percent. With `--baseline` a second table gives each median's change in seconds, `within noise` when it is at most the baseline's range (never less than 0.2 s), otherwise `faster` or `slower`. A file that is missing, malformed or lacks a phase shows `n/a`, is listed on stderr and makes the exit status 1. Its tests: `python3 -I -m unittest discover -s tools/e2e/selftest -p '*_test.py'`.

## Self-test

`selftest/run.sh` turns `selftest/fixture` (a Kotlin JVM build with a `:lib` module, an included build with exclusive repository content and the Android plugin set whose buildscript classpath conflicts with a direct `mutkt-gradle` dependency) into a git repo with this repository's wrapper and runs `selftest/corpus.json` against it in a temporary cache with isolated projects on: `fixture-broken` (its build fails) must fail without stopping the run, `fixture-pass` must pass, `fixture-fail` (every expectation wrong) must fail, `fixture-leak` (its log fakes a scan upload) must fail with `build scan published`, `fixture-escape` (a `files` path outside the checkout) must fail with nothing written, `fixture-pass`'s checkout must hold its `files` and an `origin` remote, other escaping paths must be refused, and running `fixture-pass` alone must pass.

## Benchmark page

`python3 -I tools/e2e/benchmark.py <reports dir>` writes `docs/benchmark.md` from one Stryker report per repo (`<repo>.json`), `corpus.json` and `benchmark-run.json` (wall times and machine, which the reports do not hold). Run it after the release gate (docs/release.md).

## Corpus benchmark page

`python3 -I tools/e2e/benchmark_report.py --reports <reports dir> --corpus <corpus.json> --state <STATE.md> > docs/benchmark-0.6.1.md` writes the benchmark of a larger corpus run: one row per repo with a mutation report (mutants and statuses from its Stryker report, type and module from the corpus file, status and minutes from the results table of `STATE.md`), the repos that ran but stopped before a report (FAIL rows, with the causes written in the findings file), skipped repos with their reasons, totals, median and mean score and time, survivors by operator and the NO_COVERAGE share. The sections that need a person (setup, runs that did not finish, noise, what the run found, test gaps, limits) are copied from `docs/benchmark-findings-0.6.1.md` (`--findings` picks another file). The script exits 1 when the numbers do not add up (a report's counts against its own `config`, survivors by operator against the Survived total, a row that is neither PASS, FAIL nor SKIP, a PASS row without a report, a FAIL row without a report and without a cause). For a run made with `queue.sh`, give `--queue-log <reports dir>/queue.log` (repeatable) instead of `--state`, `--reports` once per reports directory, `--logs <cache>/logs` (repeatable) so each run that stopped is put in a class from its own log, and `--version 0.7.0`: `python3 -I tools/e2e/benchmark_report.py --version 0.7.0 --reports <dir1> --reports <dir2> --corpus <corpus.json> --queue-log <dir1>/queue.log --queue-log <dir2>/queue.log --logs <cache1>/logs --logs <cache2>/logs > docs/benchmark-0.7.0.md` (findings from `docs/benchmark-findings-<version>.md`; the script refuses a findings file with a `[[placeholder]]` left, and a cause written there for a repo replaces its class). Its test: `python3 -I tools/e2e/selftest/benchmark_report_test.py`; `benchmark_queue_test.py` in the same directory tests the queue log parser and `queue.sh` (with a fake `run.sh`).
