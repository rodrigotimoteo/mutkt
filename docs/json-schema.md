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
| `status` | `Killed`, `Survived`, `Timeout`, `NoCoverage` or `RuntimeError` (ERROR) |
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

A survivor's reason reads, for example: `` The boundary of the `<` / `>=` test moved to `<=` / `>`: equal values take the other branch; no test in demo.RangeTest failed. Hint: no test checks the value exactly at the boundary. `` A comparison is named in both forms, its own and its negation, since bytecode cannot tell which one the source wrote: the compiled jump tests the negation of an `if` or `while` condition but the condition itself for a `||` operand or a `do-while`. A mutant has no `replacement`: bytecode knows the line, not the column, so the viewer would place the text over the whole line; the change is in `statusReason` and `description` instead. The `(2 of 3 on this line)` suffix of a `description` counts the mutants of the report, so a site the noise filters or sampling left out is not counted. A return replaced inside a lambda starts its reason with `in a lambda body,`.

A killed mutant's `killedBy` is the first test to fail in run order, possibly one of another class. The `statusReason` then adds `; also covered by demo.CalcTest` when the mutated class's own test class (`FooTest`, `FooTests` or `FooSpec` for `Foo`, its nested classes or the facade `FooKt`, in any package) reached the mutant but the killing test is not in it.
