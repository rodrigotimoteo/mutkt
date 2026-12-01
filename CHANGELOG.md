# Changelog

All notable changes to this project are documented here. Format: Keep a Changelog; versions: SemVer.

## [Unreleased]

### Added

- `testTask`: the name of the Test task whose JVM arguments, system properties, working directory, Java launcher, classpath and test classes the mutants' test runs use (default `test`, on Android the `variant`'s unit-test task). A build whose `test` task only depends on other Test tasks, such as one per database that sets system properties and adds a JDBC driver, failed the baseline because MutKt read `test`'s settings; `mutkt { testTask = "testH2" }` reads that task's instead. A name that is missing or not a Test task of the project fails the build with the names of its Test tasks ([dsl](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/dsl.md#test-task)).

### Changed

- A survivor's `statusReason` in the JSON and HTML reports was one fixed sentence per operator, so it often contradicted the tests that covered the mutant. It now names what the mutant changed, in source terms where the bytecode allows (`` the boundary of the `<` / `>=` test moved ``, `returns null instead of the computed value`; a comparison is named with its negation, since the bytecode does not say which one the source wrote), and the covering test classes that still passed, then the operator's hint. A NO_COVERAGE mutant's `statusReason` reads `No test reached this code` ([docs/dsl.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/dsl.md)).
- Mutants of one operator on one line end their `description` in the JSON and HTML reports with `(n of m on this line)`, so they no longer read alike; mutants without a line number are not numbered.
- A TIMEOUT capped at `timeoutMs` reads `Timed out after 60.0 s (capped at timeoutMs = 60 s, default)` (`configured` when the build sets another value), and the JSON report's `config` names `timeoutMs` and `timeoutSource`.
- API: `AnalysisConfig.timeout` is a `TimeoutSetting` (the limit and whether it is the default) instead of a `Duration`; callers wrap the value, `TimeoutSetting(60.seconds)`. `MutationReport` has a new `timeout` property, null by default.

### Fixed

- The `values()` and `valueOf(String)` javac generates for a Java enum are no longer mutated. javac gives them the line of the enum declaration, so they escaped the rule that skips line-less compiler-generated members, and their mutants were reported on that line; the Kotlin rule that skipped them by name applied only to classes with `@kotlin.Metadata`. Generated enum members (also kotlinc's `getEntries()`) are now recognised in any enum class by their name, descriptor and whole body; user methods of an enum, including overloads such as `values(int)`, stay mutated ([operators](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md#noise-filters)).
- A mutated class whose method signatures name a type absent at test runtime (a `compileOnly` dependency the tests never load) no longer ends every one of its mutants as ERROR `NoClassDefFoundError`. Before the tests ran, MutKt linked the mutant through reflection, which also loads every parameter and return type its methods declare; the original class never needed them. The mutant is now linked without loading those types, so a mutant that fails verification is still an ERROR before any test runs.
- `mutkt` no longer fails with `Could not create task ':test'` / `Cannot change dependencies of dependency configuration ':testImplementation' after it has been included in dependency resolution` when the build adds test dependencies while configuring the Test task (`tasks.withType<Test>().configureEach { dependencies.add("testImplementation", …) }`, as convention plugins that add JUnit engines do). The check for a missing `junit-platform-launcher` resolved the test runtime classpath while Gradle computed `mutkt`'s dependencies, before the Test task was created; the Test task is now created and configured first.
- `mutkt` now runs the tasks the Test task (`testTask`) depends on, through `dependsOn` or as producers of its inputs, so tests that read a file such a task generates, or a local repository it publishes to, no longer fail the baseline. Test tasks it depends on directly, and the Test task itself, still do not run; the finalizers (`finalizedBy`) of the tasks that do run now run too ([faq](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/faq.md#why-do-tests-pass-with-the-test-task-but-fail-in-mutkt)).
- Tests that read the project's classes or resources through the system class loader (`ClassLoader.getSystemResourceAsStream`, ASM's `ClassReader(String)`) no longer fail in the test JVMs with `IOException: Class not found` or a null stream while they pass under the `test` task. Those JVMs' classpath holds only MutKt's jars; their system class loader now finds resources in the current run's project classes and classpath first, a mutated class as its mutated bytes. Service files (`META-INF/services`) stay hidden from it and project classes still do not load through it. A `-Djava.system.class.loader` on the `test` task now fails the task, and the test JVMs send JVM log output, the build's `-Xlog` to stdout included, to stderr ([ADR 0014](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0014-child-system-class-loader.md), [faq](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/faq.md#why-do-tests-pass-with-the-test-task-but-fail-in-mutkt)).
- Kill confirmation no longer turns real kills into ERROR `flaky test <name>`. The rerun on the original classes ran in the test JVM the mutant had just used, so state the mutant's run left there (a server still bound to a fixed port, a running thread, a system property) failed it too; it now runs in a new test JVM, which takes an idle one's place. It also ran the killing test class whole when the mutant had run only some of its methods, so a method the mutant never ran could mark the kill flaky; the class still reruns whole once, and only when that fails do the tests of it the mutant ran rerun, once per such set, and decide ([faq](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/faq.md#what-about-flaky-tests)).
- API: the `TestExecutor` port has a new abstract method, `runIsolated`, which kill confirmation uses; an implementation outside MutKt must add it (delegating to `run` keeps the old behavior).
- Code generated by the kotlinx.serialization compiler plugin is no longer mutated: the methods of a `X$$serializer` class (it implements `GeneratedSerializer`) and the `Companion.serializer()` accessors (`serializer(typeSerial0, …)` for a generic class, and `generatedSerializer` with `@KeepGeneratedSerializer`). The plugin gives this code the class declaration's line, so it escaped the rule that skips line-less compiler-generated members, and its mutants survived or had no coverage. User-written `KSerializer` implementations and the user's members of a `@Serializable` class are still mutated ([operators](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md#noise-filters)).
- Applying the plugin no longer puts JUnit jars (`junit-platform-launcher`, `-engine`, `-commons`, `junit-vintage-engine`, `opentest4j`, `junit:junit`, `hamcrest-core`) on the build's buildscript classpath, so a build that locks that classpath no longer fails at configuration with "not part of the dependency lock state". The Platform and vintage engine the test JVMs fall back to now ship inside the plugin jar; which Platform runs is unchanged.
- Members kotlinc generates to forward an interface implemented by a delegate (`class Q : StateFlow<T> by state`, `class A : List<X> by list`) are no longer mutated. They carry no line number, so their mutants were reported at line 1 of the file and tested only the delegate call. They are recognised by their bytecode shape; an override written in the delegating class stays mutated ([docs/operators.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md#noise-filters)).
- `return-vals`, `null-returns`, `empty-returns`, `true-returns` and `false-returns` no longer create a mutant whose replacement is the value the method already returns, which behaved as the original and always survived. A return was skipped only when the constant came directly before it; a constant that reaches the return through a local and a finally body (`try { return 0; } finally { ... }`, Java and Kotlin), past a `MONITOREXIT` (a Java `synchronized` block) or through a `GOTO` (Kotlin `synchronized` and `try` expressions) was mutated. The value is now followed back along the only path to the return; a return reached from a merge point keeps its site ([docs/operators.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md#values-already-returned)).
- A JUnit Platform launcher extension on the test runtime classpath (a `LauncherSessionListener`, `LauncherDiscoveryListener`, `PostDiscoveryFilter` or `TestExecutionListener` registered in `META-INF/services`) that cannot be instantiated, such as one written for another test runner whose classes are absent, no longer fails the baseline with a `ServiceConfigurationError`. A default launcher fails on such a provider; MutKt skips it, names it with its cause in the `--info` log, and registers the extensions that load, leaving out the test execution listeners that `junit.platform.execution.listeners.deactivate` matches (before instantiating them). A JUnit Platform older than 1.8 registers its extensions as before.

## [0.6.0] - 2026-11-30

Faster runs that test the methods reaching each mutant, fewer mutants that test nothing, a survivor baseline and result history for CI, and clearer causes when the baseline fails. Changes since 0.5.0; the rc sections below list them by release candidate.

### Added

- Survivor baseline: `./gradlew mutktUpdateBaseline` writes the current survivors to a committed `mutkt-baseline.json`, and with `failOnNewSurvivors = true` `mutkt` fails only on survivors that file does not accept. An entry is the mutant id and a digest of its method's code without line numbers, so moving lines keeps it and any other change to the method asks for a review ([ADR 0013](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0013-survivor-baseline.md)).
- Result history: `mutkt` keeps its KILLED, SURVIVED and TIMEOUT results in `historyFile` (default `build/mutkt/history.json`) and the next run reuses those of mutants whose mutated code, covering test classes and reached classes did not change; any change to the plugin, the settings, the JVM or the test runtime classpath drops them all. The summary reads `Mutants: 16 (12 reused)`. A corrupt file fails the task with a message to delete it. A CI recipe with `actions/cache` is in [getting-started](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/getting-started.md#keep-results-between-ci-runs) ([ADR 0011](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0011-result-history.md)).
- `includeTests` and `excludeTests`: test class globs (the syntax of `targetClasses`) that pick which test classes run against the mutants and in the baseline, so a test class that fails on this host (a screenshot test that needs its container) no longer blocks the run: `mutkt { excludeTests.add("**.*ScreenshotTest") }`. The summary names how many test classes they left out. The `test` task's `filter` is not read ([docs/dsl.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/dsl.md#test-classes)).
- New opt-in operators ([docs/operators.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md)):
  - `when-switch`: a `when` over Int, Char or String constants sends one case to the else branch, or the else branch to the first case.
  - `remove-negation`: removes a unary minus (`INEG`/`LNEG`/`FNEG`/`DNEG`), so `-x` becomes `x`, as PIT's negation mutator does.
  - `stdlib-swap`: swaps a Kotlin stdlib collection, sequence, array or string call for its opposite with the same signature (`any`/`none`, `first`/`last`, `firstOrNull`/`lastOrNull`, `min`/`max` and their `OrNull` and `With` forms, `take`/`drop`, `sorted`/`sortedDescending`, and `Sequence.filter`/`filterNot`). Lambda overloads are inline and have no site.
  - `strings`, for tests that assert on log lines and messages: a string literal becomes `""`, or one part (text or value) of a template or concatenation is dropped, in both the `StringConcatFactory` form of JVM 9+ targets and the `StringBuilder` form of JVM 1.8 targets. Literals used as keys (`when` labels, `==`, `Class.forName`, `System.getProperty` and the like) are not mutated.
  - `extreme`: replaces a whole method body with a default return (nothing, false, 0, `""`, empty, `this` for a builder, else null), one mutant per method, as Descartes does. A survivor marks a pseudo-tested method: tests run it, but none depends on what it does.
- Reports:
  - `mutation-report.sarif` (SARIF 2.1.0) lists survivors and uncovered mutants at their source lines for GitHub code scanning, and on GitHub Actions the first 50 survivors are logged as `::warning` annotations on the pull request diff ([getting-started](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/getting-started.md#github-actions)).
  - Survivor triage: the console summary groups survivors by method, the method with the most first, names the test classes that reached them and ends with a one-line hint per operator; it lists at most 10 methods and 5 survivors per method, the rest are in the HTML report. The JSON and HTML reports put the hint in each survivor's `statusReason`.
  - A killed mutant's `statusReason` ends in `(assertion)` when the killing test failed with an `AssertionError` (any subclass: JUnit, kotlin.test, AssertJ, Truth, Kotest, Mockito) and `(exception)` otherwise, and the console summary adds `Killed 120 (assertions 95, exceptions 25)` above the score line. The score is unchanged.
  - A TIMEOUT's `statusReason` gives the deadline it ran under and where it came from, `Timed out after 12.4 s (4x covering tests + 4 s)` or `Timed out after 60.0 s (capped at timeoutMs)`, so a real hang can be told from a tight deadline. When any mutant timed out, the console score line counts kills and timeouts apart: `Score: 87.5% (13 killed, 1 timed out)`, and the JSON report's `config` holds the `killed`, `timedOut`, `survived`, `noCoverage` and `error` counts ([faq](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/faq.md#why-does-timeout-count-as-detected)).
- A `targetClasses` glob that matches no class of the module is named in a build warning, instead of the run quietly ending with `Mutants: 0`. The warning gives `matched 0 classes`, the nearest packages and the difference between `*`, which stays within one package, and `**`, which also matches subpackages (`com.example.*` does not match `com.example.data.Repo`, `com.example.**` does). It only warns, so a convention plugin can set the same globs on every module ([dsl](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/dsl.md#class-globs)).
- `./gradlew mutkt --info` logs the first test JVM's launch (Java executable, working directory, names of added environment variables, JVM arguments with system properties by name only, and classpath entries in lookup order) and where the main and test classes were copied from, to compare with the `test` task. The FAQ says which test task settings the test JVMs copy and which they do not (`forkEvery`, `maxParallelForks`, `environment`) ([faq](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/faq.md#why-do-tests-pass-with-the-test-task-but-fail-in-mutkt)).

### Changed

- A Jupiter mutant runs only the test methods that reached it, not their whole classes; a class reached outside its methods (`@BeforeAll`, nested set-up), a class with shared per-class state (`@TestInstance(PER_CLASS)`, `@TestMethodOrder`) and other engines (JUnit 4, Robolectric, Kotest, Spek) still run whole. On spring-petclinic-kotlin the run takes 108 s instead of 166 s.
- Mutants no test can reach are NO_COVERAGE rather than SURVIVED: a mutant whose class has coverage probes but was never entered during the baseline (a `lazy { }` in an untouched object, an unused interface default method) is no longer run against the whole suite. Interfaces with code now get probes ([ADR 0010](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0010-per-test-coverage.md)).
- Kills are confirmed: the first time a test class kills a mutant, it runs once more on the original classes, and when it fails there too its kills are ERROR (`flaky test <name>`) rather than KILLED, so a test that fails alone or every time no longer inflates the score. Each distinct killing test class costs one more test class run ([faq](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/faq.md#what-about-flaky-tests)).
- A red baseline no longer stops at its first failing test class: it runs them all, and the error lists every failing class with its first failure, one per line (at most 20, then `... and N more`), also when the baseline then times out. Every failing class's first failure, with its stack trace (at most 40 frames per exception, with its `Caused by` chain and suppressed exceptions), goes to `build/reports/mutkt/baseline-failures.txt`, and the error ends with `Stack traces: <path>`, so a suite that fails for one reason, such as its environment, shows the whole picture and its cause in one run ([faq](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/faq.md#why-do-tests-pass-with-the-test-task-but-fail-in-mutkt)).
- Breaking (scores change): `true-returns` and `false-returns` run by default, as in PIT's default group: a method returning `Boolean` gets one mutant returning true and one returning false (none for a return that is already that constant). Runs with an empty `operators` produce more mutants; list the six previous ids in `operators` to keep the old set ([docs/operators.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md)). `constructor-calls` stays opt-in.
- Breaking (scores change): fewer equivalent mutants, which Kotlin callers cannot tell from the original ([operators](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md#reference)):
  - `null-returns` mutates only returns that may be null in Kotlin. A method of a Kotlin class that kotlinc declares non-null (`@NotNull`) has no null mutant any more, since its callers fail with an NPE at once and the kill tests nothing; a non-null `String` method gets an `empty-returns` mutant that returns `""` instead (not for value-class-mangled methods). Private members, generic `T` and platform-typed methods carry no annotation, and Java methods are not trusted even when annotated, so all of them keep their null mutants. The opt-in `non-void-method-calls` likewise replaces a call by null only when its callee is not declared non-null.
  - `null-returns` no longer turns a returned `Unit` into null (the trailing `Unit` of a lambda or suspend block): Kotlin never reads that value.
  - `null-safety` no longer removes the `Intrinsics.checkNotNullParameter` checks kotlinc inserts for non-null parameters: Kotlin callers cannot pass null (524 survivors and no kills on the e2e corpus). `!!`, platform-type and `lateinit` checks are still mutated.
- Fewer mutants in code the compilers generate ([operators](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md#noise-filters)):
  - kotlinc: the coroutine state machine (`COROUTINE_SUSPENDED` checks and returns, the `Unit` result of a Unit suspend function, the continuation prologue and re-entry), enum `values`/`valueOf`/`getEntries`, and SAM adapter classes. On the ten release-check projects this removes 437 of 4891 mutants, including 49 of the 77 timeouts ([generated code](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md#generated-code-on-the-e2e-corpus)).
  - Value classes: `equals-impl`, `equals-impl0`, `hashCode-impl`, `toString-impl`, `box-impl` and `unbox-impl` are no longer mutated, as the `equals`, `hashCode` and `toString` wrappers already were not. `constructor-impl` (the `init` blocks) and a `toString` you write on a value class are still mutated.
  - The Compose compiler plugin, in `@Composable` functions and lambdas: `Composer` calls (groups, `changed`, `getSkipping`, tracing, `updateScope`), the `$changed`/`$default`/`$dirty` bit tests, the `remember` cache around the user's calculation, and the generated restart lambdas. The user's own branches and calls stay.
  - KSP, kapt and AGP: classes compiled from sources under `build/generated` (Room's `_Impl`, Moshi adapters) are skipped by default, found by their `SourceFile` rather than by name; a class is still mutated when a file of that name exists anywhere in the main source directories. `excludedClasses` starts with `<generated>`. A JVM build that sets `excludedClasses` with `=` (or `set`) drops that entry and so still mutates generated classes; use `excludedClasses.add(...)` to keep it.
- A Jupiter project no longer has to declare `junit-platform-launcher` (Gradle 9 adds none): when the test runtime classpath has `junit-platform-engine` but no launcher, `mutkt` resolves the launcher at the engine's version from the project's repositories, so the mutants run on the project's JUnit Platform rather than MutKt's 1.10.2. Android variants get the same lookup. If it cannot be resolved (offline), the bundled Platform is used and the build logs a warning naming the dependency to add.
- Breaking: Gradle 8.10 is no longer supported; the minimum is Gradle 8.11. MutKt is now built with Kotlin 2.4, which compiles for Kotlin 2.0 at the oldest, and Gradle 8.11 is the first Gradle with Kotlin 2.0 ([ADR 0005](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0005-support-matrix.md)).

### Fixed

- The test JVMs search the test task's classpath in its order: MutKt's copies of the main and test classes stand where those classes were, instead of before every other entry. Robolectric and tests that read resources (`robolectric.properties`, a config directory, `R.jar` on Android) now find the same file first as in the `test` task ([faq](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/faq.md#why-do-tests-pass-with-the-test-task-but-fail-in-mutkt)).
- A mutant in a lambda passed to a `Flow` `map`, `filter` or `combine` (or another inline function that kotlinc copies into a new class) is reported at its line in your file, not at a line of the library's `Emitters.kt` that the reports showed as line 1. The library's `collect`/`emit` code copied around the lambda gets no mutants any more. Lines are read from the class's SMAP; a mutant there whose line maps to no file of yours is reported without file and line. Mutant ids in these `$$inlined$` classes change: run `./gradlew mutktUpdateBaseline` if your survivor baseline lists any ([operators](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md#noise-filters)).
- A test class that defines a class with the same name as a main class (tusky's test `TuskyApplication`) is no longer replaced by the main one during the coverage baseline; the main class is neither probed nor mutated, since the tests load the test version.
- A `test` task on a JDK 8 or 11 toolchain fails `mutkt` at once with a message naming that Java version and asking for a Java 17 or newer launcher, instead of a baseline failure with an `UnsupportedClassVersionError` from the child JVMs.
- Docs: mutants reached only through another project's classes on the test classpath (its test fixtures, for instance) are killed, as they have been since 0.5.0 loads each run in one class loader. The known-gap note is gone, and a multi-module build now tests it.

### Known issues

- On some Android apps, Robolectric tests that load Android resources (a drawable that resolves to a placeholder colour, `Resources$NotFoundException: File (null) from resource ID …`) fail in MutKt's baseline while they pass under the `test` task. The cause is under investigation. Workaround: leave those classes out with `excludeTests`, or choose the classes to run with `includeTests` ([faq](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/faq.md#why-do-tests-pass-with-the-test-task-but-fail-in-mutkt)).

### Benchmark

The same 10-project release gate as rc.2 (MacBook, 11 cores); every project passes its expectations. The numbers are unchanged since rc.2: re-run on 2026-11-29 on the commit that became master `2c25bd1`. Full table: [docs/benchmark.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/benchmark.md).

## [0.6.0-rc.2] - 2026-11-28

### Added

- `includeTests` and `excludeTests`: test class globs (the syntax of `targetClasses`) that pick which test classes run against the mutants and in the baseline, so a test class that fails on this host (a screenshot test that needs its container) no longer blocks the run: `mutkt { excludeTests.add("**.*ScreenshotTest") }`. The summary names how many test classes they left out. The `test` task's `filter` is not read ([docs/dsl.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/dsl.md#test-classes)).
- A TIMEOUT's `statusReason` in the JSON and HTML reports gives the deadline it ran under and where it came from, `Timed out after 12.4 s (4x covering tests + 4 s)` or `Timed out after 60.0 s (capped at timeoutMs)`, so a real hang can be told from a tight deadline. When any mutant timed out, the console score line counts kills and timeouts apart: `Score: 87.5% (13 killed, 1 timed out)`, and the JSON report's `config` holds the `killed`, `timedOut`, `survived`, `noCoverage` and `error` counts ([faq](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/faq.md#why-does-timeout-count-as-detected)).
- A `targetClasses` glob that matches no class of the module is now named in a build warning, instead of the run quietly ending with `Mutants: 0`. The warning gives `matched 0 classes`, the nearest packages and the difference between `*`, which stays within one package, and `**`, which also matches subpackages (`com.example.*` does not match `com.example.data.Repo`, `com.example.**` does). It only warns, so a convention plugin can set the same globs on every module ([dsl](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/dsl.md#class-globs)).
- `./gradlew mutkt --info` logs the first test JVM's launch (Java executable, working directory, names of added environment variables, JVM arguments with system properties by name only, and classpath entries in lookup order) and where the main and test classes were copied from, to compare with the `test` task. The FAQ says which test task settings the test JVMs copy and which they do not (`forkEvery`, `maxParallelForks`, `environment`) ([faq](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/faq.md#why-do-tests-pass-with-the-test-task-but-fail-in-mutkt)).

### Changed

- Fewer mutants in the members kotlinc generates for a value class: `equals-impl`, `equals-impl0`, `hashCode-impl`, `toString-impl`, `box-impl` and `unbox-impl` are no longer mutated, as the `equals`, `hashCode` and `toString` wrappers already were not. Tests rarely kill these mutants, so they showed up as survivors. `constructor-impl` (the `init` blocks) and a `toString` you write on a value class are still mutated ([operators](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md#noise-filters)).
- A red baseline no longer stops at its first failing test class: it runs them all, and the error lists every failing class with its first failure, one per line (at most 20, then `... and N more`), also when the baseline then times out, so a suite that fails for one reason, such as its environment, shows the whole picture in one run ([dsl](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/dsl.md)).

### Fixed

- A mutant in a lambda passed to a `Flow` `map`, `filter` or `combine` (or another inline function that kotlinc copies into a new class) is reported at its line in your file, not at a line of the library's `Emitters.kt` that the reports showed as line 1. The library's `collect`/`emit` code copied around the lambda gets no mutants any more. Lines are read from the class's SMAP; a mutant there whose line maps to no file of yours is reported without file and line. Mutant ids in these `$$inlined$` classes change (their library sites are gone, so ordinals shift): run `./gradlew mutktUpdateBaseline` if your survivor baseline lists any ([operators](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md#noise-filters)).

### Benchmark

Release-gate run on 10 open-source projects (MacBook, 11 cores); every project passes its expectations. Full table: [docs/benchmark.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/benchmark.md). Against rc.1, value-class members and inlined library copies are gone: architecture-samples 161 → 149 mutants, diffuse 288 → 280, nowinandroid 50 → 49; the other projects are unchanged.

## [0.6.0-rc.1] - 2026-11-28

### Changed

- A Jupiter mutant runs only the test methods that reached it, not their whole classes; a class reached outside its methods (`@BeforeAll`, nested set-up), a class with shared per-class state (`@TestInstance(PER_CLASS)`, `@TestMethodOrder`) and other engines (JUnit 4, Robolectric, Kotest, Spek) still run whole. On spring-petclinic-kotlin the run takes 108 s instead of 166 s.
- Mutants no test can reach are NO_COVERAGE rather than SURVIVED: a mutant whose class has coverage probes but was never entered during the baseline (a `lazy { }` in an untouched object, an unused interface default method) is no longer run against the whole suite. Interfaces with code now get probes ([ADR 0010](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0010-per-test-coverage.md)).
- `null-returns` no longer turns a returned `Unit` into null (the trailing `Unit` of a lambda or suspend block): Kotlin never reads that value, so the mutant was equivalent.
- `null-safety` no longer removes the `Intrinsics.checkNotNullParameter` checks kotlinc inserts for non-null parameters: Kotlin callers cannot pass null, so these mutants were equivalent unless Java called in (524 survivors and no kills on the e2e corpus). `!!`, platform-type and `lateinit` checks are still mutated.
- Breaking: Gradle 8.10 is no longer supported; the minimum is Gradle 8.11. MutKt is now built with Kotlin 2.4, which compiles for Kotlin 2.0 at the oldest, and Gradle 8.11 is the first Gradle with Kotlin 2.0 ([ADR 0005](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0005-support-matrix.md)).
- A Jupiter project no longer has to declare `junit-platform-launcher` (Gradle 9 adds none): when the test runtime classpath has `junit-platform-engine` but no launcher, `mutkt` resolves the launcher at the engine's version from the project's repositories, so the mutants run on the project's JUnit Platform rather than MutKt's 1.10.2. Android variants get the same lookup. If it cannot be resolved (offline), the bundled Platform is used as before and the build logs a warning naming the dependency to add.
- Kills are confirmed: the first time a test class kills a mutant, it runs once more on the original classes, and when it fails there too its kills are ERROR (`flaky test <name>`) rather than KILLED, so a test that fails alone or every time no longer inflates the score. Each distinct killing test class costs one more test class run ([faq](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/faq.md#what-about-flaky-tests)).
- `true-returns` and `false-returns` run by default, as in PIT's default group: a method returning `Boolean` gets one mutant returning true and one returning false (none for a return that is already that constant). Runs with an empty `operators` produce more mutants, so the score may move; list the six previous ids in `operators` to keep the old set ([docs/operators.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md)). `constructor-calls` stays opt-in.
- Fewer mutants in code kotlinc generates: the coroutine state machine (`COROUTINE_SUSPENDED` checks and returns, the `Unit` result of a Unit suspend function, the continuation prologue and re-entry), enum `values`/`valueOf`/`getEntries`, and SAM adapter classes. On the ten release-check projects this removes 437 of 4891 mutants, including 49 of the 77 timeouts ([operators](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md#generated-code-on-the-e2e-corpus)).
- Breaking (scores change): `null-returns` mutates only returns that may be null in Kotlin. A method of a Kotlin class that kotlinc declares non-null (`@NotNull`) has no null mutant any more, since its callers fail with an NPE at once and the kill tests nothing; a non-null `String` method gets an `empty-returns` mutant that returns `""` instead (not for value-class-mangled methods). Private members, generic `T` and platform-typed methods carry no annotation, and Java methods are not trusted even when annotated, so all of them keep their null mutants. The opt-in `non-void-method-calls` likewise replaces a call by null only when its callee is not declared non-null ([operators](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md#reference)).
- Fewer mutants in code the Compose compiler plugin inserts into `@Composable` functions and lambdas: `Composer` calls (groups, `changed`, `getSkipping`, tracing, `updateScope`), the `$changed`/`$default`/`$dirty` bit tests, the `remember` cache around the user's calculation, and the generated restart lambdas. The user's own branches and calls stay ([operators](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md#noise-filters)).

### Added

- Survivor baseline: `./gradlew mutktUpdateBaseline` writes the current survivors to a committed `mutkt-baseline.json`, and with `failOnNewSurvivors = true` `mutkt` fails only on survivors that file does not accept. An entry is the mutant id and a digest of its method's code without line numbers, so moving lines keeps it and any other change to the method asks for a review ([ADR 0013](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0013-survivor-baseline.md)).
- Result history: `mutkt` keeps its KILLED, SURVIVED and TIMEOUT results in `historyFile` (default `build/mutkt/history.json`) and the next run reuses those of mutants whose mutated code, covering test classes and reached classes did not change; any change to the plugin, the settings, the JVM or the test runtime classpath drops them all. The summary reads `Mutants: 16 (12 reused)`. A corrupt file fails the task with a message to delete it. A CI recipe with `actions/cache` is in [getting-started](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/getting-started.md#keep-results-between-ci-runs) ([ADR 0011](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0011-result-history.md)).
- `mutation-report.sarif` (SARIF 2.1.0) lists survivors and uncovered mutants at their source lines for GitHub code scanning, and on GitHub Actions the first 50 survivors are logged as `::warning` annotations on the pull request diff ([getting-started](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/getting-started.md#github-actions)).
- Opt-in `when-switch` operator: a `when` over Int, Char or String constants sends one case to the else branch, or the else branch to the first case ([docs/operators.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md)).
- Opt-in operator `remove-negation`: removes a unary minus (`INEG`/`LNEG`/`FNEG`/`DNEG`), so `-x` becomes `x`, as PIT's negation mutator does.
- Opt-in operator `stdlib-swap`: swaps a Kotlin stdlib collection, sequence, array or string call for its opposite with the same signature (`any`/`none`, `first`/`last`, `firstOrNull`/`lastOrNull`, `min`/`max` and their `OrNull` and `With` forms, `take`/`drop`, `sorted`/`sortedDescending`, and `Sequence.filter`/`filterNot`). Lambda overloads are inline and have no site ([docs/operators.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md)).
- Reports tell assertion kills from exception kills: a killed mutant's `statusReason` ends in `(assertion)` when the killing test failed with an `AssertionError` (any subclass: JUnit, kotlin.test, AssertJ, Truth, Kotest, Mockito) and `(exception)` otherwise, and the console summary adds `Killed 120 (assertions 95, exceptions 25)` above the score line. The score is unchanged.
- Opt-in operator `strings`, for tests that assert on log lines and messages: a string literal becomes `""`, or one part (text or value) of a template or concatenation is dropped, in both the `StringConcatFactory` form of JVM 9+ targets and the `StringBuilder` form of JVM 1.8 targets. Literals used as keys (`when` labels, `==`, `Class.forName`, `System.getProperty` and the like) are not mutated ([docs/operators.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md)).
- Opt-in operator `extreme`: replaces a whole method body with a default return (nothing, false, 0, `""`, empty, `this` for a builder, else null), one mutant per method, as Descartes does. A survivor marks a pseudo-tested method: tests run it, but none depends on what it does.
- Classes compiled from sources under `build/generated` (KSP, kapt, AGP: Room's `_Impl`, Moshi adapters) are skipped by default, found by their `SourceFile` rather than by name; a class is still mutated when a file of that name exists anywhere in the main source directories. `excludedClasses` starts with `<generated>`. A JVM build that sets `excludedClasses` with `=` (or `set`) drops the default `<generated>` entry and so still mutates generated classes; use `excludedClasses.add(...)` to keep it.
- Survivor triage: the console summary groups survivors by method, the method with the most first, names the test classes that reached them and ends with a one-line hint per operator; it lists at most 10 methods and 5 survivors per method, the rest are in the HTML report. The JSON and HTML reports put the hint in each survivor's `statusReason`.

### Fixed

- A test class that defines a class with the same name as a main class (tusky's test `TuskyApplication`) is no longer replaced by the main one during the coverage baseline; the main class is neither probed nor mutated, since the tests load the test version.
- A `test` task on a JDK 8 or 11 toolchain fails `mutkt` at once with a message naming that Java version and asking for a Java 17 or newer launcher, instead of a baseline failure with an `UnsupportedClassVersionError` from the child JVMs.
- Docs: mutants reached only through another project's classes on the test classpath (its test fixtures, for instance) are killed, as they have been since 0.5.0 loads each run in one class loader. The known-gap note is gone, and a multi-module build now tests it.

### Benchmark

Release-gate run on 10 open-source projects (MacBook, 11 cores); every project passes its expectations. Full table: [docs/benchmark.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/benchmark.md).

| Project | Mutants | Score | Wall time (0.5.0 → 0.6.0-rc.1) |
|---|---|---|---|
| strikt | 425 | 82.6% | 1m25s → 39s |
| http4k | 71 | 84.5% | 1m3s → 53s |
| spring-petclinic-kotlin | 61 | 77.0% | 4m07s → 1m31s |
| architecture-samples | 161 | 52.2% | 50s → 38s |
| nowinandroid | 50 | 50.0% | 1m → 42s |
| chucker | 812 | 38.8% | 8m47s → 5m1s |
| tusky | 757 | 28.0% | 6m41s → 5m56s |
| diffuse | 288 | 24.0% | 11s → 10s |
| gradle-semver-plugin | 182 | 16.5% | 17s → 15s |
| pluto | 352 | 1.1% | 54s → 28s |

Scores move against 0.5.0 mostly because mutants that tested nothing are gone: kills that only came from returning null where Kotlin forbids it, and survivors on code kotlinc or the Compose compiler generates.

## [0.5.0] - 2026-11-27

Android support, and mutants that run only the tests that reach them.

### Added

- Android support, for local unit tests on AGP 8.4 through 9.x (tested on 8.4.2, 8.13.2 and 9.5.3; AGP 9 needs Gradle 9.1 or later). Setup in [docs/getting-started.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/getting-started.md#android).
  - The plugin activates on `com.android.application` and `com.android.library`. `mutkt { variant = "debug" }` (the default) picks one variant; a variant that does not exist or has no unit tests fails the build with the names of those that have them. AGP must be declared in the same `plugins { }` block as MutKt or a parent project's.
  - `mutkt` mutates the variant's Kotlin and Java classes as AGP compiled them, with AGP 8's Kotlin Android plugin or AGP 9's built-in Kotlin, and runs the tests with the classpath and JVM settings of its `test<Variant>UnitTest` task, without running that task. The configuration cache is supported.
  - `excludedClasses` starts with globs for generated classes (R, BR, BuildConfig, Hilt, Dagger, view and data binding, Compose); `add` extends them, `=` replaces them.
  - Multi-module apps: each module has its own `mutkt` task and reports, and an app's tests may use Android library modules and AAR dependencies.
  - Robolectric tests are supported. Each mutant gets its own test JVM, limited to two cores.
  - Instrumented tests (`src/androidTest`) are not supported.
- Gradle 9 support: the plugin is tested on Gradle 8.10, 8.14.3 and 9.9.2. On Gradle 9, declare `testRuntimeOnly("org.junit.platform:junit-platform-launcher")`, because Gradle no longer adds it.
- Per-test coverage: the baseline run records which test classes reach each mutant. A mutant then runs only those classes, in baseline order, and one that no test reaches is NO_COVERAGE without a run ([ADR 0010](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0010-per-test-coverage.md)). This works with Robolectric too. On the ten real projects of the release check, runs got much shorter, with no killed mutant lost; most former survivors are now reported as NO_COVERAGE. Mutants that coverage cannot place (class initialisers, `lazy` bodies created there) still run the whole suite. The JSON report lists each mutant's covering test classes in `coveredBy`.
- JUnit 4 projects (`useJUnit()` with only `junit:junit`) work with `engines = setOf("junit-vintage")`: MutKt supplies the vintage engine when the project has none.
- A documentation site with guides and the API reference: <https://rodrigotimoteo.github.io/mutkt/>.

### Fixed

- Tests that load project classes by name (`Class.forName`, Spring classpath scanning) or keep them in statics no longer see another mutant's class: each mutant run uses a fresh class loader in the test JVM.
- Robolectric tests no longer see a stale class from an earlier mutant.
- Kotest projects: Kotest's classpath scanning is turned off in the test JVMs, so its own jars no longer break mutant runs.
- Libraries that read a class's source location (strikt's `filepeek`, for instance) find the project's real output directory.
- A test JVM that stalls or runs out of memory after earlier runs is replaced and the mutant is retried once on a fresh JVM. After three stalls in a row the task stops with the cause, instead of reporting every remaining mutant as TIMEOUT.
- Test JVMs exit when the Gradle process goes away, and processes started by tests are killed with them.
- Each test JVM has its own temp directory, deleted when it ends, so files that tests leak (Robolectric, MockK) no longer fill the disk.
- A failing baseline names its cause.

## [0.5.0-rc.1] - 2026-11-27

The release candidate of 0.5.0 above, published to Maven Central and the Gradle Plugin Portal for a check on a real Android project.

## [0.4.0] - 2026-11-26

MutKt 0.4.0 is a full rebuild: it mutates the compiled `main` bytecode of a Kotlin/JVM or Java project and runs your existing JUnit tests against each mutant, with no test changes. It needs JDK 17 or 21, Gradle 8.10 or a later 8.x, and tests on the JUnit Platform (Jupiter by default, JUnit 4 through the vintage engine). The plugin id is `io.github.rodrigotimoteo.mutkt`, the Maven group `io.github.rodrigotimoteo`, and this is the first version on the Gradle Plugin Portal.

```kotlin
plugins {
    id("io.github.rodrigotimoteo.mutkt") version "0.4.0"
}
```

Then run `./gradlew mutkt`.

### Highlights

- **Operators.** Six run by default: `negate-conditionals`, `arithmetic`, `conditionals-boundary`, `null-returns`, `return-vals`, `empty-returns`. Ten more are opt-in: `constructor-calls`, `increments`, `true-returns`, `false-returns`, `void-method-calls`, `non-void-method-calls`, and the Kotlin-specific `sealed-when`, `null-safety`, `data-class-copy` and `coroutine`. See [docs/operators.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/operators.md).
- **Kotlin-aware filters.** No mutants in compiler-generated code: inlined function bodies, user-defined inline functions, the hidden calls behind `when` on strings and enums, and generated data class members. A `finally` block that the compiler copies to every exit is one mutant, not one per copy.
- **Forked test JVMs.** Mutants run in a pool of child JVMs set up like the `test` task (JVM arguments, system properties, Java launcher, classpath). Mocking agents are forwarded; coverage agents (JaCoCo, Kover) are not.
- **Baseline run.** The tests run once on the original classes first. A red suite fails the task before any mutant is scored, so an unrelated failure never counts as a kill.
- **Per-mutant deadlines.** Each mutant gets 4 times the baseline time plus 4 s, capped by `timeoutMs` (60 s by default). A hung mutant is killed and reported as TIMEOUT. The run warns when the cap cuts the deadline and suggests a value.
- **Statuses and score.** KILLED, SURVIVED, TIMEOUT, NO_COVERAGE and ERROR. Score = (KILLED + TIMEOUT) / (all mutants − ERROR). A mutant that exits its test JVM after the tests started counts as KILLED.
- **Reports** in `build/reports/mutkt/`: a console summary with a table per class and each survivor's source line, `mutkt.txt`, `mutation-report.json` (Stryker schema 2) and `mutation-report.html` (one offline page).
- **DSL.** `mutkt { }` with `targetClasses`, `excludedClasses` and `excludedMethods` (globs), `operators`, `threads`, `timeoutMs`, `maxMutantsPerClass`, `failBelowScore`, `engines`, `includeTags`, `excludeTags` and `reports.console`. See [docs/dsl.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/dsl.md).
- **Suppression.** `@SuppressMutations(operators = [...], reason = "...")` from `mutkt-annotations` (`compileOnly` is enough) skips mutants in a class or function and the lambdas and classes inside it.
- **Gradle.** The `mutkt` task is up to date until its inputs change and supports the configuration cache. It is not part of `check`; opt in with `tasks.check { dependsOn("mutkt") }`.

### Breaking changes from 0.3.x

0.4.0 is a rebuild, not an upgrade. The full list is in [docs/migration.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/migration.md).

- Plugin id `io.github.rodrigotimoteo.mutation-kotlin` is now `io.github.rodrigotimoteo.mutkt`; the extension `mutationTest { }` is `mutkt { }` and the task `mutationTest` is `mutkt`. There is no alias for the old id.
- Artifacts are the `mutkt-*` modules (same group `io.github.rodrigotimoteo`), the package is `com.github.rodrigotimoteo.mutkt`, and reports moved to `build/reports/mutkt`.
- Renamed options: `enabledOperators` to `operators` (kebab-case ids), `maxParallelMutants` to `threads`, `maxMutationsPerClass` to `maxMutantsPerClass`, and `failOnSurvived` and the score-threshold options to `failBelowScore`.
- Class filters are globs on dotted names; the regex and package options are gone, and so are the default exclusions of generated code. `excludedMethods` is empty by default.
- Removed options include `testClasses`, `classpath`, `coverageExecFile`, `outputDir`, `reportFormats`, the test pattern options, the cache, subsumption and weak-mutation switches, and the Android options.
- `@MutKtTest`, the JUnit extension and the `mutation-test-runner` module are gone. `@SuppressMutations` moved to `com.github.rodrigotimoteo.mutkt.annotations` and uses the new operator ids.
- `timeoutMs` defaults to 60 s and caps a deadline derived from the baseline. Only `junit-jupiter` runs by default; add `junit-vintage` to `engines` for JUnit 4.
- The score is now decimal and leaves out ERROR mutants, so re-baseline `failBelowScore`. The CSV, XML and graph reports are gone.

### Known limitations

- Libraries that load project classes by name through their own class loader do not see them in the test JVMs. MockK's `mockkStatic("com.example.Prices")` fails with `ClassNotFoundException`; use `mockkStatic(Prices::class)`.
- Class files read as resources in the test JVMs come back as `mutkt-class:` URLs, so libraries that need `file:` or `jar:` URIs for them may fail.
- Another project's classes on the test classpath (its test fixtures, for instance) still call the unmutated main classes, so mutants reached only through them survive.
- A class whose stack frames need a type missing from the classpaths and the Gradle JDK is skipped with a warning. Run Gradle on the same JDK as the tests.
- Kotlin/JVM and Java only. Android support is planned for 0.5.0; Kotlin Multiplatform comes later.

## [0.4.0-rc.1] - 2026-11-26

The release candidate of 0.4.0 above, published to Maven Central only (not to the Gradle Plugin Portal).
