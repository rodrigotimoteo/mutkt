# DSL reference

```kotlin
plugins { id("io.github.rodrigotimoteo.mutkt") }
mutkt { targetClasses.add("com.example.**") }
```

```groovy
plugins { id 'io.github.rodrigotimoteo.mutkt' }
mutkt { targetClasses.add 'com.example.**' }
```

Every `mutkt { }` setting and what the task does with it. Requires the Java, Kotlin JVM, Kotlin Multiplatform or Android plugin. A test fails when the table below drifts from the extension.

On this page: [Settings](#settings), [Class selection](#class-globs), [Test selection](#engines), [Timeouts](#timeouts), [Running](#running), [Changed classes only](#changed-classes-only), [Replaying mutants](#replaying-mutants), [Result history](#result-history), [Survivor baseline](#survivor-baseline), [SARIF](#sarif-and-github-annotations), [Markdown](#markdown-for-pull-request-comments).

## Settings

**Since 0.7.0** (not in 0.6.1): `kotlinOperators`, `logFunctions`, `samplePercent`, `timeBudgetMinutes`, `since`, `target`, the `-Pmutkt.mutants` property, `mutation-report.md` and the progress lines. Two defaults changed: unset `engines` was `junit-jupiter` and unset `variant` was `debug` ([migration](migration.md#upgrading-from-061-to-070)).

| Property | Type | Default | Meaning |
|---|---|---|---|
| `targetClasses` | List<String> | empty (all) | Class globs to mutate (see [Class globs](#class-globs)); a glob that matches no class of the module is named in a warning |
| `excludedClasses` | List<String> | `<generated>` (Android: also the generated-class globs below) | Class globs never mutated; `<generated>` skips classes compiled from generated sources (see [Generated sources](#generated-sources)) |
| `excludedMethods` | List<String> | empty | `method` or `pkg.Class#method` entries to skip |
| `operators` | Set<String> | empty (default operators) | Operator ids to enable, from [operators.md](operators.md); empty runs the eight default-on operators, a non-empty set runs exactly those ids (list every id to run all); an unknown id fails the run and lists the valid ones |
| `kotlinOperators` | Set<String> (read-only) | the 8 defaults plus `sealed-when`, `null-safety`, `data-class-copy`, `when-switch` and `stdlib-swap` | The [Kotlin preset](operators.md#kotlin-preset), added to the defaults with `operators.addAll(kotlinOperators)` (a non-empty `operators` runs exactly its ids, so the preset holds the defaults too) |
| `logFunctions` | Set<String> | empty (the default loggers only) | Loggers whose calls only log, added to the defaults: slf4j `Logger`, `android.util.Log`, Timber, kotlin-logging `KLogger` and `java.util.logging.Logger`. An entry is `pkg.Class` (every method) or `pkg.Class#method`, a nested class written with `$`; a project helper is its facade class and function, `com.example.LogKt#debug`. Sites that only serve logging are skipped (see [Log-only code](operators.md#log-only-code)), and the summary counts them. A default cannot be removed |
| `threads` | Int | unset (available processors, resolved at run time) | Parallel test runs; more than the cores can cause false TIMEOUTs, since deadlines scale from a baseline run alone. Set `1` when tests share a fixed file path, port or database, which concurrent runs would clobber (see the [FAQ](faq.md#what-about-flaky-tests)) |
| `timeoutMs` | Long | 60000 | Upper bound of the per-mutant deadline in milliseconds, also of the rerun that confirms a TIMEOUT. Unset, 60000 is only a floor; set, even to 60000, it is a hard bound (see [Timeouts](#timeouts)) |
| `maxMutantsPerClass` | Int | unset (unlimited) | Cap on mutants per class, keeping the first of each class in discovery order (omissions are shown in the summary, see [Score line](#score-line)) |
| `samplePercent` | Int | unset (all mutants) | Share of the mutants to run in percent (1..100), a fixed pseudo-random subset (see [Sampling and time budget](#sampling-and-time-budget)) |
| `timeBudgetMinutes` | Int | unset (no limit) | Minutes after the first mutant starts when no new mutant is started; the rest are reported as not evaluated (see [Sampling and time budget](#sampling-and-time-budget)) |
| `failBelowScore` | Int | unset (no gate) | Minimum score in percent (0..100); the build fails below it (see [Score gate](#score-gate)) |
| `failOnNewSurvivors` | Boolean | false | Fail the build on survivors that the committed `mutkt-baseline.json` does not accept (see [Survivor baseline](#survivor-baseline)) |
| `engines` | Set<String> | every engine the test runtime classpath registers, except `junit-platform-suite` | JUnit Platform engine ids to run (`junit-jupiter`, `junit-vintage`, `kotest`...; see [Engines](#engines)) |
| `includeTags` | Set<String> | empty | Only run tests matching one of these JUnit tag expressions (`fast`, `a & b`), narrowed by the Test task's `includeTags` (see [Test selection](#engines)) |
| `excludeTags` | Set<String> | empty | Skip tests matching one of these JUnit tag expressions (`slow`, `!fast`), added to the Test task's `excludeTags` (see [Test selection](#engines)) |
| `includeTests` | List<String> | empty (all) | Test class globs to run, as in `targetClasses` (see [Test classes](#test-classes)); they narrow what the `test` task's `filter` selects |
| `excludeTests` | List<String> | empty | Test class globs never run; they win over `includeTests` |
| `historyFile` | RegularFile | `build/mutkt/history.json` | Where results are kept between runs; a mutant whose code, covering tests and reached classes did not change keeps its result without running (see [Result history](#result-history)) |
| `since` | String | unset (all classes); `-Pmutkt.since=<ref>` when that property is set | A git ref (`origin/master`): only what changed since it, uncommitted changes included, is mutated; `sinceScope` says whether that is the changed lines or the whole changed classes (see [Changed classes only](#changed-classes-only)) |
| `sinceScope` | String | `lines` | With `since`: `lines` mutates only the mutants on added or modified lines, `classes` every mutant of a class whose source file changed. **Since 0.8.0 `since` runs `lines` by default**; set `classes` for the earlier behavior. Setting it without `since` fails |
| `sinceMode` | String | `changes` | With `since`: `changes` selects what the changed sources hold (`sinceScope` says how), `tests` the mutants the changed test classes cover, `both` either. **Since 0.8.0.** `tests` and `both` probe every mutant and run the baseline first ([Changed tests](#changed-tests)). Setting it without `since` fails |
| `testTask` | String | `test` (Android: the `variant`'s unit-test task, `testDebugUnitTest`; Kotlin Multiplatform: the `target`'s, `jvmTest`) | The Test task of this project whose JVM arguments, system properties, working directory, Java launcher, classpath, test classes, test `filter` and `include`/`exclude` patterns the mutants' test runs use (see [Test task](#test-task)); a name that is not a Test task of the project fails the build with the names of those that are |
| `variant` | String | the only variant of the `debug` build type (`debug` without flavors) | Android only: the variant whose classes are mutated and whose unit tests run against the mutants (`freeDebug` in a flavored build). Unset in a build with several debug variants, or naming a variant that does not exist or has no unit tests, it fails the build with the variants that have unit tests and the `mutkt { variant = "..." }` line to set. A variant picked this way is named in the console (`MutKt tests variant freeDebug, the only debug variant`). AGP 9 gives unit tests to the tested build type only, so `release` needs `android.onlyEnableUnitTestForTheTestedBuildType=false` in `gradle.properties` |
| `target` | String | the only JVM target | Kotlin Multiplatform only: the JVM target whose main classes are mutated and whose `<target>Test` task runs against the mutants ([kmp.md](kmp.md)); a build with several JVM targets and no `target`, a name that is not a JVM target, or no JVM target at all fails with the names of the targets |

`reports { }`:

| Property | Type | Default | Meaning |
|---|---|---|---|
| `console` | Boolean | true | Print the summary to the build log |

## Class selection

### Class globs

`targetClasses` and `excludedClasses` match fully qualified class names.

| Matches | Glob |
|---|---|
| Within one package segment | `*` |
| Also crosses dots | `**` |
| One character other than a dot | `?` |

So `com.example.*` matches `com.example.Foo` but not `com.example.data.Repo`, and `com.example.**` matches both. Nested classes are named with `$` (`com.example.Foo$Bar`), which `*` matches.

The check runs per module and only warns, so a convention plugin can set the same `targetClasses` on every module.

- When `targetClasses` is set and none of its globs matches a class of the module, the build log warns `targetClasses matched no class:` and names each glob with `matched 0 classes`, the packages nearest to it and the `*`/`**` difference; the run then has `Mutants: 0`. When the globs match classes but none produces a mutant (generated classes, excluded or suppressed code, no mutable code), the log warns `targetClasses matched N classes, but none produced a mutant` and the report lists them as unmutated. Under [`since`](#changed-classes-only), N still counts every matched class and the warning says how many of them changed: `..., but none of the 2 changed since origin/master produced a mutant`.
- When only some globs match nothing, the warning names those globs.
- A glob that matches only classes `excludedClasses` removes (including the classes `<generated>` skips) raises no warning and still gives `Mutants: 0`.

### Generated sources

`excludedClasses` starts with `<generated>`, which matches no class name. It skips each class that meets both conditions:

- its compiled `SourceFile`, read under its package directory, is a file under the module's `build/generated` (where KSP, kapt, Java annotation processors, AGP and the protobuf plugin write, so Room's `_Impl` classes and Moshi's `JsonAdapter`s) or `build/generated-src` (the antlr and jooq plugins, so an ANTLR parser and lexer);
- no file of that name exists anywhere in the main source directories (when in doubt, the class is mutated).

It also skips a Kotlin class whose `SourceFile` names no file of the main or generated sources at all, such as the classes the Koin compiler plugin generates under the name of the class (`comExampleDiNetworkModuleModule.kt`): they have no source to show, and a report would list a file that does not exist. This needs at least one source file in the main directories. This second rule applies to Kotlin files (`.kt`) only, because Java sources may live in directories the module does not list; the task warns with the number of classes it skips this way and the names of the first ten, so that code from an unlisted source folder is not left out unnoticed.

Nested and anonymous classes go with their file. A class compiled without the attribute is never skipped this way. With `--info` the task logs how many classes it skipped.

`excludedClasses.add(...)` keeps the entry; `excludedClasses = [...]` (or `set`) without `<generated>` mutates those classes again.

### Android generated classes

With an Android plugin, `excludedClasses` starts with these globs, so classes the Android build generates are not mutated:

| Generated by | Globs |
|---|---|
| Resources and build config | `**.R`, `**.R$*`, `**.BR`, `**.BuildConfig` |
| Hilt | `**.Hilt_*`, `**.*_HiltModules*`, `**.*_HiltComponents*` |
| Dagger | `**.*_*Factory`, `**.*_*Factory$*`, `**.*_MembersInjector`, `**.Dagger*Component`, `**.Dagger*Component$*`, `**.*Factory_Impl` |
| View and data binding | `**.databinding.*Binding`, `**.databinding.*Binding*Impl`, `**.databinding.*Binding*Impl$*`, `**.DataBinderMapperImpl`, `**.generated.callback.*` |
| Compose | `**.ComposableSingletons$*`, `**.LiveLiterals$*` |

- `excludedClasses.add(...)` keeps them and adds yours; `excludedClasses = [...]` (or `set`) replaces them, and `excludedClasses = []` mutates everything.
- The globs go by name, not by annotation, so a user class that fits one is skipped too. The inexact ones: `**.R`, `**.BR` and `**.BuildConfig` match any class with that simple name; `**.*_*Factory` matches any class with an underscore that ends in `Factory` (`Api_V2Factory`); `**.databinding.*Binding*Impl` matches such a class in any `databinding` package.
- Apply the plugins in a `plugins { }` block: the globs are added when the Android plugin applies, so with legacy `apply plugin:` lines ordered MutKt, a `mutkt { excludedClasses = [...] }` block, then Android, they are appended to your value instead of being replaced by it.

## Test selection

Tags, test class globs and engines apply to every test run, so a mutant whose only killing tests are excluded survives, and one with no test left to run reports no coverage.

**The Test task's tags.** `includeTags` and `excludeTags` of `useJUnitPlatform { }` on the `test` task (`testTask`) are read and combined with the ones above, so the mutants run the tests the Test task runs. `excludeTags` are united. `includeTags` are narrowed: with include tags on both sides a test must match one expression of each, so `fast` in the Test task and `unit` in `mutkt` select the tests tagged both. A Test task on JUnit 4 (`useJUnit()`) has none.

### Engines

`engines` names the JUnit Platform engines the child JVMs run. Unset, it is every engine the test runtime classpath registers (`META-INF/services/org.junit.platform.engine.TestEngine`) that MutKt has an id for: `junit-jupiter`, `junit-vintage`, `kotest`, `spek2`, `spock`, `jqwik`, `cucumber`. The suite engine (`junit-platform-suite`) is not selected on its own, since it runs the classes the other engines already found: name it to run suites. An engine MutKt has no id for is not selected either, so set `engines` when it is the only one.

- **The Test task's engines.** `includeEngines` and `excludeEngines` of `useJUnitPlatform { }` are not read, so an engine the `test` task leaves out still runs against the mutants (and in the baseline, where its failures fail the task). Set `engines` to the ones to run instead: `mutkt { engines = setOf("junit-jupiter") }`.
- **No engine.** Unset on a classpath that registers none, the task fails before the baseline: with `junit-jupiter-api` it names the artifact to add (`testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine")`, at the version of the API); with JUnit 4 only, an Android build selects `junit-vintage`, which MutKt supplies, and any other build fails pointing to `engines = setOf("junit-vintage")`.
- **Specs no engine runs.** A test class that only an engine outside the selection discovers (a Kotest, Spek or Spock spec, or a JUnit 4 test under Jupiter alone) is named in one warning, `MutKt runs no test of 2 kotest classes (...) because engines selects junit-jupiter`, since its mutants would score NO_COVERAGE. The warning gives the `engines = setOf(...)` line that runs them. Classes that `includeTests`, `excludeTests` or the Test task's patterns leave out are not named. With `engines` unset, Jupiter tests on a classpath that has `junit-jupiter-api` and another engine but no Jupiter engine raise a warning that names `junit-jupiter-engine`.

- **JUnit 4.** With `junit-vintage` selected (set, or by default on Android as above), a test runtime classpath without any vintage engine or JUnit Platform launcher (a `useJUnit()` build) gets MutKt's own vintage engine, so JUnit 4 tests need only `junit:junit`. The project's engine wins when it has one, and a project with its own launcher but no vintage engine fails the task with the dependency to add. When `junit-vintage` is the only engine, a class with no JUnit 4 test whose methods cannot be listed (a Robolectric shadow that names a hidden framework type) is not selected, as the `test` task would not load it; `--info` names the classes left out.
- **Explicit engines.** Every id set must be registered by an engine on the test runtime classpath (`META-INF/services/org.junit.platform.engine.TestEngine`). Otherwise the task fails before the baseline with `engines contains junit-jupiter, but the test runtime classpath registers only junit-vintage: remove it or add the engine` (`registers no JUnit Platform engine` when it has none). When the classpath has JUnit 4 and no vintage engine, the message suggests replacing the engine with `junit-vintage`, which MutKt supplies. The check is skipped when the classpath registers an engine MutKt has no id for, since that engine's id is unknown.
- **No test found.** Engines that find no test fail the task too, naming the engines the test runtime classpath registers (see [Baseline](#baseline)).

### Test classes

`includeTests` and `excludeTests` pick the test classes that run against the mutants, with the globs of `targetClasses` (see [Class globs](#class-globs)) matched against each test class's binary name:

```kotlin
mutkt {
    // screenshot tests that only pass in their container
    excludeTests.add("**.*ScreenshotTest")
    // or run only one package tree
    includeTests.add("com.example.domain.**")
}
```

- An empty `includeTests` runs every class and `excludeTests` always wins.
- A static nested class has its own binary name (`com.example.FooTest$Inner`), so `**.FooTest*` covers it too. An inner (`@Nested`) class follows its enclosing class: it runs exactly when that class runs, whatever the globs say of its own name.
- A class left out still loads for the tests that use it; only its own tests do not run.
- The baseline runs the same selection, so a failing test class left out does not fail the task.
- When the globs leave any test class out, the summary names how many: `Test classes excluded by includeTests/excludeTests: 1`. It counts classes that declare or inherit a JUnit test method (`@Test`, `@ParameterizedTest` and the like, or JUnit 4's `@Test`), not inner classes; Kotest and Spek specs are filtered the same way but not counted. It covers `includeTests` and `excludeTests` only.

#### The Test task's filter

The `test` task's `filter { }` applies first, so tests it leaves out (a class that cannot run outside a device or container, say) do not run against the mutants or fail the baseline. `includeTests` and `excludeTests` then narrow that selection further.

- **Patterns.** `includeTestsMatching` and `excludeTestsMatching` (also set as `includePatterns` and `excludePatterns`) keep Gradle's meaning: a pattern matches a test class's binary name or `Class.method`, `*` matches any characters, dots included, and a pattern that starts with an upper-case letter matches the class name without its package (`excludeTestsMatching("ScreenshotTest")`).
- **Class or method.** A pattern that names a class picks which test classes run; one that names a method (`*CalcTest.unrelated`) keeps or leaves out single tests when JUnit discovers them, in every engine. A test without a method source (a Kotest or Spek test, for instance) is matched by its class only.
- **Nested classes.** The tests of an inner (`@Nested`) class also follow the patterns of its enclosing classes, with or without the method name (`OuterTest.adds` selects `OuterTest$Inner.adds`). Since such a class runs only through its enclosing class, excluding the enclosing class also excludes its `@Nested` tests, which is stricter than Gradle.
- **No match.** When the include patterns can match no test class, the task fails as the `test` task would, `No test class matches the include patterns [...] of the Test task's filter`, unless `filter.failOnNoMatchingTests = false`. Patterns that match a class but none of its methods are not detected and leave those mutants without coverage.

#### Class-file patterns and ignored options

- The task's `include` and `exclude` class-file patterns (`exclude '**/*IntegrationTest*'`) apply too, matched as Gradle matches them against each class file's path in the test classes directories. A class they leave out does not run, though it still loads for the tests that use it, and its include patterns (`includeTestsMatching`) cannot match it.
- The task's command-line `--tests` option, `forkEvery` and `maxParallelForks` are not read (`threads` sets the parallel runs).
- Tests that run their code in another JVM (a TestKit build, a spawned process) reach no mutant; see the [FAQ](faq.md#why-are-testkit-and-spawned-jvm-tests-not-counted).

### Test task

The mutants' test runs copy the JVM arguments (including `maxHeapSize` and `minHeapSize`, and Gradle's default `-Xmx512m` when the task sets no heap), system properties, working directory, Java launcher, classpath and test classes of one Test task of the project: `test` by default, the `variant`'s unit-test task on Android.

A build whose `test` task does not run the tests itself, for instance one that only depends on one Test task per database, each setting system properties and adding a JDBC driver to its classpath, fails the baseline when MutKt reads `test`. Name the task that runs them:

```kotlin
val testH2 by tasks.registering(Test::class) {
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath + configurations["h2Driver"]
    systemProperty("db.url", "jdbc:h2:mem:test")
}
tasks.test { dependsOn(testH2) }
mutkt { testTask = "testH2" }
```

- MutKt reads the task's settings without running it, and one Test task per run.
- `mutkt` does run the tasks that Test task depends on, through `dependsOn` or as producers of its inputs (a task that generates a file the tests read, a publication to a local repository the tests use), except the Test tasks it depends on directly, so the tests of `test` and of such sibling tasks do not run.
- The test classes are the task's `testClassesDirs`. Other source sets on its classpath load as support classes (see [Running](#running)), so when that classpath holds `sourceSets.test.output` (an integration-test task that reuses the unit tests' helpers), the `test` source set's classes are support classes, not tests.
- On Android, a `testTask` that is another variant's unit-test task (`testDebugUnitTest` with `variant = "release"`) fails the build with both fixes: set `variant` to that variant or `testTask` to its own.
- The task must belong to the same project. A name that is missing or not a Test task fails the build with `MutKt cannot find testTask 'testH3' in project ':app'; its Test tasks: test, testH2` (or `MutKt testTask 'lint' in project ':app' is not a Test task; its Test tasks: ...`).

## Timeouts

`timeoutMs` bounds the per-mutant deadline and the rerun that confirms a TIMEOUT. It counts as set when you assign it, even to 60000.

| Setting | Bound | Baseline deadline |
|---|---|---|
| Unset | 60000 is a floor, raised to fit the tests up to 10 minutes | 30 minutes |
| Set | A hard bound | 5 × `timeoutMs` |

### Per-mutant deadline

The baseline sets each mutant's deadline: 4 times the sum of how long its tests ran (plus, for a class that runs only some methods, its time outside them) and the longest test class's time, plus 4 s, at most `timeoutMs`. The longest class is an allowance for class loading and shared set-up, such as a Spring context, that each run pays again. A mutant that runs every test class gets 4 times the whole suite's time plus 4 s. The factor covers mutants running `threads` at a time while the baseline runs alone, so an endless loop in a fast suite is cut within seconds.

### When the deadline is capped

When `timeoutMs` cuts that deadline (tests that take more than about a quarter of it), slow kills and survivors can end in TIMEOUT, which counts as detected. The task logs a warning as soon as the baseline ends and adds it under the score line:

```text
Per-mutant deadline capped at timeoutMs (60.0s); the tests took 20.0s, so slow mutants may end in TIMEOUT: set timeoutMs to at least 84000
```

With `timeoutMs` unset the warning reads `Per-mutant deadline capped at 600.0s, the most a default timeoutMs allows`. The JSON report names the same values as `config.deadlineCappedAtMs`, `config.baselineMs` and `config.suggestedTimeoutMs` (rounded up to whole seconds).

### Tests longer than the bound

A mutant whose selected tests take the bound or longer on the original classes is not run but reported ERROR (`deadline capped below the tests' baseline time`), since it would time out whatever the mutation does. Only the covering tests' own time and their set-up count; the warm-up that widens the deadline for class loading does not, so a long test class no mutant uses cannot cap the others. When that holds for every mutant that could run (every one a test reached; NO_COVERAGE mutants are left out of the check), the task fails after writing the report:

```text
timeoutMs (60.0s) is shorter than the tests (about 70.0s), so no mutant ran: set timeoutMs to at least 284000, see the report
```

When every mutant that ran ends in ERROR for another reason (mutants the JVM refuses to load, for instance) the task fails after writing the report with `All N mutants ended in ERROR: none loaded or ran, see the report`; N counts the mutants a test reached, so mutants no test reached (NO_COVERAGE) do not keep the build green.

### TIMEOUT confirmation

A TIMEOUT holds only when a rerun in a new test JVM, with twice the deadline and at most the bound (`timeoutMs`, or the up to 10 minutes an unset one grew to), times out too (see the [FAQ](faq.md#why-does-timeout-count-as-detected)). The mutant's `statusReason` gives both deadlines and where the first came from:

- `Timed out twice, after 12.4 s (4 x 2.4 s of covering tests, set-up and warm-up + 4 s) and after 24.8 s on a rerun` (`of the whole suite` instead of `of covering tests, set-up and warm-up` for a mutant that ran every test class)
- `Timed out twice, after 60.0 s (capped at timeoutMs = 60 s, configured) and after 60.0 s on a rerun` (`capped at 600 s, the most a default timeoutMs allows` instead of `capped at timeoutMs = 60 s, configured` when `timeoutMs` is unset)
- A TIMEOUT reused from history reads `Reused: timed out twice, after …` with the deadlines its tests get in the current run.

## Running

Below, the `test` task means the Test task `testTask` names (see [Test task](#test-task)). On Android, read `main` as the `variant`'s classes and `test` as `testTask`, by default the variant's unit-test task (`testDebugUnitTest`); see [ANDROID.md](ANDROID.md).

`./gradlew mutkt` (group `verification`) mutates the `main` classes and runs the `test` classes against each mutant in child JVMs. It is not part of `check`. To opt in:

```kotlin
tasks.check { dependsOn("mutkt") }
```

### Child JVMs

- **Copied from the `test` task:** JVM arguments, system properties, environment variables, working directory and Java launcher. `forkEvery` and `maxParallelForks` are not copied (see the [FAQ](faq.md#why-do-tests-pass-with-the-test-task-but-fail-in-mutkt)).
- **Java 17 or newer.** The child JVMs load MutKt's own Java 17 classes. On an older launcher (a JDK 8 or 11 toolchain) the task fails before any work with `MutKt runs the tests on the test task's Java launcher, which is Java 11 (<vendor> <version>), but needs Java 17 or newer: set the test task's javaLauncher to a Java 17 or newer toolchain`; the main code can still target an older Java.
- **Classpath.** The child JVMs use the `test` task's own classpath, in its order, so entries added only to that task (a resource directory, for instance) are seen by the mutants' test runs and a change to them reruns the task.
- **Support classes.** Classes of the project's other source sets on that classpath, as class directories or as their jar (`java-test-fixtures` fixtures, a shared test source set), load next to the main classes in the child JVMs, so a test that goes through them runs against the mutant. Only the main classes are mutated, and a class name defined both in main and in such a source set fails the task.
- **Other projects.** Another project's classes on that classpath (its test fixtures, for instance) load in the same class loader as the mutants, so a test that reaches the main classes only through them also runs against the mutant.
- **Staging directory.** The test JVMs' staging directory (`/tmp/mutkt-<pid>-…`: the startup file and each child's `java.io.tmpdir`, kept short so that a unix socket created there still fits the operating system's path limit) is deleted when the build's JVM shuts down, not only when the run ends. A killed daemon runs no hook, so the next run deletes the directories of daemons that are gone; each daemon locks a file in its directory, so one that another container still uses is left alone. Directories of earlier versions (`/tmp/mutkt-fork<digits>`) can be deleted by hand.
- **Test classes in two directories.** A test class that exists in two class directories with identical bytes (gradle-intellij-plugin's `instrumentTestCode` beside `classes/kotlin/test`) is staged once; copies that differ fail the run with `Class … is in both`.
- **URL protocols.** A protocol registered through `java.protocol.handler.pkgs` (jimfs's `jimfs:` URLs) works: its `<package>.<protocol>.Handler` is found in the project's classes. A test JVM that served one is not reused, so each run sees its own. An NIO file system provider the project's classpath declares (jimfs, for `Path.of(URI)`) is found the same way.
- **Coverage agents.** Coverage agents among the `test` task's `-javaagent` arguments (a jar name containing `jacoco`, `kover` or `intellij-coverage`) are not forwarded, so coverage never records mutant runs; other agents, such as a mocking library's, are.
- **Standard streams.** `System.out` and `System.err` are subclasses of `PrintStream` in the default charset, as under Gradle's test task, so a library that treats `java.io.PrintStream` itself differently (a Rhino class shutter that hides it from scripts) behaves as there.
- **Diagnostics.** With `--info` the task logs the first test JVM's launch, `MutKt test JVM: <java>` followed by its working directory, the names (not the values) of the environment variables the task sets or changes, JVM arguments (system properties by name only, `-Dkey=…`) and classpath entries one per line, to compare with the `test` task's.

The task is up to date until the classes, that classpath, the sources or these settings change, and it supports the configuration cache. An up-to-date run prints no summary.

### Baseline

Before any mutant is scored, a nonempty run executes the selected tests once against the original classes in the same child JVM environment (deadline in [Timeouts](#timeouts); while it runs the task logs `MutKt baseline: tests still running after 3 min` each minute). A run with no mutants skips this step.

**When the tests fail.** If a test or container fails there, or the run cannot start or times out, the task fails with `The tests fail on the original classes, so no mutant was scored: the first failure is <test>: <cause>` (or why the run could not finish).

- The baseline does not stop at a failing test class. When several fail, the message reads `N test classes fail, each with its first failure:` and lists them one per line as `<test>: <cause>`, at most 20, then `... and M more`. A baseline that times out lists the classes that failed before it the same way.
- The first failure of each failing test class, all of them, with its stack trace (at most 40 frames per exception, with its `Caused by` chain and suppressed exceptions), goes to `build/reports/mutkt/baseline-failures.txt`, and the message ends with `Stack traces: <path>`.
- The task leaves no report and applies no threshold, so an unrelated red test cannot count as a kill.
- A failure excluded by `excludeTags`, `includeTests`/`excludeTests` or `engines` does not count.

**Module without test classes.** A module without test classes is not analysed, as the `test` task skips it, so the plugin can be applied to every subproject. The task logs `No test classes, nothing to analyse`, discovers no mutant, starts no test JVM, writes no report (it still deletes the earlier run's), applies no threshold and leaves the result history as it is; `mutktUpdateBaseline` leaves `mutkt-baseline.json` as it is.

**No test ran.** When test classes exist but the baseline runs none of their tests, the task fails, since every mutant would be NO_COVERAGE. The message is `No test ran in the baseline, so no mutant was scored: ` then the cause:

- `the test class globs leave out every test class (3 compiled; includeTests = [com.other.**])` when `includeTests` and `excludeTests` leave none;
- `the Test task's include and exclude patterns leave out every test class (3 compiled; excludes = [**/*Test.class])` when the Test task's class-file `include` and `exclude` patterns leave none of the rest;
- `the Test task's filter leaves out every test class (3 compiled; includeTestsMatching = [com.other.*])` when its `filter` leaves none of the rest;
- else `the engines setting runs junit-jupiter, which found no test; the test runtime classpath registers the JUnit Platform engines junit-jupiter, kotest: set engines to the ids of the engines your tests use` (the engines listed in `META-INF/services/org.junit.platform.engine.TestEngine`, by id for Jupiter, vintage, suite, Kotest, Spek, jqwik, Spock and Cucumber, else by class name);
- followed by `includeTags` and `excludeTags` when they are set, since they too can leave out every test.

### Coverage and test selection per mutant

The baseline runs on classes instrumented to record which test classes, and which Jupiter test methods, reach each mutant. A mutant then runs only those tests, in baseline order, and one that none reaches is NO_COVERAGE without a run (the FAQ lists the mutants that run every test class instead, see [Which tests run against a mutant?](faq.md#which-tests-run-against-a-mutant)).

- A class that reached the mutant outside its methods, in a `@BeforeAll` for instance, runs whole, and so does a class of another engine or one whose methods may depend on each other (see [ADR 0010](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0010-per-test-coverage.md)).
- If the instrumented classes fail the tests, the baseline runs again on the original classes, and only that run decides whether the task fails.
- When that run passes, the test classes that failed on the instrumented classes are left out of the run with a warning that lists them with their first stack frames. A mutant only they reached is ERROR (`reached only by test classes left out after failing in the baseline: <classes>`), and the others keep their coverage.
- When the failures name no test class or every test class failed, the warning is `The baseline on probed classes failed (<cause>); running every mutant against the whole suite`.

### JUnit Platform version

The child JVMs run the project's own JUnit Platform when its test runtime classpath has `junit-platform-launcher`, so a project on a newer Jupiter works. Gradle 8 injects the launcher into the `test` task only, so it is often absent from the classpath MutKt sees, and Gradle 9 does not inject it.

- When the test runtime classpath configuration (`testRuntimeClasspath`, or the Android variant's unit-test runtime classpath) has `org.junit.platform:junit-platform-engine` as a module (not as a plain file) and no launcher, `mutkt` resolves `org.junit.platform:junit-platform-launcher` at the engine's version from the project's repositories, without its dependencies.
- When it cannot (offline with an empty cache, or no repository has it), the child JVMs fall back to the launcher bundled with the plugin (1.10.2). The project's own `junit-platform-engine` and `junit-platform-commons` (and `opentest4j`, when newer) replace the bundled ones when the commons is newer and of the same major version, as Jupiter calls the commons of its own release. A commons from 1.12 on lacks `util.ClassFilter`, which the bundled vintage engine calls, so the bundled commons stays when `junit-vintage` is the only engine and runs on that engine. With another engine selected beside `junit-vintage`, a newer commons without that class and no vintage engine of the project's, the task fails before the baseline: add `testRuntimeOnly("org.junit.vintage:junit-vintage-engine")` at your JUnit Platform's version. That fixes Jupiter 5.11; Jupiter 5.12 and later, and JUnit 6, need `junit-platform-launcher` on the test runtime classpath. The build logs a warning ending in `add testRuntimeOnly("org.junit.platform:junit-platform-launcher:<version>") to the dependencies` (with the configuration cache, only on the run that stores it).
- A run that gets MutKt's own vintage engine (see [Engines](#engines)) resolves nothing and keeps the bundled Platform too.
- Declaring `testRuntimeOnly("org.junit.platform:junit-platform-launcher")` (it needs the JUnit BOM or an explicit version) skips the lookup.
- The project-on-another-version path is tested on Jupiter 5.11 / Platform 1.11 and on JUnit 6.1 by `./gradlew :mutkt-junit:platformCompatTest` (needs the network, so it is outside `check`; run by its own CI job).

### Reports

The summary is also written to `build/reports/mutkt/mutkt.txt`, next to:

| Format | File | Content |
|---|---|---|
| JSON | `mutation-report.json` | Stryker mutation-testing-elements schema 2, sources included |
| HTML | `mutation-report.html` | One offline page that embeds the viewer and the report; it carries a comment that points to the viewer's license and third-party notices, which ship in the `mutkt-report` jar |
| SARIF | `mutation-report.sarif` | See [SARIF](#sarif-and-github-annotations) |
| Markdown | `mutation-report.md` | See [Markdown](#markdown-for-pull-request-comments) |

The task writes all five (none for a module without test classes) and the directory is its declared output. It deletes the five files before it starts, so a run that fails before writing them (a red baseline) leaves no report from an earlier run.

#### JSON report

Status names, `config` fields, positions and file keys are in the [JSON schema](json-schema.md).

#### statusReason

The text per status is in the [JSON schema](json-schema.md#statusreason).

### Console summary

- It groups survivors by source file, the file with the most first, then one line per survivor: `line 42  negate-conditionals  ifeq -> ifne  covered by ParserTest` (at most three test classes named, or `the whole suite`). A file is named by the path the [JSON report](json-schema.md) keys it by (since 0.7.0), and the surviving copies of one site of a project inline function are one line under the function's file ([inline functions](operators.md#inline-functions-of-the-project)).
- It lists at most 10 files and 5 survivors per file, names how many more there are (`... and 3 more files (3 survivors), see the HTML report`; all are in the HTML report), then a one-line hint per operator of the listed survivors and `Next: add tests for` the three files with the most survivors.
- Mutants that ended in ERROR are listed after the survivors as `<mutant id>: <cause>` (the first line of the cause, at most 200 characters, for example a `VerifyError` or `exit code 7` of a child JVM that died before the tests started; one that dies after is KILLED by `JVM exit 7`, see the [FAQ](faq.md)), at most 10 of them followed by `... and N more`.
- Each survivor shows the source lines around it when its file is found under the main source directories by the compiled `SourceFile` name (so `Prices.kt` for `PricesKt`, an `@file:JvmName` facade or a class in a differently named file): at `<package directory>/<name>`, else the only file with that name in all source directories. Several same-named files outside the package directory, no file, or a class compiled without the attribute show only the location.

#### Score line

- When any mutant timed out, the score line names the kills and the timeouts it counts, `Score: 87.5% (13 killed, 1 timed out)`.
- When `maxMutantsPerClass` omits any, it reads `Score: 100.0% (1 evaluated, 2 omitted by the cap)`. Evaluated counts every mutant that ran, ERROR included, and omitted counts the mutants left after `excludedClasses` and `excludedMethods` that the cap skipped.
- When `samplePercent` drops any, it reads `8 mutants left out by sampling`, and a line `Sample: 20% of 1331 mutants` follows the score.
- Sites skipped as log-only ([Log-only code](operators.md#log-only-code)) are counted too, `12 log-only sites skipped, not scored`: they are removed before they become mutants, so the score already leaves them out and no separate adjusted score exists.
- All share one parenthesis: `Score: 66.7% (1 killed, 1 timed out; 3 evaluated, 2 omitted by the cap; 12 log-only sites skipped, not scored)`.
- When filters or skip rules left sites out, a line follows the score, `Skipped as noise: 16 SAM wrappers, 4 forwarders`: the sites of each rule, the largest first, only the rules with sites (log-only has its own note above). It explains a score that moved when a rule changed; see [Skipped-site counts](operators.md#skipped-site-counts).
- The score and `failBelowScore` use the evaluated mutants only.

### Progress

While the mutants run, the build log (`lifecycle` level, plain lines, no cursor control) gets a line about every 15 seconds or every 5% of the mutants, also while no mutant finishes (long runs, confirmations), and one at the end:

```text
MutKt: 340/1331 mutants (25%) | killed 250 survived 60 timeout 4 no coverage 20 | elapsed 4m12s, about 12m left
```

The forecast is the elapsed time per finished mutant times the mutants left; results reused from the [history](#result-history) finish at once and make it too short. `error N` follows `no coverage` once a mutant ended in ERROR. With `--info`, each class also logs one line when its last mutant finishes: `Parser 23 mutants, 91% (2 survived)` (the score as the report counts it, ERROR left out). `reports.console = false` does not silence these lines.

### Score gate

With `failBelowScore` set, the task fails when the score is lower, after writing the reports:

```text
Mutation score 62.50% is below the threshold of 80.00% (report: <path>)
```

- A score equal to the threshold passes, and a value outside 0..100 fails the build.
- A failed task is never up to date, so it fails again until the score or the setting changes.
- When no mutant is scorable (none generated, or all errored) there is no score: the build succeeds with a warning and `failBelowScore` is not applied.

### Sampling and time budget

On a module with thousands of mutants, `samplePercent` and `timeBudgetMinutes` give a partial answer in a bounded time:

```kotlin
mutkt {
    samplePercent = 20
    timeBudgetMinutes = 20
}
```

- **Sample.** `samplePercent` keeps that share of the mutants (rounded up) after `maxMutantsPerClass` applied, chosen by a hash of each mutant id: the same code gives the same sample, run after run, on every machine. A mutant that changes is a new id; the others keep their place. The summary says so: `Sample: 20% of 1331 mutants`, and the score line counts what was left out (`1065 mutants left out by sampling`). Mutants are drawn across the module, not per class, so a small class can have none of its mutants run. A class whose mutants were all sampled out is not listed as a class without mutants: it is left out of `files`, `config.sampledOutByFile` counts what sampling left out of its file, and the summary adds `Classes with every mutant sampled out: N`.
- **No sampled mutant reached.** The sample is drawn before coverage is known, so it can leave out every mutant a test reaches: all results are then NO_COVERAGE and the score 0%. The build warns and names the number left out; raise `samplePercent`.
- **Budget.** With `timeBudgetMinutes`, mutants start one class at a time in turn (classes by name, each in discovery order), so a partial run spreads over the module. The budget is counted from the first mutant, not the baseline. Once spent, no new mutant starts, and the runs in flight finish, each within its deadline. A mutant that would then need another run (a TIMEOUT rerun, a kill confirmation, the rerun of a [kill by a time limit](faq.md#what-about-flaky-tests)) is not evaluated, never counted as detected: `Time budget of 20 min spent: 640 of 1331 mutants evaluated`. The run can therefore pass the budget by about one mutant deadline, or one rerun already started (at most the [timeout bound](#timeouts) each, after up to a minute of test JVM preparation); leave that much room under a CI job's own time limit. The last [progress](#progress) line has the final counts and ends in `time budget spent`. Mutants that did not start are in no result: they are not NO_COVERAGE or SURVIVED and not in the score, and the JSON `config.notEvaluated` counts them. A budget not spent changes nothing.
- **History.** Neither setting is part of the history's fingerprint. A result keeps its key whatever the sample, and a mutant that did not run keeps its stored result, so a later run with a larger sample or a longer budget reuses what ran before ([Result history](#result-history)).
- **Gate.** The score and `failBelowScore` use the evaluated mutants only, so a sampled score is an estimate of the module's.
- **Failures.** A `samplePercent` outside 1 to 100 or a `timeBudgetMinutes` below 1 fails the build before any test runs.

### Changed classes only

`since` limits a run to what changed against a git ref, so a pull request job mutates what the pull request touches. By default (`sinceScope = "lines"`) that is the mutants on the lines the change added or modified; `sinceScope = "classes"` mutates every mutant of each class whose source file changed, which is what `since` did before 0.8.0:

```kotlin
mutkt { since = "origin/master" }
```

```kotlin
mutkt {
    since = "origin/master"
    sinceScope = "classes" // the whole class of each changed file
}
```

```bash
./gradlew mutkt -Pmutkt.since=origin/master
```

The DSL value wins over the property when both are set. `sinceScope` has no Gradle property.

- **What changed.** The files in `git diff --name-only <ref>...HEAD` (this branch's commits since its merge base with the ref), plus staged, modified and untracked files. Git runs in the project directory when the task executes, so the configuration cache holds no git state, and a task with `since` is never up to date.
- **Which lines (`lines`, the default).** After the classes are chosen as below, a mutant runs only when its line is an added or modified line of the new version of its file, taken from `git diff -U0` against the merge base of the ref and `HEAD`, so staged and unstaged edits count and a branch's commits count from where it left the ref. A file git sees as new or untracked has all its lines changed (an untracked file counts only the lines it has); a deleted line selects nothing (the lines around it are not changed); a pure rename or a binary file has no changed line, so its mutants do not run; a rename with edits counts its edited lines. A mutant with no line or source file (a class without debug info) cannot be placed and is left out. The summary and the Markdown report count what was left out, `Left out by since (lines): 12`, next to the class count (only when above 0); those mutants are in no result, score or count of ignored mutants. A mutant carries the line the compiler attributes its code to, usually the first line of its statement, so editing only a continuation line of a multi-line statement selects nothing: edit the first line or use `sinceScope = "classes"`. A mutant of a project inline function is located like a survivor: at its own line when the function is declared in the same file as the call, otherwise in the caller's file at the line of the call (a copy whose call line cannot be read has no line and is left out). So a changed inline function in another file does not select its call sites unless the call line itself changed; `classes` does not select them either, since a class is changed only by its own file. A [replay](#replaying-mutants) by id ignores `since` and `sinceScope` and does not check them.
- **Which classes.** A class is changed when the file it was compiled from is: the file is found as the survivor snippets find it (see [Reports](#reports)), so a Kotlin file outside its package directory or an `@file:JvmName` facade maps too. A class with no project source file (a copy kotlinc regenerated for an inline function, or no `SourceFile` attribute) is out of scope. A change in a test file or in a class's dependency does not select it, unless `sinceMode` selects by tests ([Changed tests](#changed-tests)). A run where the changed files hold no mutant on a changed line analyses nothing, without the `none ... produced a mutant` warning.
- **The rest.** Classes left out are not mutated and not in the report's mutants, `unmutated` list or score. The summary counts them, `Classes not changed since origin/master: 41`. `targetClasses`, `excludedClasses` and `excludedMethods` still apply first. The baseline still runs the whole test suite once, and a run where nothing changed analyses nothing and still writes the reports.
- **History.** `since` is not part of the history's fingerprint: a mutant that was not run keeps its stored result, and one that runs is reused or stored by the usual key, so results are shared between full and change-scoped runs. The keys a change-scoped run stores can differ from a full run's (fewer classes are probed), so the next full run may rerun some of them.
- **Failures.** `sinceScope` other than `lines` or `classes` fails with `sinceScope must be 'lines' or 'classes', not 'x'`, and `sinceScope` without `since` with `sinceScope needs since: set it to a git ref`. One message and no analysis when git cannot start (`since needs git on the PATH`), the project is not in a repository (`since = 'origin/master' needs the project to be in a git repository`), the ref is not a commit (`... is not a commit of this repository (fetch it in a shallow clone)`) or has no merge base with `HEAD`. When git wrote an error, the message ends with it (`; git says: fatal: detected dubious ownership in repository at '...'`). A shallow CI checkout needs `fetch-depth: 0` or the ref fetched.

For CI, see [getting-started.md](getting-started.md#mutate-only-what-a-pull-request-changes).

### Changed tests

**Since 0.8.0.** A pull request that only adds or edits a test changes no source, so `since` alone mutates nothing. `sinceMode = "tests"` selects the mutants the changed test classes cover instead, so the test is judged by whether it kills them; `both` adds the mutants `changes` selects, and `changes` (the default) is the behavior described above:

```kotlin
mutkt {
    since = "origin/master"
    sinceMode = "tests" // or "both" for the changed sources too
}
```

- **Which tests.** A test class is changed when the file it was compiled from is, found in the source sets the Test task takes its test classes from, as a main class is. A `@Nested` class and the other classes of that file go with it; a renamed file counts under its new name.
- **Which mutants.** The baseline's coverage says: with `sinceScope = "lines"` (the default) the mutants whose site a changed test hit, with `classes` every mutant of a class a changed test entered. A site whose hits name no test (it runs once per JVM, or outside any test) is chosen by its class. Test classes left out of the suite (`excludeTests`, or failing on the probed classes only) cover nothing. `both` adds, by the same `sinceScope`, the mutants of the changed sources.
- **Order.** `changes` probes only the mutants it selects, before the baseline. `tests` and `both` probe every mutant the class and method filters accept, run the baseline, and narrow afterwards; `// mutkt:ignore` comments, the exclusion file, `@Generated` sources, `maxMutantsPerClass` and `samplePercent` then apply as usual. A run that selects nothing writes the reports and warns of nothing.
- **Report.** The summary and the Markdown report say the mode and count what it left out, `Left out by since (tests): 12` or `Left out by since (changes and tests): 12` (only when above 0), and do not count classes as `Classes not changed since` does.
- **Failures.** `sinceMode` other than `changes`, `tests` or `both` fails with `sinceMode must be 'changes', 'tests' or 'both', not 'x'`, and without `since` with `sinceMode needs since: set it to a git ref`. When the baseline gives no coverage (the tests fail on the probed classes), `tests` and `both` fail with one message instead of running every mutant; a changed test class that fails only on the probed classes is counted in one warning and selects nothing.

Limits of the tests modes:

- A deleted test is not caught: no class is left to name it.
- Shared fixtures, base classes and helpers are not tests: changing one selects nothing.
- Tests in other modules are invisible: only this module's test source sets are read. In Kotlin Multiplatform only the JVM target's test source directories are read (Java test sources added with `withJava()` are not); on Android the variant's unit-test directories are read, generated ones included.
- When no test class changed, `tests` analyses nothing and runs no baseline, and `both` behaves as `changes`.
- The baseline probes every accepted site, so it costs as much as a full run's baseline.

### Replaying mutants

After strengthening a test, run only the mutant that survived instead of all of them. Copy its `id` from `build/reports/mutkt/mutation-report.json` (the survivor baseline and the summary's error list name mutants the same way) and pass it as the `mutkt.mutants` property, several separated by commas:

```bash
./gradlew mutkt '-Pmutkt.mutants=conditionals-boundary:com.example.Range#inside(I)Z:1'
```

Quote the argument: an id holds characters a shell reads (`#`, `(`, `;`, `$`). It is a property only, there is no DSL setting.

- **Which mutants.** The ids are matched exactly: the operator, the class, the method with its descriptor (so overloads differ) and the ordinal of the site in the method (so two sites on one line differ). `targetClasses`, `excludedClasses`, `excludedMethods` and `operators` still apply; `since`, `samplePercent` and `maxMutantsPerClass` do not.
- **Gates.** `failBelowScore` and `failOnNewSurvivors` are not applied, so a mutant that still survives does not fail the build; the task warns of this on every replay, and logs no [GitHub annotations](#sarif-and-github-annotations). `mutktUpdateBaseline` fails with the property set, since it would replace the baseline with these mutants' survivors.
- **Reports.** They replace the last run's and hold the replayed mutants only, so copy the ids you want first. The baseline still runs the whole test suite once.
- **History.** A replayed mutant is reused or stored by the usual [history](#result-history) key, so one whose tests did not change keeps its result without running; the other stored results stay.
- **Unknown ids.** The task fails before any test runs with `No such mutant: <ids>.` An id names a position, not a piece of code: after the method changes, the same id can name another site, and a renamed method or class, or a changed signature, leaves no match.
- **Multi-project builds.** The property reaches every project, and a project without the mutant fails, so name the task of one project: `./gradlew :lib:mutkt '-Pmutkt.mutants=...'`.

### Result history

Each run stores its KILLED, SURVIVED and TIMEOUT results in `historyFile`, and the next run reuses a mutant's result instead of running it when nothing it depends on changed: its mutated bytes, the test classes that reached it in the baseline (with their nested and enclosing classes and their supertypes in the test sources) and every main class those test classes reached.

A SURVIVED result with [tests skipped by a failed assumption](faq.md) is not stored, so the mutant runs again: the property, environment variable or file that gates them is not part of the history.

**Drops the whole history:** anything else that can change a result:

- the MutKt plugin itself;
- the settings `operators`, `logFunctions`, `engines`, `includeTags`, `excludeTags`, `includeTests`, `excludeTests`, `timeoutMs` and `threads`;
- the patterns of the Test task's `filter`, its `include` and `exclude` class-file patterns;
- the JVM arguments, working directory and Java runtime of the Test task MutKt reads (`testTask`);
- any jar or resource directory on the test runtime classpath, test-fixture classes, and test classes without test methods (shared fixtures, a base class with only `@BeforeEach`).

**Reporting.** The summary counts the reused results, `Mutants: 16 (12 reused)`, and the JSON report has `config.reused`; a reused result counts in the score like a fresh one. ERROR and NO_COVERAGE are never reused.

**The file.** It is the task's local state, not an output: it never makes the task out of date, a build cache never restores it and `clean` deletes it. A file the task cannot parse fails it with `The MutKt result history <path> is corrupt (<detail>): delete it and run again`; one of another format version is ignored. A history that cannot be written does not fail the run: the reports are written as usual and the task warns `MutKt could not write the result history <path> (<cause>): the next run cannot reuse the results of this one`. Delete the file to force a full run. To keep it on CI, see [getting-started.md](getting-started.md#keep-results-between-ci-runs).

**Limits.** Design and limits are in [ADR 0011](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0011-result-history.md). In short:

- Reach comes from the baseline, so a mutant that would send a test into a class the baseline never reached can keep a stale result after that class alone changes.
- A test class that calls helper code in another test class with tests of its own is not keyed on that class.
- Environment variables are not part of the fingerprint (CI changes some on every run), so a test that depends on one can keep a stale result.

### Survivor baseline

`./gradlew mutktUpdateBaseline` runs the same analysis as `mutkt`, with the same settings and `historyFile` (so right after `mutkt` it reuses every result) but without `failBelowScore`, and writes its survivors, the SURVIVED and NO_COVERAGE mutants, to `mutkt-baseline.json` in the project directory, replacing the file. Commit that file.

- Both tasks write `build/reports/mutkt`, so the reports show whichever ran last, and `./gradlew mutktUpdateBaseline mutkt` runs the update first.
- With `failOnNewSurvivors = true`, `mutkt` reads the file (it is an input of the task only then) and, after writing the reports, fails on survivors the file does not accept: `2 survivors are not in the MutKt survivor baseline <path>:`, their ids (at most 10) and `Kill them, or accept them with ./gradlew mutktUpdateBaseline`.
- A missing file accepts nothing. `failBelowScore` still applies on its own, and when both fail the message names both.
- The file records the MutKt version that wrote it. With `failOnNewSurvivors`, a file from another version, or one that records none (0.6.1 and earlier wrote none), fails `mutkt` before any test runs: `The MutKt survivor baseline <path> was written by <version>, not by MutKt <version>: mutant ids can differ between versions, so it could accept another mutant. Run ./gradlew mutktUpdateBaseline and review its diff`. So every MutKt upgrade or downgrade needs one update.
- A file that cannot be read fails the task with `The MutKt survivor baseline <path> is corrupt (<detail>): fix it or run ./gradlew mutktUpdateBaseline`.
- The file holds the survivors of that run only, so running the update with a narrower `targetClasses` drops the others.

**What is accepted.** An entry is a mutant id and a SHA-256 of its method's bytecode without line numbers, local variable names and frames, and a survivor is accepted only when both match. Within one MutKt version, unchanged code and edits that only move lines (comments, blank lines) keep every entry.

**What makes survivors new.**

- Any other change to a method's code makes all of its survivors new, because the id numbers the sites of an operator within the method: a new site earlier in it takes the ordinal of an accepted survivor, so matching the id alone would accept a different mutant. A new survivor whose id was accepted reads `(accepted before its method changed: review it)`.
- A change that alters the bytecode without a source edit does the same: a Kotlin or Java compiler upgrade, an ASM upgrade in MutKt that reads the code differently, or an edit to an `inline` function, whose body is copied into each caller. Review those survivors and run `mutktUpdateBaseline` again.
- Renaming a method or class, or adding a lambda before another (kotlinc numbers them), changes ids, so those survivors are new too.

**Upgrading MutKt.** Ids number the sites left after filtering, so a version that filters or finds sites differently shifts them while the method's SHA-256 stays the same. Old survivors can then be reported as new, and a different mutant that took an accepted id is accepted, so the gate can pass wrongly. Regenerate the baseline on every upgrade, even if the gate passes: make the gate pass on the old version first, then upgrade, run `./gradlew mutktUpdateBaseline` and review the diff of `mutkt-baseline.json`.

Design in [ADR 0013](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0013-survivor-baseline.md).

### SARIF and GitHub annotations

`mutation-report.sarif` is a SARIF 2.1.0 log with one result per SURVIVED (level `warning`) and NO_COVERAGE (level `note`) mutant, at its source line; the tool is `MutKt` with one rule per operator id that has a result.

- A file's path is relative to `GITHUB_WORKSPACE` when that variable is set, else to the project directory.
- A mutant whose source file is not found under that directory (the same lookup as the survivor snippets) gets its package path instead (`demo/Calc.kt`), and one without line numbers has no region.
- When `GITHUB_ACTIONS=true`, the task also logs `::warning file=<path>,line=<n>,title=Survived mutant::<operator>: <description>` for each of the first 50 survivors (no `file` when the source is not found), then one `::notice` that counts the rest, so they show on the pull request diff. An up-to-date run and a [replay](#replaying-mutants) log none.

See [getting-started.md](getting-started.md#github-actions) for a workflow.

### Markdown for pull request comments

`mutation-report.md` is a short GitHub-flavoured Markdown page for a pull request comment, written on every run like the other reports (there is no setting for it; `reports.console` only affects the build log).

- It holds the score line (as in the [console summary](#score-line)), the `Skipped as noise` line when it has one, the lines that say the score is of a part of the mutants (`Sample: ...`, `Classes with every mutant sampled out: ...`, `Time budget of ... spent: ...`, `Classes not changed since ...`; since 0.7.0), a table with the count of each status and the survivors grouped by source file, the file with the most first, then by line: `line 7 · negate-conditionals · \`if_icmple -> if_icmpgt\` · covered by \`demo.MaxTest\`, \`demo.CalcTest\``. No source snippets.
- At most 30 files and 10 survivors per file are listed, the rest counted (`... and 2 more files (3 survivors), see the HTML report`, `- ... and 4 more`), and at most three covering test classes are named.
- The page stays under 60 KB, so it fits a GitHub comment (65536 characters): files that would pass it are counted like the rest. Output is deterministic for the same results.
