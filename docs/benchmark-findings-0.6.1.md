<!-- Hand-written input of tools/e2e/benchmark_report.py: its "## " sections are copied into docs/benchmark-0.6.1.md. -->

## Setup

- MutKt: a 0.6.1 development build, built from this repository's master and published to a local Maven repository by `tools/e2e/run.sh`. Fixes merged while the corpus ran: a repo that exposed a MutKt problem was re-run on the master that fixed it, and the rest keep the report of the build they first ran on.
- Machine: Apple M3 Pro (Mac15,6), 11 cores, 18 GB memory, macOS 26.
- JDKs: Gradle ran on JDK 21 for 106 of the 111 repos with a report and on JDK 17 for 5 (the `jdk` field of each corpus entry); a few builds also needed a toolchain such as 25 or 27, provisioned by Gradle or passed with `gradleArgs`.
- Settings: `threads` and `operators` at their defaults for every repo; `timeoutMs` at its default for 84 repos and 120000 for 27, as set in each corpus entry; `targetClasses` one or more package patterns of the module per repo (see the module column), so a repo is a slice of its code, not all of it.
- Test engines per corpus entry: JUnit Jupiter 36 repos, vintage (JUnit 4) 76, Robolectric 30, Kotest 9 (a repo can use several).
- Harness: `tools/e2e/run.sh` runs `<module>:mutkt` with `--no-scan --dependency-verification lenient`. MutKt is applied by an init script (98 repos) or by a small build patch when the build refuses that (13 repos, for example a toolchain the machine lacks); the tests are never changed.

## Runs that did not finish

- mavericks: the project's own `:mvrx-common:test` fails the same four tests, so the baseline is red (reported correctly).
- paparazzi: baseline red, classes injected by a ByteBuddy agent cannot see the layoutlib `android.*` classes in the isolated loader (see Limits).
- amaze: the build fails before MutKt starts, the Rust Android plugin needs the Android NDK.
- kickstarter: the open-source build needs private native secrets, so the app does not compile.
- protonvpn: its own unit tests fail on the macOS host (a Rust library loaded through JNA), and the open-source flavor's tests do not compile.
- sonar-kotlin: the build needs credentials for a private artifact repository.
- kotlin-language-server: its own `:server:test` fails too (a Kotlin compiler version mismatch in the Gradle cache).
- compose-lints: the baseline passes (328 s) but the mutation phase did not finish in 60 minutes; stopped by hand.
- github-workflows-kt: its own `RunnerTypeTest` checks live GitHub runner labels and fails too.
- dependency-graph-generator: its own TestKit test fails, Graphviz `dot` is not installed.
- compose-rules: the baseline passes (89 s) but the mutation phase did not finish in about 105 minutes; stopped by the runner's wall clock.
- breezy-weather: its own tests fail under `testDebugUnitTest` (`android.icu` methods not mocked).
- openhab: baseline red, a test scans the classpath through Guava `ClassPath` on the system class loader, which does not see the isolated loader (MUTKT-277, see Limits).
- trail-sense: its own `DailyTemperatureCalculatorTest` fails under `testDebugUnitTest` too.

## Noise

0.6.1 is meant not to mutate code the compilers generate, so that a survivor points at code someone wrote; the leftover counts below show how far that holds in these reports. The filters and skip rules are listed in [operators.md](operators.md#noise-filters): assertion guards, Compose compiler code, the suspend state machine, inlined function bodies and `finally` copies, `when` on strings and enums, SAM wrappers and callable references, `@JvmOverloads` forwarders, interface `DefaultImpls`, enum `values`/`valueOf`, data class members, delegation forwarders, and the code of kotlinx.serialization and kotlin-parcelize. User-written code in those classes is still mutated.

What the reports show, with the limit that they were produced while the filters were being merged (a repo was re-run only when its own issue required it), so the leftovers below are an upper bound for the final build:

- NO_COVERAGE is 35.5% of all 31,602 mutants: code that no test of the module reaches, not generated code.
- 28 mutants (0.09%) sit on line 1 of their file, the signature of line-less generated code.
- 109 mutants in `$$serializer` classes (4 repos), 20 in `$$inlined` classes (6 repos), 20 in interface `DefaultImpls` (9 repos) and 3 in a `$Creator` (1 repo) come from reports taken before those rules merged.

No 0.6.0 run was made on the same repos, so there is no before and after share.

## What the run found

Issues the run found in MutKt, one line each with its MUTKT-n. All are fixed on master for 0.6.1 unless the line says otherwise.

### False results

- MUTKT-234: mutants on trivial paths timed out under machine load (timeouts are now confirmed by a rerun).
- MUTKT-279: a mutant whose tests run longer than `timeoutMs` always timed out and counted as detected.
- MUTKT-244: one test failing in the coverage baseline dropped per-test coverage for the whole run.
- MUTKT-238: a lambda of a lazy delegate that never ran was SURVIVED instead of NO_COVERAGE.
- MUTKT-285: two test classes missing from `testFiles` made 12 reachable mutants NO_COVERAGE.
- MUTKT-259: kills credited to a Kotest `SpecInstantiationException` were not verified.
- MUTKT-268: 86 "flaky test" ERRORs on one repo (segment) were not flakiness: with kill confirmation run apart from the other test JVMs (MUTKT-275) the default-threads re-run has none.
- MUTKT-275: kill confirmation ran while other test JVMs were active, so interference was reported as flakiness.
- MUTKT-288: an `empty-returns` mutant on a value-class empty array returned what the code already returned.

### Noise

- MUTKT-223: assertion guards (`assert`, `$assertionsDisabled`, `_Assertions.ENABLED`) are skipped.
- MUTKT-252: kotlinc SAM-conversion wrappers that only forward to a lambda are skipped.
- MUTKT-255: generated callable-reference classes (`x::f`, `this::p`) are skipped.
- MUTKT-256: anonymous-object templates of inline functions are skipped.
- MUTKT-281: `@JvmOverloads` overloads without line numbers had mutants on line 1.
- MUTKT-286: `@JvmOverloads` forwarders with parameter null checks were still mutated.
- MUTKT-290: regenerated `$$inlined$` classes were listed as files under a library source name.
- MUTKT-291: a library inline function inside a lambda of a user call leaked a loop-header mutant.
- MUTKT-292: an interface `DefaultImpls` forwarder in an object expression was mutated twice.
- MUTKT-221: survivors on getters that return a constructor default; documented in the FAQ, no filter (see Limits).

### Build failures

- MUTKT-245 and MUTKT-257: the test task's filter and include/exclude patterns were ignored.
- MUTKT-266: the test task's environment variables were not forwarded to the test JVMs.
- MUTKT-267: `java.class.path` was not set in test JVMs, so tests that spawn a JVM missed the project classpath.
- MUTKT-253: JDBC drivers on the test classpath were not found by `DriverManager`.
- MUTKT-247: native code writing to the child's stdout desynchronised the fork protocol.
- MUTKT-258: a test that nulls the context class loader broke the launcher for the tests after it.
- MUTKT-270: a launcher session listener that throws `NoClassDefFoundError` killed the baseline fork.
- MUTKT-271: classes injected by an agent could not see layoutlib classes; merged, but paparazzi was not re-run to a report (see Limits).
- MUTKT-272 and MUTKT-273: baseline failures only under MutKt (a scheduler test, duplicate of MUTKT-266; an `assertSame` on a boxed thread id in MutKt workers).
- MUTKT-276: task registration read the task dependencies of another project, which breaks isolated projects.
- MUTKT-282: Compose-only classes made mutants fail with `NoClassDefFoundError`.
- MUTKT-283: test JVMs used the JVM default heap, Gradle test workers default to 512 MB.
- MUTKT-284: the baseline deadline was 5 x `timeoutMs`, so a default-timeout project with a baseline over 5 minutes failed.
- MUTKT-287: resource URLs of project class files used a private scheme that `java.nio` paths cannot resolve.
- MUTKT-277: Guava `ClassPath.from(system loader)` sees no project classes; the issue is closed, the repo (openhab) still stops (see Limits).
- MUTKT-249: harness, corpus entry changes were not configuration-cache inputs.
- MUTKT-261 and MUTKT-269: CI downloads hit Maven Central 429s and a PR-saved Gradle cache could lack jars.

### Report usefulness

- MUTKT-106: a new `data-class-copy` mutant that returns the original object.
- MUTKT-224: classes without mutant sites were missing from the report.
- MUTKT-237: mutants only out-of-process tests reach (TestKit, spawned JVMs) now say so.
- MUTKT-250: `killedBy` named the first failing test in run order, often an unrelated one.
- MUTKT-280: `killedBy` labels were cut at 200 characters mid-bracket.
- MUTKT-254: ERROR "Forked test JVM failed (exit code 3)" carried no cause.
- MUTKT-289: the NO_COVERAGE reason said no test reached lines that tests do reach.
- MUTKT-248: a baseline that discovers no tests now fails or warns (it reported 100% NO_COVERAGE with a green build).
- MUTKT-278: an `engines` entry that is not on the test classpath is now named.
- MUTKT-260: a module without test classes was analysed and every mutant was NO_COVERAGE; it is now skipped (`No test classes, nothing to analyse`) and writes no report.
- MUTKT-263: the test JVM's Robolectric settings are logged with `--info`.

### Still open

- MUTKT-229: skipping branches whose only effect is logging (Timber, `android.util.Log`, SLF4J) is in the backlog; `@SuppressMutations` is the workaround.
- MUTKT-264: the documentation review for 0.6.1 is not done.

Investigated, not changed: MUTKT-222 and MUTKT-230 were canceled.

## Examples of test gaps

Survivors in public code, each with the test that would kill it. They come from the reports of this run, read against the project's tests; none of these is a MutKt defect.

- okhttp, `HttpLoggingInterceptor.kt` lines 334-343 (query redaction): five survivors (`negate-conditionals` at 334 twice, 341 and 343, `empty-returns` at 337). The two redaction tests compute the expected URL with the `redactUrl` they test, so any change to it passes. A test that asserts the logged line against a literal URL with the sensitive query value replaced kills them.
- leakcanary, `LongDeque.kt` line 20 (`isEmpty`): `true-returns` survives. The "new deque is empty" test asserts only the true case. A test that pushes a value and asserts `isEmpty()` is false kills it.
- aniyomi, `Chapter.kt` line 20 (`chapterNumber >= 0f`): `conditionals-boundary` and `true-returns` survive. No test checks a chapter number of exactly 0 or a negative one. Tests with `0f` (recognised) and `-1f` (not) kill both.
- mihon, `GetApplicationRelease.kt` line 38: `conditionals-boundary` (`>` to `>=`) survives. The nightly build with the same commit count as the installed one is never tested. A test with equal counts that expects no update kills it.
- quran-android, `TranslationManagerPresenter.kt` lines 57-68 (cache staleness): at line 57 the `arithmetic`, `conditionals-boundary` and `negate-conditionals` mutants survive, at line 59 a `negate-conditionals`, and at line 68 only the `conditionals-boundary` one (the other two mutants of line 68 are killed). Only the fresh-cache case is tested. A test with a cache older than the interval, and one exactly at the limit, kills them.
- moshi, `LinkedHashTreeMap.kt` lines 329, 502, 537 and 548: `size` after `removeInternal`, the `size` getters of the entry and key views, and `KeySet.contains` survive. No test removes an entry through the map and then checks `size` or key membership. One test that does kills all four.

## Limits

- Kotlin Multiplatform projects without a JVM-only Gradle module are not supported yet (planned for 0.7.0).
- MutKt mutates the module it runs on, so tests that live in another module do not reach it.
- Tests that run the code in a separate Gradle build (TestKit) do not cover it: its mutants are NO_COVERAGE.
- Tests that install a Java agent (Paparazzi's ByteBuddy) can behave differently in the isolated class loader: paparazzi stops before a report.
- A test that scans the classpath through Guava `ClassPath.from(ClassLoader.getSystemClassLoader())` sees no project classes (openhab).
- Mutant JVMs run side by side on one machine, so tests that write fixed paths under `/tmp` or bind fixed ports can interfere with each other.
- Tests that inspect the live JVM (heap dumps) see state left by earlier tests in a reused test JVM: 37 ERRORs on leakcanary, which kill confirmation marks as flaky.
- Screenshot tests gated by a Roborazzi property (record, compare or verify) exercise the code only when it is set, so the mutants behind them are NO_COVERAGE.
- Getters of constructor defaults (`val excludes = listOf()`) survive, since no test sets a non-default value; use a non-default value in a test or `@SuppressMutations`.
- A suite whose baseline takes minutes can leave the mutation phase running for hours: compose-lints and compose-rules were stopped.
- The score depends on `targetClasses`: every repo here is a slice of one module, so scores compare tests of that slice, not whole projects.
