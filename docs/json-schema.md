# JSON report schema

`build/reports/mutkt/mutation-report.json` follows the [Stryker mutation-testing-elements schema](https://github.com/stryker-mutator/mutation-testing-elements/tree/master/packages/report-schema), version 2. The HTML report embeds the same document. This page lists what MutKt puts in it; to read the reports, see [reading the results](results.md).

## Document

| Key | Content |
|---|---|
| `schemaVersion` | `"2"` |
| `thresholds` | `{"high": 80, "low": 60}`, the viewer's colours; not a gate |
| `config` | Counts and run facts, [below](#config) |
| `files` | Per source file: `language`, `source`, `mutants` |
| `testFiles` | The test classes named in `coveredBy`; absent when none is |

## Mutants

| Field | Content |
|---|---|
| `id` | `operator:class#method(descriptor)return:ordinal`, the id the baseline and [replay](dsl.md#replaying-mutants) use |
| `mutatorName` | The [operator id](operators.md#reference) |
| `description` | The change; several mutants of one operator on one line end with `(n of m on this line)` |
| `location` | The text of the mutant's line (bytecode has no columns) |
| `status` | `Killed`, `Survived`, `Timeout`, `NoCoverage` or `RuntimeError` (ERROR); `Ignored` for a mutant a [`// mutkt:ignore` comment](operators.md#ignoring-a-line), the [exclusion file](operators.md#exclusion-file) or a [source marked `@Generated`](operators.md#sources-marked-generated) left out: it was not run, is in none of the counts or the score, and has no `killedBy` or `coveredBy` |
| `statusReason` | [Below](#statusreason) |
| `killedBy` | The first test that failed, in run order |
| `coveredBy` | The test classes that reached the mutant, absent when it ran every test class. For NO_COVERAGE it is empty, except when those classes reach the mutant but none of their tests started against it (a failed assumption): then it lists them |

There is no `replacement`: the viewer would put it over the whole line.

- `testFiles` lists only test classes that covered at least one mutant, so a class missing from it may still have run.
- `(n of m on this line)` numbers by class, method name and descriptor, then the site's position in the bytecode; a mutant without a line number is not numbered.
- A mutant without line numbers, without a source file or with a line past the end of the file is placed on the first or last line.

## config

The counts `killed`, `timedOut`, `survived`, `noCoverage` and `error` are always present, so kills and timeouts, which the score counts alike, are seen apart. The other keys appear only when they have something to say.

| Key | Content | Since 0.7.0 |
|---|---|---|
| `omittedByCap` | Mutants `maxMutantsPerClass` left out | |
| `reused` | Results taken from the [history](dsl.md#result-history) | |
| `timeoutMs` | The upper bound of the per-mutant deadline the run used (600000 when an unset `timeoutMs` grew to its maximum), not the deadline a mutant ran under; that is in each TIMEOUT's `statusReason`; `config.timeoutMs` is never the 60000 floor when `timeoutMs` is unset | |
| `timeoutSource` | `default` (`timeoutMs` unset) or `configured` (set, even to 60000) | |
| `deadlineCappedAtMs`, `baselineMs`, `suggestedTimeoutMs` | A [capped deadline](dsl.md#when-the-deadline-is-capped) | |
| `mutktVersion`, `gitCommit` | The plugin that made the report; no commit for a build outside a git checkout | yes |
| `engines`, `variant` | The engines run; the Android variant | yes |
| `targetClasses`, `unmatchedTargetClasses` | The globs set, and those that matched no class | yes |
| `sampleRatio` | `samplePercent` as a fraction, whenever it is set | yes |
| `sampledOut`, `sampledOutByFile` | Mutants [sampling](dsl.md#sampling-and-time-budget) left out, in all and per source file | yes |
| `timeBudgetMs`, `notEvaluated` | The time budget and the mutants it left unstarted | yes |
| `logOnlySkipped` | Sites skipped as [log-only](operators.md#log-only-code) | yes |
| `skipped` | Sites per noise rule, `{"SAM wrappers": 16, "forwarders": 4}` ([counts](operators.md#skipped-site-counts)) | yes |

Since 0.7.0 the console summary and the Markdown page also open with a `Run: MutKt 0.7.0 (commit abc123def456); engines junit-jupiter; variant debug` line and name the unmatched globs, as in `targetClasses matched no class: com.example.*`.

## File keys

Since 0.7.0 the keys of `files` and `sampledOutByFile` are the path of the source under its source directory (the deepest one that holds it), which for a Kotlin file need not match the package: `com/acme/wifi-aware/Mesh.kt` for package `com.acme.wifiaware`. 0.6.1 builds the key from the package.

| Case | Entry |
|---|---|
| File not found (see [console summary](dsl.md#console-summary)), or another source directory holds a file at the same path | Keyed by package directory and file name |
| Analysed classes without any mutant (only `throw` bodies, every method excluded) | Listed with its source and an empty `mutants` list, apart from a file outside `targetClasses` |
| Every mutant of the file sampled out | In `sampledOutByFile`, not in `files`, unless one of its classes has no sites |
| A class no file of the project holds (`Caller$f$$inlined$map$1`, no `SourceFile`) | Not listed |

## statusReason

| Status | `statusReason` |
|---|---|
| SURVIVED | What the mutant changed, in source terms where the bytecode allows, the covering test classes that ran with no failure (`no test in demo.RangeTest failed`, at most three named, or `no test that ran failed` when the whole suite ran), then its operator's hint. A test skipped by a failed assumption (`assumeTrue`) is no kill; when a covering class had such tests, in the baseline or against this mutant, the reason adds `2 tests skipped (assumption failed)`. `@Disabled` tests are not counted. A mutant that made every selected test skip, none of them cut short in the baseline, reads `Every test selected for this mutant was skipped or disabled` instead |
| NO_COVERAGE | `No test called this property getter (the declaration line ran, the getter did not)` for a mutant in a `get*`, `is*` or `componentN` method without arguments on a line where a test reached another mutant; otherwise `No test ran this code: add a test that calls it`, or `No test ran the branch or call this mutant changes; other code on this line did run` when a test reached another mutant on its line. When the covering classes reach the mutant but none of their tests started against it, and the baseline had already skipped tests of them (a `@BeforeAll` assumption the mutant flips in a class with a test already skipped), `demo.RangeTest reaches this code, but no test started against the mutant; 2 tests skipped (assumption failed)`, and `coveredBy` lists them. When coverage is unknown (the baseline on probed classes failed, or its coverage could not be read) and tests were skipped by a failed assumption, adds `; 2 tests skipped (assumption failed) might have reached it` |
| KILLED | `Killed by <test> (assertion failed)` or `(threw an exception)`: whether that test failed with an `AssertionError` or any other throwable; the first failing test is also `killedBy`. A kill by a test class that failed discovery reads `Discovering <test class> failed: ...` instead, up to 4096 characters (`Reused: discovering ...` when reused from the history; see the [FAQ](faq.md)) |
| TIMEOUT | Both deadlines and where the first came from (see [TIMEOUT confirmation](dsl.md#timeout-confirmation)) |
| ERROR | The cause |
| Ignored | The reason in the comment or the row of the exclusion file, absent when a comment has none |

A survivor's reason reads, for example: `` The boundary of the `<` / `>=` test moved to `<=` / `>`: equal values take the other branch; no test in demo.RangeTest failed. Hint: no test checks the value exactly at the boundary. `` A comparison is named in both forms, its own and its negation, since bytecode cannot tell which one the source wrote: the compiled jump tests the negation of an `if` or `while` condition but the condition itself for a `||` operand or a `do-while`. A mutant has no `replacement`: bytecode knows the line, not the column, so the viewer would place the text over the whole line; the change is in `statusReason` and `description` instead. The `(2 of 3 on this line)` suffix of a `description` counts the mutants of the report, so a site the noise filters or sampling left out is not counted. A return replaced inside a lambda starts its reason with `in a lambda body,`.

A killed mutant's `killedBy` is the first test to fail in run order, possibly one of another class. The `statusReason` then adds `; also covered by demo.CalcTest` when the mutated class's own test class (`FooTest`, `FooTests` or `FooSpec` for `Foo`, its nested classes or the facade `FooKt`, in any package) reached the mutant but the killing test is not in it.

## timings.json

`build/reports/mutkt/timings.json` is written next to the reports on every run that writes them, and is for performance work, not for reading results. It is one line of JSON:

```json
{"schemaVersion":1,"mutkt":"0.8.0","wallSeconds":70.250,"phases":{"staging":1.500,"generate":0.120,"instrument":0.080,"baseline":2.005,"toFirstMutant":2.400,"mutation":61.000,"killConfirmation":0.000,"reportWrite":0.009},"executions":{"baseline":1,"mutants":42,"confirmations":3,"mutantRunMillis":61000,"selectedTestMillis":12500,"runsWithKnownTestTime":40,"childStartMillis":2400,"loaderMillis":300,"discoveryMillis":1900,"executeMillis":11800}}
```

| Key | Content |
|---|---|
| `schemaVersion` | `1`; keys are only ever added within a version, so read the ones you know and ignore the rest |
| `mutkt` | The plugin version, as the `Run:` line names it |
| `wallSeconds` | The task's time from the start of its action to after the report write |
| `phases` | Seconds, a JSON number with millisecond precision, in the key order above |
| `executions` | Test executions: the `baseline` runs, the `mutants` runs (a timeout rerun counts) and the `confirmations` (kill confirmations and reruns after a class was unloaded), and the overhead counters below, integers |

- `staging` copies the class directories to the directories the test JVMs read; `generate`, `instrument`, `baseline` and `mutation` follow one another; `reportWrite` is rendering the reports plus writing their files, after the last of them.
- `toFirstMutant` is the time from the start of the run to the first mutant result of any status, so it overlaps `baseline` and `mutation`; a mutant without coverage ends early, so it can be close to the end of `baseline`.
- `killConfirmation` is the time the confirmation reruns ran alone and is left out of `mutation`; with more than one thread the wait for running mutants to finish before a confirmation starts is counted in `mutation`, so it understates what confirmations cost.
- `mutantRunMillis`, `selectedTestMillis` and `runsWithKnownTestTime` cover only the mutant runs that survived, the one outcome where every selected test ran (a kill stops after the test class that failed, a timeout waits for its deadline): `mutantRunMillis` is their wall time, `selectedTestMillis` the baseline time of the tests each selected and `runsWithKnownTestTime` their number. `(mutantRunMillis - selectedTestMillis) / runsWithKnownTestTime` is the time a run takes beyond its tests (the call to the test JVM, the class swap, test discovery, class loading), in milliseconds; it is not stored, and it is the overhead of survivors, which can differ from that of kills.
- `childStartMillis`, `loaderMillis`, `discoveryMillis` and `executeMillis` split what a run costs beyond its tests, summed over the same runs as `mutantRunMillis` (the survivors with a known test time, a timeout rerun that survives included), in milliseconds, truncated once from the sum. `childStartMillis` is the time from launching a test JVM until it reported ready (zero when a run reuses one; no JVM is reused with Robolectric). `loaderMillis` is the test JVM building the class loader of the run. `discoveryMillis` is the test JVM creating the launcher and discovering the tests, until `discover()` returns. `executeMillis` is the test JVM's time from the first test starting to the last finishing (tests that run in parallel give the latest finish), per test class. Engine start, class set-up, Robolectric sandbox set-up before the first test event and the gaps between test classes are in no step, so they stay in the unattributed remainder. They are measured in the test JVM and stay `0` when the run did not use one. When a reused JVM's result is thrown away as a leftover of earlier runs and the mutant runs again on a new JVM, the first attempt's steps are dropped while its wall time stays in `mutantRunMillis`, so it is unattributed.
- `mutantRunMillis - selectedTestMillis - childStartMillis - loaderMillis - discoveryMillis - executeMillis` is the rest: the transfer over the socket, linking, the JDBC drivers, and what no step covers; `executeMillis - selectedTestMillis` is what a test costs in the mutant's run beyond its baseline. Neither is stored.
- The baseline time of the tests is from the baseline run on the probed classes, so it includes the probes' cost, and it leaves out test discovery and loading. For a mutant that coverage ties to tests it is the sum of those tests' own times plus the set-up of a class run in part; for one that runs the whole suite it is the baseline's total. A run on the suite without the test classes left out after failing on probed classes has no known time, and a run in parallel with others includes the slowdown they cause.
- A module without test classes writes no `timings.json`, and neither does a run that fails before the reports.
- `wallSeconds` minus the listed phases (`toFirstMutant` apart, which overlaps) is time in no phase: the start of the test JVMs, their shutdown and the history write.
- Durations are truncated, not rounded, to the millisecond.
