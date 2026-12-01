# FAQ

## What counts as killed?

A mutant is KILLED when a test or a container (a test class, its `@BeforeAll`) fails while the mutant is loaded: a failed assertion and an exception thrown by the mutated code both count. The reports tell them apart: the console summary adds a line above the score, `Killed 13 (assertions 11, exceptions 2)`, that splits the kills into assertions (an `AssertionError` or a subclass, which JUnit, kotlin.test, AssertJ, Truth, Kotest and Mockito throw) and exceptions (any other throwable, a child JVM that died included), and the JSON `statusReason` ends in `(assertion)` or `(exception)`. A kill by an exception is often weaker: a null return that fails three calls later says little about what the test checks. Aborted tests (failed assumptions) and disabled tests do not. The test classes run one at a time, sorted by name, and the run stops at the first class with a failure; the report names that first failing test (`killedBy` in the JSON report).

A mutant that exits its child JVM once the tests have started is KILLED too, as in PIT: a `System.exit` or an `OutOfMemoryError` (JUnit does not catch it). `killedBy` then reads `JVM exit 7` (the exit code) or `OutOfMemoryError`. A child that served earlier mutants may run out of memory from what they left behind, so an `OutOfMemoryError` there is run once more on a fresh child, and that result counts; a TIMEOUT is rerun on a new child anyway, with a longer deadline ([Why does TIMEOUT count as detected?](#why-does-timeout-count-as-detected)). When the test JVMs cannot start, or cannot load the classes and discover the tests within 60 s, for 3 mutants in a row, the task fails with that message and writes no report. A `StackOverflowError` in a test is an ordinary test failure. These stay ERROR: a child ended by a signal (exit code above 128, such as the OS out-of-memory killer's 137), reported as `killed by signal 9`, since that is usually the machine rather than the mutant; and a child that dies earlier, while it loads the classes and discovers the tests; and a child that fails on MutKt's side, when an exception escapes MutKt's own code rather than a test, which reports it before it exits with code 3: `Forked test JVM failed (exit code 3) while running a mutant: <exception>: <message>` (the root cause follows after `; caused by`), so a `System.exit(3)` of a mutant is still a kill. Such a failure on a child that served earlier mutants is run once more on a fresh child, and that result counts. If the baseline run exits the JVM, the task fails with `the test JVM exited with code 7 on the original classes`, or with `Forked test JVM failed (exit code 3) while running the baseline: <exception>: <message>` when MutKt's code failed.

The other statuses:

| Status | Meaning | Score |
|---|---|---|
| SURVIVED | Every test that ran passed | not detected |
| TIMEOUT | The tests did not finish within the mutant's deadline, nor on a rerun with twice that deadline | detected |
| NO_COVERAGE | No test reaches the mutated code, so none ran against it; also when `includeTags`, `includeTests` or `engines` leave no test that reaches it (when they leave no test at all in a module with test classes, the task fails, see [dsl.md](dsl.md)) | not detected |
| ERROR | The mutant could not be loaded or run (a `VerifyError`, a child JVM that died before the tests started), or its killing test is flaky (`flaky test <name>`) | left out |

Score = (KILLED + TIMEOUT) / (all mutants − ERROR).

## Which tests run against a mutant?

The baseline run (below) records which test classes reach each mutated instruction. A mutant then runs only those classes, in the order the baseline ran them, and one that no test class reaches is NO_COVERAGE without a run. Coverage says a test executed the code, not that it checked the result: a test that reaches a mutant but never checks its effect still yields SURVIVED.

Some mutants run every selected test instead: one whose code was reached outside any test class (while JUnit discovered the tests, for instance), one in a `lazy { }` of an object, a companion object or a top-level property (it runs once, under whichever test class reads it first), and one in a class that cannot be instrumented (an interface compiled for Java 7 or older, a method near the JVM size limit). Such a mutant is still NO_COVERAGE, without a run, when no test and no engine start entered its class in the baseline, or, for such a `lazy`, when the baseline never ran its body. If the tests fail on the instrumented classes but pass on the original ones (a timing-sensitive test the probes slow past its limit fails this way), the test classes that failed take no part in the run: the run warns once, `These test classes fail on the probed classes but pass on the original classes (…), so no mutant runs them and coverage comes from the other test classes:`, and lists each with its first failure and the first lines of its stack trace. No mutant runs them, so none of their failures counts as a kill, and the other test classes keep their coverage: a mutant only those classes reached is ERROR with the reason `reached only by test classes left out after failing in the baseline: <classes>`, so it stays out of the score, the survivors and the survivor baseline (if every mutant ends this way, there is no score, as when all are ERROR), and one that runs every test class runs every other one. Leave such a class out for good with `excludeTests`. When the failures cannot be pinned on test classes (the probed run timed out, could not run, or a test JVM died) or every test class failed, the run warns `The baseline on probed classes failed (<cause>); running every mutant against the whole suite` and goes on without coverage. A test that fails on the original classes too still fails the task, below.

## Why does TIMEOUT count as detected?

A mutant that makes a test run past the deadline usually turned a loop or a recursion endless: the tests noticed a change, they just never finished. The deadline is per mutant and starts when the tests start, after class loading. It is 4 times the sum of how long the mutant's test classes ran on the original classes (the baseline run) and the time of the baseline's longest test class, plus 4 s, at most `timeoutMs` (60 s by default). The longest class is an allowance for class loading and shared set-up, such as a Spring context, that the baseline paid once and every mutant's run pays again. A mutant that runs the whole suite gets 4 times the whole suite's time plus 4 s. A child JVM that passes it is killed and replaced, so an endless loop does not hold a thread.

A run can also pass its deadline without a hang: a busy machine, or a tight deadline derived from a fast baseline, can stop tests that would have finished. So a TIMEOUT is confirmed before it counts: the mutant runs once more, with the same tests, in a new test JVM, with twice its deadline, at most `timeoutMs` (at `timeoutMs` again when the first run already had it). If the tests pass there, the mutant is SURVIVED; if a test fails, it is KILLED by that test (and that kill is confirmed like any other, see [flaky tests](#what-about-flaky-tests)); only a second timeout keeps it TIMEOUT. A rerun that cannot run (its test JVM does not start) makes the mutant ERROR with that cause, so it stays out of the score. Only timed-out mutants rerun, on the worker thread that ran them, so a real hang costs one more run of up to twice its deadline.

Each TIMEOUT's `statusReason` in the JSON and HTML reports gives both deadlines and where the first came from: `Timed out twice, after 12.4 s (4x covering tests + 4 s) and after 24.8 s on a rerun` when the baseline set it, `Timed out twice, after 60.0 s (capped at timeoutMs = 60 s, default) and after 60.0 s on a rerun` when `timeoutMs` cut it (`configured` when the build sets another value; the JSON `config.timeoutMs` and `config.timeoutSource` say the same). A timeout at a deadline far above the tests' own time is likely a real hang; one capped at `timeoutMs` may be a slow kill. The console score line counts them apart from the kills: `Score: 87.5% (13 killed, 1 timed out)`.

If many mutants end in TIMEOUT, the suite is too slow for the deadline. When `timeoutMs` cut the deadline, the run warns with `Per-mutant deadline capped at timeoutMs` and names the value to set. Raise `timeoutMs`, or lower `threads`: deadlines scale from a baseline run alone, so `threads` above the core count can cause false TIMEOUTs. The rerun clears a timeout that a short stall caused, but a machine busy through both runs can still inflate the score. The baseline run gets 5 times `timeoutMs`, since its JVM starts cold.

## What about flaky tests?

Before any mutant, MutKt runs the selected tests once on the original classes. If anything fails there, the task fails with `The tests fail on the original classes, so no mutant was scored` and writes no report (it removes the last run's, so none looks current), so a red suite can never count as kills. The first failure of each failing test class, with its stack trace (at most 40 frames per exception, with its `Caused by` chain and suppressed exceptions), goes to `build/reports/mutkt/baseline-failures.txt`, and the error ends with `Stack traces: <path>`.

A test that fails only in the coverage run on the instrumented classes does not stop the task: its class is left out of the run ([Which tests run against a mutant?](#which-tests-run-against-a-mutant)). That baseline runs once, so it does not catch flakiness. Instead, kills are confirmed: the first time a test class kills a mutant, it runs once more, whole, on the original classes, in a new test JVM, so nothing the mutant's run left behind (a server still bound to a fixed port, a running thread, a system property) can fail it. If it passes there, its kills count. If it fails, the tests of it that the mutant ran (the methods selected for it) rerun the same way and decide, so a method the mutant never ran cannot condemn its kill: if they fail too, that mutant and every later one they kill are ERROR with the cause `flaky test <name>` instead of KILLED, so they are left out of the score. Each class, and each such set of methods, is confirmed at most once per run, so a trusted class costs one class run plus a JVM start. A kill by a JVM exit names no test class and is not rerun. This catches a test that fails when run alone or fails every time, not every intermittent flake: one that passes its single confirmation by luck keeps its kills. Tag tests known to be flaky and leave them out:

```kotlin
mutkt { excludeTags.add("flaky") }
```

Tests that share state outside their JVM fail this way when `threads` is above 1. The child JVMs run at the same time on the same machine: each gets its own `java.io.tmpdir`, but they share the working directory, any fixed path (a storage directory hard-coded as `/tmp/<name>`), fixed ports and databases. A test that clears or counts files there fails while another child runs it. A kill is confirmed while no other mutant run is active (each confirmation waits until the longest active sibling run ends, up to its deadline or a TIMEOUT rerun, and no new mutant starts meanwhile; there is one per distinct confirmation, not per mutant), so interference of that kind does not make a real kill flaky; only a test that fails on the original classes even when it runs alone ends as `flaky test <name>`. The mutant runs themselves still overlap, so such a clash can make a mutant look killed by a test that only collided with a sibling run. The `test` task runs one test JVM unless `maxParallelForks` says otherwise, so the same suite passes there. Run one child at a time with `mutkt { threads = 1 }`, or give each JVM its own location: a path under `System.getProperty("java.io.tmpdir")`, or a JUnit `@TempDir`.

## Equivalent mutants

Some mutants cannot change behavior (`x * 1` to `x / 1`), so no test can kill them. MutKt does not detect them; [operators.md](operators.md) lists the known cases per operator. To skip code where they appear, annotate it:

```kotlin
@SuppressMutations(operators = ["arithmetic"], reason = "multiplying by 1 keeps the call sites uniform")
fun scale(x: Int): Int = x * 1
```

The annotation is `com.github.rodrigotimoteo.mutkt.annotations.SuppressMutations` from `io.github.rodrigotimoteo:mutkt-annotations` (`compileOnly` is enough: MutKt reads it from the bytecode). It applies to a class or a function, and to the lambdas and classes declared inside it. Without `operators` it suppresses every operator. An unknown operator id fails the run when the annotation is on a targeted class or on code enclosing one; elsewhere it is ignored. `excludedClasses` and `excludedMethods` in the [DSL](dsl.md) skip code by name instead.

## Which `-javaagent` arguments are forwarded?

The child JVMs copy the `test` task's JVM arguments, `-javaagent` included, except coverage agents: an agent whose jar name contains `jacoco`, `kover` or `intellij-coverage` is dropped, so coverage never records mutant runs or rewrites its data files. Other agents, such as a mocking library's, run in the child JVMs as they do in the `test` task. Every child JVM runs them, so an agent that writes one output file (JCov, an OpenTelemetry or Datadog agent) has each child write to it, and `-agentlib:jdwp` with a fixed port clashes when `threads` is above 1.

## Do mocking libraries work?

Yes, including inline mocking. Measured on JDK 17 and 21 with MockK 1.14 mocking a static method of a project class:

- Without a `-javaagent`, MockK attaches its agent at runtime in the child JVMs as in the `test` task (JDK 21 prints a dynamic agent loading warning).
- With the agent set on the `test` task and dynamic loading turned off (`jvmArgs '-XX:-EnableDynamicAgentLoading', '-javaagent:<byte-buddy-agent jar>'`), the agent is forwarded and the tests pass in both tasks. Mockito 5's `-javaagent:<mockito-core jar>` setup is forwarded the same way (not measured).

## Does Kotest work?

Yes. Every run gets a fresh class loader, so Kotest would scan the whole classpath for its project config and `@AutoScan` extensions in every run, which on a large classpath takes longer than the preparation limit. When Kotest is on the test runtime classpath, MutKt turns those scans off in its child JVMs (`kotest.framework.classpath.scanning.config.disable`, `kotest.framework.classpath.scanning.autoscan.disable`) and names the project config it finds among the test classes and the class directories of the test runtime classpath in `kotest.framework.config.fqn`. The config scan stays on when there are several project configs or a dependency jar has a class that refers to `AbstractProjectConfig` (a project config held by a dependency, such as a shared test-fixtures jar, cannot be named), and the `@AutoScan` scan stays on when a test class, class directory or dependency jar has an `@AutoScan` class. Kotest's own jars are not searched. A value the `test` task sets for one of these properties is kept.

## JUnit 4: "Cannot create Launcher without at least one TestEngine"

MutKt runs the tests through the JUnit Platform, and a JUnit 4 build (`useJUnit()`, AGP's default) has no Platform engine. Select the vintage engine:

```kotlin
mutkt { engines = setOf("junit-vintage") }
```

MutKt then adds `junit-vintage-engine`, of the JUnit version it ships with, to its test JVMs. `junit:junit` must be on the test runtime classpath: it comes from the project. A project that already has a vintage engine on its test runtime classpath keeps its own. A project with its own JUnit Platform launcher (`junit-platform-launcher` on the test runtime classpath) runs on that Platform, which MutKt's engine may not match, so the task fails until you add `org.junit.vintage:junit-vintage-engine` of your JUnit Platform version to `testRuntimeOnly`.

## Does Robolectric work?

Yes, at the cost of one child JVM per mutant. A child JVM normally runs mutant after mutant, but Robolectric caches its sandbox, with the copy of each project class it instrumented, in JVM-wide statics it never resets, so a reused JVM would test the class it loaded first and give wrong counts. When the test runtime classpath has Robolectric (`org/robolectric/internal/SandboxManager.class`), every run gets a fresh child JVM, which pays the JVM and sandbox start-up each time.

## Why do tests pass with the test task but fail in MutKt?

MutKt runs the tests in its own child JVMs, not through the `test` task (or the task `testTask` names, see below). Each child copies the task's JVM arguments (coverage agents excepted), system properties, environment variables, working directory and Java launcher, and uses its classpath in the task's order, with the main and test classes read from MutKt's copies: each copy stands where the first of its directories or jars was on that classpath (on Android, just before the jar of main classes AGP builds for the unit tests; first when the classes are not on it at all), so classes and resources, such as Robolectric's `robolectric.properties`, resolve as in the `test` task. The system class loader of a child holds only MutKt's jars, but it finds the project's classes and resources as resources (`ClassLoader.getSystemResource`, `getSystemResourceAsStream`, `getSystemResources`, and so ASM's `ClassReader(String)`), a mutated class as its mutated bytes; a resource in both the project and MutKt's jars reads as the project's copy. It hides the project's `META-INF/services` files, and `ClassLoader.getSystemClassLoader().loadClass` of a project class still fails, since each run loads the project's classes in a class loader of its own ([ADR 0014](adr/0014-child-system-class-loader.md)). A library that redefines or extends the project's classes through the system loader, such as Byte Buddy's `ClassReloadingStrategy.fromInstalledAgent()`, does not work in a child: it redefines only the classes the system loader initiated, and defines a copy of any other in that loader, which fails with `NoClassDefFoundError` on the first project type it names. Leave the tests that use such a library out with `excludeTests`. The `java.class.path` property lists that classpath too, the copies in place of the class directories, and during a mutant run a directory holding the mutated class comes first, so a test that starts a JVM with `-cp` from it runs the project's classes, the mutant included, as the test does; the property does not change what the system class loader loads. The JUnit Platform finds its engines through the thread's context class loader, so MutKt sets it to the run's class loader before it discovers or runs each test class and restores it after: a test that clears it or sets another one without restoring it does not affect the test classes after it. A `-Djava.system.class.loader` on the `test` task fails the task, since the children need their own. A child's stdout and stderr are plain output (MutKt talks to it over a loopback socket), so JVM log flags such as `-verbose:gc` or `-Xlog` to stdout, and native code that writes there, do not disturb it. It does not copy:

- `forkEvery`: a child runs every selected test class of a run in the same JVM, and the baseline runs the whole selected suite in one JVM. Test classes that pass only because the task restarts its JVM every N classes (state one class leaves behind for the next) can fail there.
- `maxParallelForks`: `threads` sets how many children run at once, one per worker thread, each serving one mutant at a time. A child is reused for the next mutant, except with Robolectric, which gets a fresh one per run. Tests that share a fixed file path, port or database fail each other when children run at once (see [flaky tests](#what-about-flaky-tests)).
- Removed environment variables: a variable the task removes from its `environment` stays set in the children, which inherit the Gradle daemon's.
- `--tests`: only the task's `filter { }` patterns (`includeTestsMatching`, `excludeTestsMatching`) and its `include`/`exclude` class-file patterns select tests in MutKt, then `includeTests` and `excludeTests` ([dsl](dsl.md#test-classes)); leave other classes out with `excludeTests`.

`mutkt` runs the tasks the Test task depends on (its `dependsOn` and the producers of its inputs), so a file a task generates for the tests, or a local repository a task publishes to, is there before the baseline; Test tasks it depends on directly do not run, and the finalizers (`finalizedBy`) of the tasks that do run run too. A file the tests read that no task the Test task depends on produces (one written by a `doFirst` of the Test task itself, for instance) is missing in the children: move that work to a task of its own and make the Test task depend on it.

When `test` does not run the tests itself but depends on other Test tasks that do (one per database, each with its own system properties and JDBC driver on its classpath), the children get none of those settings and the baseline fails. Set `testTask` to one of those tasks: `mutkt { testTask = "testH2" }` ([dsl](dsl.md#test-task)).

When the baseline fails, it still runs every test class and the error lists each failing class with its first failure (also when it then times out), so a problem with the environment shows up as a list of classes, not one name; `build/reports/mutkt/baseline-failures.txt`, named on the error's last line, holds each class's failure with its stack trace. To compare the two JVMs, run `./gradlew mutkt --info`: the task logs `MutKt test JVM: <java>` with the working directory, the names of the environment variables the task sets or changes (a child starts from the Gradle daemon's environment, as the task's JVM does), each JVM argument and each classpath entry in search order, plus the directories it copied the classes from. Environment variables and system properties show their name only (`-Dkey=…`), since values may hold secrets; other JVM arguments appear in full. `./gradlew test --info` logs the test task's own command line.

Known issue: on some Android apps, Robolectric tests that load Android resources fail in MutKt's baseline while they pass under the `test` task: a drawable resolves to a placeholder colour and the test fails with `Resources$NotFoundException: File (null) from resource ID …`. The failure does not come from system properties, R ids, classpath order or state left between test classes; its cause is under investigation. Leave those classes out with `excludeTests`, or choose the classes to run with `includeTests` ([dsl](dsl.md#test-classes)). When you report it, attach `baseline-failures.txt` and the `--info` launch log.

## Do Koin, Spring and other global test contexts work?

Yes. Each run loads the dependency jars again in its own class loader, so a library's JVM-wide statics start empty in every run: a Koin `GlobalContext` started by `startKoin` with no `stopKoin`, or Spring's test context cache, never hands a later mutant the classes of an earlier one. Plain JVM statics outside that loader (system properties, security providers) do carry over within a child JVM; Robolectric is the known case and gets a fresh JVM per run (above).

JDBC drivers are one such JDK static that MutKt handles: `java.sql.DriverManager` reads the drivers' `META-INF/services/java.sql.Driver` files once per JVM and gives a caller only the drivers its class loader can see, so a later run's `DriverManager.getDriver` or `getConnection` (as connection pools such as HikariCP call it with just a `jdbcUrl`) would fail with `No suitable driver`. The first run in a child JVM leaves the lookup to DriverManager; each later run loads the drivers its classpath declares in service files before its tests and deregisters them after. A driver that cannot load is named in the `--info` log. A driver named only in the `jdbc.drivers` system property, without a service file, is not found; load it with `Class.forName` or set the pool's `driverClassName`.

`@QuarkusTest` is not supported: Quarkus starts the application in its own class loader, built from the build's class directories, so those tests run the original classes rather than the mutant and every mutant they reach would survive. Tag them and leave them out with `excludeTags`; plain unit tests in a Quarkus project run as usual.

## Why are TestKit and spawned-JVM tests not counted?

A test that runs the code in another JVM does not reach the mutants. Gradle TestKit (`GradleRunner`) runs the build in a separate Gradle daemon, and a test that starts a process (a `java` command, a Docker container, an instrumentation test on a device) runs its code there. MutKt loads the mutated classes only in its own child JVMs, so that code runs the original classes, and the coverage recorded in the child JVMs never sees it. A mutant that no in-process test reaches is NO_COVERAGE with the reason `No test reached this code`, and it counts as not detected even when an out-of-process test runs its code.

What you can do:

- Test the logic in-process: for a Gradle plugin, `ProjectBuilder.builder().build()` gives a project inside the test JVM. Apply the plugin to it and check its tasks and extensions there; those tests run against the mutants.
- Keep the TestKit or container tests for end-to-end behaviour, and leave them out with `excludeTests` or `excludeTags` when they fail in the baseline.
- Mutate only what in-process tests reach: `targetClasses` or `excludedClasses` skip code that only out-of-process tests run (a task action, a container entry point), so it yields no mutants.
- Mark such code with `@SuppressMutations` and a `reason` ([Equivalent mutants](#equivalent-mutants)).

## Why is code a passing test calls NO_COVERAGE?

Coverage records the code that runs, not the code a test mentions. A test that hands its code to a library, such as a lambda or composable passed to a screenshot or snapshot capture, reaches it only if the library calls it. Roborazzi's `captureRoboImage { }` returns before composing its content unless a record, verify or compare run is active, so a component test through it passes without running the component, and the component's mutants are NO_COVERAGE with the test class absent from their `coveredBy` (and from the JSON report's `testFiles`). Roborazzi's Gradle plugin sets `roborazzi.test.record`, `roborazzi.test.verify` and `roborazzi.test.compare` only for a run of its own tasks, so the `mutkt` task does not get them. To make such tests run the code, set one on the Test task that `testTask` names, `tasks.withType<Test>().configureEach { systemProperty("roborazzi.test.compare", "true") }`; compare mode writes no reference images and does not fail on a difference. Tests that call the code directly, a Compose rule's `setContent` for instance, are not affected.

## Why was a class skipped?

MutKt recomputes the stack frames of every class it mutates, which needs the supertypes of the types its branches join. It finds them in the test runtime classpath, the main compile classpath (so `compileOnly` types resolve) and the JDK running Gradle. A type missing from all of them, such as a JDK class newer than the Gradle JVM, makes MutKt skip that class: the build log shows `Skipped <class>: cannot resolve <type> to compute stack frames`, and the class has no mutants in the reports. Every other class is still analysed. Running Gradle on the same JDK as the tests avoids this.

## Android: "MutKt cannot load the Android Gradle plugin's classes"

MutKt compiles against AGP but does not ship it, so its class loader must see the one your build uses. That holds when AGP is declared in the same `plugins { }` block as MutKt or in a parent project's, for example both in the root with `apply false` (see [ANDROID.md](ANDROID.md)). AGP declared only in a module below the one that declares MutKt fails with this message.

## Android: "variant 'release' has no unit tests"

AGP 9 turns on `android.onlyEnableUnitTestForTheTestedBuildType` by default, so only the tested build type (`debug`) has unit tests. To mutate against another build type's tests, add `android.onlyEnableUnitTestForTheTestedBuildType=false` to `gradle.properties`. The message lists the variants that have unit tests; a variant disabled with `enableUnitTest = false` is left out of it too.

## Android: can MutKt run instrumented tests?

No. MutKt runs a variant's local unit tests (`src/test`, on the JVM, Robolectric included). Instrumented tests (`src/androidTest`, `connectedAndroidTest`) need a device or an emulator and are not supported: running them per mutant means one APK install per mutant. See [ADR 0012](adr/0012-android-instrumented-tests.md) for the cost estimate and what would reopen it.

## Android: why are R, BuildConfig or binding classes not mutated?

An Android module starts `excludedClasses` with globs for the classes the build generates (R, BR, BuildConfig, Hilt, Dagger, view and data binding, Compose). The globs go by name, so a class of yours that fits one is skipped too: `**.R`, `**.BR` and `**.BuildConfig` match any class with that simple name, `**.*_*Factory` any class with an underscore that ends in `Factory`, and `**.databinding.*Binding*Impl` such a class in any `databinding` package. `excludedClasses = [...]` replaces the globs; [dsl.md](dsl.md#android-generated-classes) lists them all.

## Where are the reports, and why is there no output?

`build/reports/mutkt/` of the project (of each module, on Android too) holds `mutation-report.html`, `mutation-report.json` (Stryker schema), `mutation-report.sarif` (SARIF 2.1.0) and `mutkt.txt`. An up-to-date run prints nothing: the reports from the last run are still there. `reports.console = false` keeps the summary out of the build log; the files are written on every run that gets past the baseline. A run whose baseline fails writes only `baseline-failures.txt` there (see [What about flaky tests?](#what-about-flaky-tests)).

## Does MutKt work with isolated projects?

Yes. The plugin reads only its own project's state and hands the dependencies of the Test task to Gradle to resolve, so `org.gradle.isolated-projects=true` (`org.gradle.unsafe.isolated-projects` on Gradle 8) works with the plugin applied to any number of projects. The tasks the Test task declares with `dependsOn`, and the producers of its input files, run before `mutkt`; the Test tasks it declares do not, but a Test task that only produces an input file of the test task does.

## Why doesn't `check` run it?

A run executes the test suite once per mutant, which is too slow for every build. Opt in with `tasks.check { dependsOn("mutkt") }`.
