<!-- Hand-written input of tools/e2e/benchmark_report.py: its "## " sections are copied into docs/benchmark-0.7.0.md. Every [[...]] must be replaced before the page is generated (the script refuses to run with one left). -->

## Setup

- MutKt: a 0.7.0 release candidate build, built from this repository's master and published to a local Maven repository by `tools/e2e/run.sh`. A repo that exposed a MutKt problem was re-run on the master that fixed it.
- Machine: Apple M3 Pro (Mac15,6), 11 cores, 18 GB memory, macOS 26.
- Runner: `tools/e2e/queue.sh` ran each repo in turn with an outer limit of 2700 s per repo, build and dependency download included; a run over the limit stops without a report.
- Corpus: 719 entries, 642 of them ran (421 with a report, 221 stopped before one) and 77 did not: the run was stopped because time ran out. The corpus was worked as two halves (alternate names), each from its first and its last name toward the middle, and stopped before they met, so the entries not run are the middle names of each half (`fieldwatch` to `puppygit` in one, `filekit` to `june` in the other), not chosen by result.
- JDKs: Gradle ran on JDK 21 for 405 of the 421 repos with a report and on JDK 17 for 16 (the `jdk` field of each corpus entry).
- Settings: `threads` and `operators` at their defaults for every repo; `timeoutMs` at its default for 386 repos and 120000 for 33, as set in each corpus entry (one repo each at 30000 and 600000); the mutation phase was cut off after 6 minutes per repo, so a repo's mutant count is what fitted in that budget, not every mutant of its slice; `targetClasses` one or more package patterns of the module per repo (see the module column), so a repo is a slice of its code, not all of it.
- Test engines per corpus entry: vintage (JUnit 4) 383 repos, Robolectric 109, JUnit Jupiter 40, Kotest 3 (a repo can use several).
- Harness: `tools/e2e/run.sh` runs `<module>:mutkt` with `--no-scan --dependency-verification lenient`; the tests are never changed.

## Runs that did not finish

A run that stopped before a report is put in a class from its own log; the table lists each repo with its class. 221 runs stopped.

- Build failed, other (105): a project build that fails before or around MutKt. Typical causes in the logs are Kotlin or Java compile errors, a native toolchain the machine lacks (cargo, go, rustup), a local properties, signing or `google-services.json` file the repo does not ship, dependencies that cannot be resolved, Gradle 6 or 7 builds that the harness's init script cannot load, and a few MutKt configuration errors: an `engines` entry with no engine on the classpath, a test task on Java 11, an Android plugin MutKt cannot see (apply MutKt in the same `plugins { }` block), a Kotlin Multiplatform build with no JVM target.
- Baseline red (54): the project's own tests fail on the original classes. mollyim-android and opendroid fail on a native library (`UnsatisfiedLinkError`); playtranslate, thor and open-headunit run out of heap in Robolectric tests (MUTKT-496); etchdroid uses the JUnit 5 Robolectric extension, which is unsupported (MUTKT-483).
- Outer time limit (31): the run passed the 2700 s limit of the runner. 22 of them had a report in the earlier full run of this corpus. Some were caused by the Mac sleeping or being overloaded during the run; they were not re-run and are not evidence of a MutKt hang.
- Android Gradle plugin below 8.4 (22): MutKt refuses the build by design (supported: AGP 8.4 through 9.x). A Gradle below 8.11 only logs a warning and runs.
- Git checkout or network failed (4): the repo itself could not be fetched, so MutKt never ran.
- whatif: MutKt generated no mutant in the module
- activitylauncher: MutKt generated no mutant in the module
- android-drive: The module has no test classes, nothing to analyse
- c001apk: Run finished, the harness found no report file at the path it reads
- yuehong-privilege-assistant: Run finished, the harness found no report file at the path it reads

## Noise

0.7.0 keeps the generated-code filters of 0.6.1 and adds the log-only code filter and the count of skipped sites in the summary. The filters and skip rules are listed in [operators.md](operators.md#noise-filters); user-written code in generated-looking classes is still mutated.

What the reports show:

- The NO_COVERAGE share of all mutants is in the aggregates above: code that no test of the module reaches, not generated code. It is far above the 35.5% of the 0.6.1 page because many repos here are app modules with few tests: the median repo has 70% NO_COVERAGE, and 10 repos hold 41% of all NO_COVERAGE mutants.
- 93 mutants (0.03% of all) sit on line 1 of their file, in 15 repos: the signature of line-less generated code.
- None sit in `$$serializer` classes, 3 in a `$Creator` class (2 repos), 562 in `DefaultImpls` classes (64 repos) and 3,464 in `$$inlined` classes (180 repos). The filters keep the lambdas a caller passes and the bodies of interface default methods, which are user code, so the last two counts are an upper bound of the noise.

## What the run found

0.7.0 compared with the earlier full run of the same corpus (a development build of 12 December, after 0.6.1), on the 391 repos that have a report in both:

- No repo that ran before lost its report to a MutKt error: the 23 that have none now stopped at the 2700 s limit (22, not re-run, so a cause in MutKt is not ruled out; MUTKT-494 records a slowdown on one repo) or on a failed git fetch (1).
- Of the 327,097 mutants present in both reports, 137 changed status. ERROR became a result for 48 (38 killed, 8 survived, 2 timeout) and a result became ERROR for 15; 23 went from killed to survived and 13 from survived to killed; the rest moved between killed and timeout (28) or between survived and no coverage (10).
- ERROR mutants fell from 54 to 19 over those repos (33 of the 35 on mutants present in both reports, the other 2 on mutants present in only one). labs-archiveassistant went from 39 ERROR to 0 (32 killed, 7 survived) after the child JVM and out-of-memory fixes. The ERRORs that rose are by design: a mutant that runs the test JVM out of memory is ERROR (uhabits, deepseek-harness-mobile), and a kill that also fails on the original classes when run alone is not trusted (tomato, 10).
- 49 repos' scores moved by a point or more and 10 by five points or more. Nine of those 10 were cut off by the 6-minute budget at a different number of mutants; the tenth, tyranor-next, has 44 more mutants than before, which was not investigated.
- Repos at 0% with no test attributed (bcr, coffee, apkupdater, peristyle, greenstash) had the same 0% in the earlier run: their tests never call the analysed classes. 59 repos have no killed or timed-out mutant.

Issues the run found in MutKt, one line each with its MUTKT-n:

### False results

- MUTKT-331: a kill from a test JVM that still held an earlier run is rerun on a fresh JVM.
- MUTKT-371: every baseline starts in a fresh test JVM, so a test that passes once per JVM no longer fails the task.
- MUTKT-465: a test class that gets `@TestInstance(PER_CLASS)` or `@TestMethodOrder` from an interface or a meta-annotation had its methods run one at a time, which could report a false kill.
- MUTKT-488: a mutant that ends the test JVM with an `OutOfMemoryError` is ERROR, not a kill.
- MUTKT-468, MUTKT-470 and MUTKT-474: status hazards closed, the time budget held in reruns and confirmations, child `System.out` and `System.err` made `PrintStream` subclasses.

### Noise

- MUTKT-340: compiler-generated code that is not the project's (property accessors, serialization annotation classes, `DefaultImpls` forwarders, suspend plumbing) is not mutated.
- MUTKT-349: copied bodies of `@InlineOnly` standard library functions are not mutated; MUTKT-366 and MUTKT-367 keep the user mutants the filters dropped.
- MUTKT-319: the `@JvmStatic` forwarder of a companion member is skipped.
- MUTKT-321, MUTKT-429 and MUTKT-448: guards of a logging facade, log guards read through a private-property accessor, and ordinals of log-only sites.
- MUTKT-495: `null-safety` no longer removes the null checks the compiler inserts.

### Build failures

- MUTKT-467: a class ASM cannot read is skipped with a warning instead of ending the run.
- MUTKT-471: the temporary directory of the test JVMs is shorter, for the unix socket path limit on macOS.
- MUTKT-472: a class without tests whose methods name a type that cannot be loaded no longer fails a JUnit 4 baseline.
- MUTKT-478 and MUTKT-482: a project's own JUnit Platform commons is kept when it is newer than MutKt's, with and without a launcher.
- MUTKT-466: a result history that cannot be written is a warning, not a lost report.
- MUTKT-364: a Kotlin Multiplatform module gets one `mutkt` task on its JVM target.
- MUTKT-365: SMAP lines of `-1` are accepted as unknown.
- MUTKT-370 and MUTKT-373: the project's kotlin-reflect reaches the test JVM, and tests with `#` in their name run with their class.
- MUTKT-475, MUTKT-476 and MUTKT-481: the unsupported-AGP and old-Gradle messages name the required versions, the Android plugin error says how to apply MutKt, and a Gradle below 8.11 warns instead of failing.

### Report usefulness

- MUTKT-343: reports say which MutKt run made them, and classes whose mutants were all sampled out are not listed as unmutated.
- MUTKT-477: a run in which no test reached any mutant warns instead of ending as a quiet 0%.
- MUTKT-473: the Test task's JUnit Platform tags apply to the mutant runs too.
- MUTKT-486: tests of an aborted run still count as covering.
- MUTKT-382, MUTKT-490 and MUTKT-491: survivors in the copies of a project inline function are grouped by site, and partial-score reports say so.

### Still open

- MUTKT-494: strikt runs about twice as slow as with 0.6.1 (performance, planned for 0.8.0).
- MUTKT-495: the noise gaps the PITest comparison found ([vs-pitest.md](vs-pitest.md)); `null-safety` compiler checks are fixed, the rest is open.
- MUTKT-496: Robolectric tests that run out of heap stop the baseline (playtranslate, thor, open-headunit); planned after 0.7.0.
- MUTKT-497: survivors of the standard library's `Int.mod` in mihon.
- MUTKT-483: the JUnit 5 Robolectric extension is documented as unsupported (etchdroid).

## Examples of test gaps

Survivors in public code, each with the test that would kill it. They come from the reports of this run, read against the project's tests; none of these is a MutKt defect.

- sandwich, `RetryAfterExtensions.kt` line 46 (`takeIf { it >= 0 }` on the `Retry-After` header): `conditionals-boundary` survives. No test sends `Retry-After: 0`. A test with that header that expects a delay of 0 kills it.
- pachli, `LenientRfc3339DateJsonAdapter.kt` line 253 (`seconds in 60..62`, the leap-second clamp): the upper-bound `conditionals-boundary` survives and the lower-bound ones are NO_COVERAGE. No test parses a leap second. A timestamp with seconds `60` and one with `62` kill them.
- okta-idx, `IdxRemediation.kt` lines 230 and 233 (`computeHasVisibleFields` through a form and through options): `true-returns` and `false-returns` survive on both. No test asserts `hasVisibleFields` for a remediation whose only visible field is inside its form or its options. One test with a visible field there, and one with none, kill all four.

## Limits

- Kotlin Multiplatform projects are mutated on their JVM target only; native, JS and wasm targets are not supported ([kmp.md](kmp.md)).
- MutKt mutates the module it runs on, so tests that live in another module do not reach it.
- Tests that run the code in a separate Gradle build (TestKit) do not cover it: its mutants are NO_COVERAGE.
- Mutant JVMs run side by side on one machine, so tests that write fixed paths under `/tmp` or bind fixed ports can interfere with each other.
- Tests that need a native library the host does not have (a JNI or JNA library built for Android) fail on the original classes, so the run stops before a report.
- Screenshot tests gated by a Roborazzi property exercise the code only when it is set, so the mutants behind them are NO_COVERAGE.
- A suite whose baseline takes minutes can pass the outer 2700 s limit of the runner and stop without a report.
- The mutation phase was cut off after 6 minutes per repo, so a repo's score covers the mutants that ran in that time, and the same repo can score differently between runs.
- The score depends on `targetClasses`: every repo here is a slice of one module, so scores compare tests of that slice, not whole projects.
- A test that scans the system class loader (Guava's `ClassPath.from(ClassLoader.getSystemClassLoader())`) or redefines project classes through it (Byte Buddy's agent) fails in the baseline; leave it out with `excludeTests` ([faq](faq.md)). No repo of this run exercised it.
- Tests that use the JUnit 5 Robolectric extension (`tech.apter.junit.jupiter.robolectric`) fail in the baseline (etchdroid; [faq](faq.md)).
- Getters of constructor defaults (`val excludes = listOf()`) survive, since no test sets a non-default value; use a non-default value in a test or `@SuppressMutations`.
