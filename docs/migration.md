# Migration

What to check when you upgrade, newest first.

## Upgrading from 0.6.1 to 0.7.0

No setting was removed or renamed. What can change in an existing build, with the details in the [changelog](https://github.com/rodrigotimoteo/mutkt/blob/master/CHANGELOG.md):

### Survivor baseline

- Mutant ids number the sites of an operator after the filters ran, so a filter that is new in 0.7.0 shifts the ordinals of the later sites of a method (the log-only one excepted: its sites keep their ordinals). Project inline functions are also mutated in each caller's copy, so the ids of those callers change. The baseline now records the MutKt version that wrote it, so with `failOnNewSurvivors` a `mutkt-baseline.json` from 0.6.1, and later one from any other version than the running one, fails `mutkt`. Regenerate it on upgrade: first make the gate pass on 0.6.1, then upgrade, run `./gradlew mutktUpdateBaseline` and review the diff of the file (see [dsl.md](dsl.md#survivor-baseline) and [operators.md](operators.md#inline-functions-of-the-project)).
- `null-safety` (opt-in, also in `kotlinOperators`) no longer removes the checks of `!!`, non-null casts and platform-type results, so the ids of its remaining mutants in those methods shift (see [operators.md](operators.md#null-safety)).
- A SURVIVED mutant whose tests an assumption (`assumeTrue`) cut short is not kept in the result history, so it runs again on the next run (see [dsl.md](dsl.md#result-history)).

### Different tests run

- A `-Djava.system.class.loader` on the Test task no longer fails the task: it is left out, as is the IntelliJ Platform's `coroutines-javaagent.jar` agent.
- `engines`, unset, selects every engine the test runtime classpath registers (that MutKt has an id for) instead of Jupiter only; the suite engine stays opt-in (see [dsl.md](dsl.md#engines)). The Test task's `includeEngines` and `excludeEngines` were never read and matter now: set `engines` instead.
- The Android `variant`, unset, is now the only variant of the debug build type instead of `debug`, so a build with flavors runs `fossDebug`, say, and one with several debug variants must name one (see [ANDROID.md](ANDROID.md)).
- The test JVMs' class loader chain below the platform loader is made of `URLClassLoader`s over the test classpath, and a test that runs kapt itself fails in the baseline: leave it out with `excludeTests` (see [FAQ](faq.md#why-do-tests-pass-with-the-test-task-but-fail-in-mutkt) and [ADR 0014](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0014-child-system-class-loader.md)).

### Scores can move

- A mutant that makes test discovery fail is KILLED by the test class being discovered instead of ERROR, so a score can rise.
- A mutant that ends the test JVM with an `OutOfMemoryError` is ERROR instead of a kill, so it leaves the score.
- Compiler-generated code and log-only code are no longer mutated, so there are fewer mutants and the survivors in them are gone (see [operators.md](operators.md#noise-filters)).
- With `null-safety` enabled, its total drops by the removed `!!`, cast and platform-type check mutants, so the score can move either way.

### Report wording

- A survivor's `statusReason` now reads like `no test in FooTest failed` instead of `FooTest still passed`, and the keys of `files` in the JSON and HTML reports are the source path under its source directory instead of one built from the package; consumers that match either must change (see [statusReason](json-schema.md#statusreason) and [file keys](json-schema.md#file-keys)).
- A mutant that calls `System.exit` is still KILLED with `killedBy` `JVM exit 7` (the exit code); the `OutOfMemoryError` label is gone (see [FAQ](faq.md#what-counts-as-killed)).

## Upgrading from 0.6.0 to 0.6.1

No setting was removed or renamed. What can change in an existing build, with the details in the [changelog](https://github.com/rodrigotimoteo/mutkt/blob/master/CHANGELOG.md):

### Scores can move

- A TIMEOUT is rerun once on a fresh test JVM with twice the deadline (at most `timeoutMs`) before it counts as detected: a rerun that passes makes the mutant SURVIVED, a failing test KILLED, a rerun that cannot start ERROR. Scores that counted load-induced timeouts as kills drop.
- `timeoutMs` is a hard bound only when you set it. A mutant whose selected tests take the bound or longer on the original classes is ERROR `deadline capped below the tests' baseline time` and leaves the score, where it used to end TIMEOUT and count as detected. Left unset, the per-mutant bound follows the tests, up to 10 minutes.
- Generated code is skipped (serialization, Parcelize, enums, SAM wrappers, callable references, delegation forwarders, `@JvmOverloads` overloads, assertion guards, inline templates, value class constructors): fewer mutants, and the survivors in them are gone, see [operators.md](operators.md#noise-filters).
- The return operators no longer create a mutant that equals the original (a method that already returns zero, null, empty, true or false), and `data-class-copy` returns the receiver instead of null, which only a test that checks the copy's new values kills.
- A mutant in the body of a `lazy { }` that no test ran is NO_COVERAGE instead of SURVIVED.
- A kill that failed only because the rerun shared a JVM or ran beside other mutants is KILLED instead of ERROR `flaky test`.
- The first run after the upgrade runs every mutant: the result history is dropped when the plugin changes.

### Different tests run

- The Test task's `filter { }` and its `include`/`exclude` class-file patterns are applied, so a test class the `test` task leaves out no longer runs against the mutants. 0.6.0 read neither (see [dsl.md](dsl.md#test-classes)).
- The tasks the Test task depends on (`dependsOn`, producers of its inputs) run before `mutkt`, except Test tasks.
- The test JVMs get `-Xmx512m` when the Test task sets no heap, the Test task's environment variables, and the project's test runtime classpath in `java.class.path`.
- `testTask` picks another Test task as the source of these settings (see [dsl.md](dsl.md#test-task)).

### Builds that now fail or skip

- No test ran in the baseline (`engines` finds none, or `includeTests`/`excludeTests` leave out every class): the task fails with `No test ran in the baseline, so no mutant was scored` instead of a 0% score on a green build.
- An `engines` entry the test runtime classpath does not register fails before any test JVM starts.
- An explicit `timeoutMs` shorter than the tests fails the task after the report is written when every mutant would be capped.
- Include patterns of the Test task's `filter` that match no test class fail the task unless `failOnNoMatchingTests = false`.
- A module without test classes is skipped: `No test classes, nothing to analyse`, no report, no threshold.
- A `-Djava.system.class.loader` on the Test task fails the task.

### API (published modules)

- `AnalysisConfig.timeout` is a `TimeoutSetting` instead of a `Duration`: `TimeoutSetting(60.seconds)`.
- `MutantGenerator` has a new abstract `sourceFile`, and `TestExecutor` a new abstract `runIsolated`; implementations outside MutKt must add them (`runIsolated` may delegate to `run`).
- `MutationReport` has new `timeout` and `unmutated` properties; `RunMutationAnalysis.run` throws the new `NoTestsRanException`.
- `derivedEngineClasspath()` is renamed `mutktClasspath()`. It returns only MutKt's own jars or class directories; it no longer includes the JUnit Platform.
- `ForkSettings.engineClasspath` is a required `List<Path>` argument, placed after `parallelism`; it was optional (`null` meant the derived classpath). It must now hold `mutktClasspath()`, the JUnit Platform jars and the vintage engine, as the plugin passes them.
- `ForkSettings` and `JUnitTestExecutor` have a new `testNameFilter` parameter (default empty). A default parameter changes the constructor and `copy` signatures, so code compiled against 0.6.0 fails with `NoSuchMethodError`: rebuild it against 0.6.1.

### Report wording

- TIMEOUT: `Timed out twice, after 12.4 s (...) and after 24.8 s on a rerun`; the JSON `config` has `timeoutSource`.
- Survivors and NO_COVERAGE: a `statusReason` that names the change and the covering tests, and `No test ran the branch or call this mutant changes` when other code on the line ran.
- Killed: `; also covered by <own test class>` when another class's test killed it first; `killedBy` names are cut at 100 characters.
- `(n of m on this line)` ends the `description` of several mutants of one operator on one line.
- ERROR: `<name> killed the mutant but also fails on the original classes when run alone, so the kill is not trusted`; `Forked test JVM failed (exit code 3) while running a mutant: ...`; error messages end with `Last output:`.
- Files with analysed classes but no mutants are listed in the JSON and HTML reports with an empty `mutants` array.

## Migrating from 0.3.x to 0.4.0

0.4.0 is a rebuild, not an upgrade: the plugin id, the extension, the task, the operator ids and several defaults changed. The 0.3.x line is tag `v0.3.3`.

### Setup

| 0.3.x | 0.4.0 |
|---|---|
| plugin id `io.github.rodrigotimoteo.mutation-kotlin` | `io.github.rodrigotimoteo.mutkt` |
| extension `mutationTest { }` | `mutkt { }` |
| task `mutationTest` | `mutkt` |
| reports in `build/reports/mutation` | `build/reports/mutkt` |
| artifacts `mutation-core`, `mutation-test-runner`, ... | `mutkt-*` modules, same group `io.github.rodrigotimoteo` |
| package `com.github.rodrigotimoteo.mutation` | `com.github.rodrigotimoteo.mutkt` |

Recommended (owner to confirm): no alias for the old plugin id. A build that still applies it fails with "plugin not found" instead of loading a plugin whose DSL differs in almost every property below.

### DSL properties

"Removed" means 0.4.0 has no equivalent. Unless a row says otherwise the feature is not planned for 0.4.0. An unknown property fails the build script, so nothing is silently ignored.

| Old property | New | Notes |
|---|---|---|
| `targetClasses` | removed | Was a class directory collection. The `main` output is used; the name now means class globs, see Behavior changes |
| `testClasses` | removed | The `test` task's classes and classpath are used |
| `classpath` | removed | The `test` task's runtime classpath is used |
| `coverageExecFile` | removed | No JaCoCo input; the baseline run replaces it (behavior changes) |
| `autoRunJaCoCo` | removed | Was already a no-op |
| `enabledOperators` | `operators` | Ids are kebab-case (`arithmetic`), see [operators.md](operators.md); empty runs the default eight |
| `timeoutMs` | `timeoutMs` | Default 30000 ms became 60000 ms, and it now caps a deadline derived from the baseline run; left unset it is only a floor (see [dsl.md](dsl.md)) |
| `mutantTimeoutMs` | `timeoutMs` | Deprecated duplicate |
| `maxParallelMutants` | `threads` | Default 4 became the available processors |
| `outputDir` | removed | Fixed at `build/reports/mutkt` |
| `failOnSurvived` | `failBelowScore` | `failBelowScore = 100` is stricter: it also fails on NO_COVERAGE. ERROR mutants are excluded and TIMEOUT counts as detected |
| `failOnMutationScoreThreshold` | `failBelowScore` | 0 meant off; unset means off |
| `failOnScoreThreshold` | `failBelowScore` | Deprecated alias |
| `maxMutationsPerClass` | `maxMutantsPerClass` | Renamed; 0 meant unlimited, unset means unlimited |
| `excludedClasses` | `excludedClasses` | Globs on dotted class names, default empty, see Behavior changes |
| `excludedMethods` | `excludedMethods` | `method` or `pkg.Class#method`; default empty (it was `main`, `toString`, `hashCode`, `equals`, `clone`, `finalize`) |
| `excludeGeneratedClasses` | `excludedClasses` | Android projects start with generated-class globs again (R, BuildConfig, Hilt, Dagger, bindings, Compose; see `docs/dsl.md`); other projects have none, list what you need |
| `targetClassPatterns` | `targetClasses` | Regex became glob |
| `excludeClassPatterns` | `excludedClasses` | Regex became glob |
| `targetPackages` | `targetClasses` | Use `com.example.service.**` |
| `excludePackages` | `excludedClasses` | Use `com.example.generated.**` |
| `targetTestPatterns` | `includeTests` | Regex became glob over test class names; `includeTags` narrows by tag |
| `excludeTestPatterns` | `excludeTests` | Regex became glob over test class names; `excludeTags` narrows by tag |
| `reportFormats` | removed | Always written: console summary, `mutkt.txt`, `mutation-report.json` (Stryker schema) and `mutation-report.html` in `build/reports/mutkt/` (ADR 0003) |
| `showClassScores` | removed | Always shown: the console summary has a table per class, the HTML report scores each file |
| `generateGraph` | removed | The graph report is not planned for 0.4.0 |
| `ciMode` | removed | `reports.console` and `failBelowScore` cover it |
| `verbose` | removed | Was already a no-op |
| `enableIncrementalAnalysis` | removed | The task is up to date until its inputs change; no git-diff mode |
| `enableCache` | removed | No result cache |
| `enableSubsumption` | removed | No subsumption pass |
| `enableWeakMutation` | removed | No weak-mutation pass |
| `enableInlinedFinally` | removed | No inlined-finally filter |
| `enableTestOrdering` | removed | No test ordering |
| `isAndroid` | removed | From 0.5.0, MutKt activates when `com.android.application` or `com.android.library` is applied (AGP 8.4 to 9.x, see [ANDROID.md](ANDROID.md)) |
| `androidPluginType` | removed | Read from the applied Android plugin |
| `androidVariant` | `variant` (0.5.0) | Default: the only variant of the `debug` build type; one variant per run |
| `androidContext` | removed | MutKt reads the variant's classes and unit-test task from AGP |

New in 0.4.0 with no old counterpart: `engines`, `includeTags`, `excludeTags` (they were constructor arguments of the old engine, not DSL), and `reports.console`. See [dsl.md](dsl.md).

### Removed APIs

ADR 0004: no JUnit extension API and no runner module. Existing tests run unchanged against each mutant.

- `@MutKtTest`, the JUnit `MutKtExtension` and `MutKt.underTest { }`: delete them from tests; the `mutation-test-runner` dependency goes with them.
- `MutationRegistry` (a JVM-wide singleton) and the programmatic `MutationEngine` / `MutationEngineConfig` entry points: not published.
- `@SuppressMutations` stays, with the same `operators` and `reason`, but moved to `com.github.rodrigotimoteo.mutkt.annotations` (module `mutkt-annotations`). Operator names in `operators = [...]` use the new ids.

### Behavior changes

- **Score.** 0.3.x: killed / total as a rounded integer. 0.4.0: (KILLED + TIMEOUT) / (total - ERROR) as a decimal; NO_COVERAGE and SURVIVED count as not detected, ERROR mutants are left out (ADR 0002). Scores move, so re-baseline `failBelowScore`.
- **Class filters.** Globs only, on dotted names: `*` stays in a segment, `**` crosses dots. 0.3.x slashed patterns such as `**/*Test` become `**Test`. JVM projects have no default exclusions any more (0.3.x skipped tests, `BuildConfig`, `R`, Dagger and Hilt output and more): only `main` classes are mutated, but exclude generated code yourself. Android projects start `excludedClasses` with globs for R, BR, BuildConfig, Hilt, Dagger, view and data binding and Compose (see [dsl.md](dsl.md#android-generated-classes)); `add` extends them and `=` replaces them.
- **Operators.** The default set started as the same six as 0.3.x (`arithmetic`, `conditionals-boundary`, `negate-conditionals`, `null-returns`, `return-vals`, `empty-returns`); `true-returns` and `false-returns` joined it after 0.5.0, as in PIT's defaults. A non-empty `operators` runs exactly those ids. Site differences per operator are in [parity.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/parity.md).
- **JUnit engines.** Unset, every engine on the test runtime classpath runs except `junit-platform-suite`, which 0.3.x also ran: opt in with `engines` and put the engine on the test runtime classpath (ADR 0005). MutKt supplies the vintage engine itself when the project has none.
- **Forked JVM pool.** Mutants run in child JVMs that copy the `test` task's JVM setup; a hung mutant is killed and reported as TIMEOUT (ADR 0008).
- **Java agents.** As in 0.3.x, the `test` task's `-javaagent` arguments reach the test runs, so mocking agents (MockK, Mockito inline) keep working; coverage agents (JaCoCo, Kover) are now dropped. See the [FAQ](faq.md#do-mocking-libraries-work).
- **Baseline run.** The selected tests run once on the original classes first; a red baseline fails the task before any mutant is scored.
- **Reports.** Console summary, `mutkt.txt`, `mutation-report.html` and Stryker-schema `mutation-report.json` in `build/reports/mutkt/` (ADR 0003); the CSV, XML and graph formats are gone.
- **Gradle.** The task is up to date when nothing changed and supports the configuration cache. Requires JDK 17 or 21 and Gradle 8.11 or later, including 9.x.
