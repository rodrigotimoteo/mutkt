# FAQ

Questions about how MutKt behaves; failures are in [troubleshooting](troubleshooting.md). Where 0.6.1 differs, the answers describe 0.7.0 ([versions](versions.md)). Settings are in [dsl.md](dsl.md); operators in [operators.md](operators.md); what to do with a survivor in [survivors.md](survivors.md).

## What counts as killed?

A mutant is KILLED when a test or a container (a test class, its `@BeforeAll`) fails while the mutant is loaded: a failed assertion and an exception thrown by the mutated code both count. Aborted tests (failed assumptions) and disabled tests do not.

- The console summary splits kills with a line above the score, `Killed 13 (assertions 11, exceptions 2)`: an assertion is an `AssertionError` or a subclass (JUnit, kotlin.test, AssertJ, Truth, Kotest and Mockito throw them), an exception is any other throwable, a child JVM that died included. The JSON `statusReason` ends in `(assertion failed)` or `(threw an exception)`. A kill by an exception is often weaker: a null return that fails three calls later says little about what the test checks.
- Test classes run one at a time, sorted by name, and the run stops at the first class with a failure; `killedBy` in the JSON report names that first failing test.
- A mutant that exits its child JVM with `System.exit` once the tests have started is KILLED, as in PIT: `killedBy` reads `JVM exit 7` (the exit code). An `OutOfMemoryError` that ends the child (JUnit does not catch it) is ERROR, `the test JVM ran out of memory`: a mutant that allocates without bound says nothing about the tests, and an ERROR stays out of the score where a kill or a TIMEOUT would raise it. Raise the child's heap with `jvmArgs` if the original tests need more. A child that served earlier mutants may run out of memory from what they left behind, so an `OutOfMemoryError` there runs once more on a fresh child, and that result counts. A `StackOverflowError` in a test is an ordinary failure.
- A failure with a `ClassNotFoundException` in its cause chain is a kill like any other, since a mutant can break a class name. But a JVM-wide cache (ImageIO's plugin registry, a `ServiceLoader` result) keeps the class loader of an earlier, closed run, so a later run in a reused test JVM can fail the same way without the mutant being the cause. That mutant runs once more on a fresh JVM and that result counts; a failure that repeats there stays a kill. A `NoClassDefFoundError` `Could not initialize class` is treated like any other failure.
- A test that looks through the heap (one that counts live instances or walks loaded classes) can fail in a reused test JVM by seeing an earlier run's classes. So a kill by a JVM in which an earlier run's class loader is still reachable runs once more, with the mutant, on a fresh JVM, and that result counts. Survivors are not rerun. A cache that holds an earlier run only softly (a `SoftReference`, as kotlin-reflect's class cache does) does not make a JVM dirty, since test JVMs clear soft references at the first collection. A project whose runs stay reachable (a thread never stopped, a shutdown hook never removed, a JDBC driver) pays a new JVM for each such kill, so its runs take longer. After 5 such runs in a row (a child that held an earlier run when the run started), if they took on average longer than starting a test JVM, MutKt stops reusing test JVMs: every later mutant runs on a fresh JVM, its kill is not rerun, and `--info` shows `children are always dirty here, running each mutant on a fresh JVM`, so that cost is gone. Faster runs keep the reuse, where the rerun is cheaper.
- These stay ERROR: a child ended by a signal (exit code above 128, such as the OS out-of-memory killer's 137), reported as `killed by signal 9`, since that is usually the machine, not the mutant; a child that dies while it loads the classes and discovers the tests (one that runs out of memory there is reported as `the test JVM ran out of memory`); and a failure on MutKt's side (an exception escapes MutKt's own code, not a test; the child reports it and exits with code 3): `Forked test JVM failed (exit code 3) while running a mutant: <exception>: <message>`, with the root cause after `; caused by`. A `System.exit(3)` of a mutant is still a kill. On a child that served earlier mutants, such a failure runs once more on a fresh child, and that result counts.
- A mutant that makes test discovery itself fail (an engine that configures its suites while discovering, such as TestBalloon, running into the mutated code) is KILLED: `killedBy` is the test class being discovered and `statusReason` starts `Discovering <test class> failed:`, followed by the engine's issues and causes without stack frames, cut at 4096 characters (a result reused from the history reads `Reused: discovering <test class> failed: ...`). It counts the engine's critical discovery issue and a discovery exception with a cause, and is confirmed on the original classes like any other kill. On a child that served earlier mutants it runs once more on a fresh child, and that result counts. The same failure on the original classes fails the task. A refusal without a cause (no engine matches the settings) and a failure with a `LinkageError` in its cause chain stay ERROR; an `ExceptionInInitializerError` (an initializer that ran and threw) is a kill like any other failure. An engine's critical issue carries its exceptions only as text, so a `LinkageError` inside one is not told apart and counts as a kill.
- When the test JVMs cannot start, or cannot load the classes and discover the tests within 60 s, for 3 mutants in a row, the task fails with that message and writes no report.
- A baseline that exits the JVM fails the task with `the test JVM exited with code 7 on the original classes`, or `Forked test JVM failed (exit code 3) while running the baseline: <exception>: <message>` when MutKt's code failed.

| Status | Meaning | Score |
|---|---|---|
| KILLED | A test failed, see above | detected |
| SURVIVED | Every test that ran passed | not detected |
| TIMEOUT | The tests did not finish within the mutant's deadline, nor on a rerun with twice that deadline ([why it counts](#why-does-timeout-count-as-detected)) | detected |
| NO_COVERAGE | No test reaches the mutated code, so none ran against it; also when `includeTags`, `includeTests` or `engines` leave no test that reaches it | not detected |
| ERROR | The mutant could not be loaded or run (a `VerifyError`, a child JVM that died before the tests started), or its killing test also fails on the original classes (`<name> killed the mutant but also fails on the original classes when run alone, so the kill is not trusted`) | left out |

Score = (KILLED + TIMEOUT) / (all mutants − ERROR).

When the selection leaves no test at all in a module that has test classes, the task fails with `No test ran in the baseline, so no mutant was scored` and the cause: the `includeTests`/`excludeTests` globs that leave out every class, or `engines` that found no test (it names the engines the test runtime classpath registers). A module without test classes logs `No test classes, nothing to analyse` and writes no report, so the plugin can be applied to every subproject.

## Which tests run against a mutant?

The baseline run ([flaky tests](#what-about-flaky-tests)) records which test classes reach each mutated instruction. A mutant then runs only those classes, in the order the baseline ran them, and one that no test class reaches is NO_COVERAGE without a run. Coverage says a test executed the code, not that it checked the result: a test that reaches a mutant but never checks its effect still yields SURVIVED.

Some mutants run every selected test instead:

- one whose code was reached outside any test class (while JUnit discovered the tests, for instance);
- one in a `lazy { }` of an object, a companion object or a top-level property (it runs once, under whichever test class reads it first);
- one in a class that cannot be instrumented (an interface compiled for Java 7 or older, a method near the JVM size limit or past ASM's frame computation limit).

Such a mutant is still NO_COVERAGE, without a run, when no test and no engine start entered its class in the baseline, or, for such a `lazy`, when the baseline never ran its body.

**Code a cache runs once.** Apart from that `lazy`, MutKt cannot tell that code ran once and later tests only read its result: a `getOrPut` or `computeIfAbsent` cache, or a field filled on first use, in an object, a companion object or a shared instance. The baseline runs every test class in one JVM, so only the first test that fills the cache is recorded as reaching that code. A mutant of it then runs that test alone, and SURVIVED is false when only a later test checks the result: with `ATest` calling `Sums.get()` without an assertion and `BTest` asserting on it, a mutant of the sum survives against `ATest` although `BTest` fails on it. To get the right result, have each test that checks cached values start from an empty cache (clear it in `@BeforeEach`), so the baseline records each of them.

If the tests fail on the instrumented classes but pass on the original ones (a timing-sensitive test the probes slow past its limit), the test classes that failed take no part in the run. The run warns once, `These test classes fail on the probed classes but pass on the original classes (…), so no mutant runs them and coverage comes from the other test classes:`, and lists each with its first failure and the first lines of its stack trace. None of their failures counts as a kill, and a mutant only those classes reached is ERROR with the reason `reached only by test classes left out after failing in the baseline: <classes>`, so it stays out of the score, the survivors and the survivor baseline (if every mutant ends this way there is no score, as when all are ERROR). Leave such a class out for good with `excludeTests`. When the failures cannot be pinned on test classes (the probed run timed out, could not run, or a test JVM died) or every class failed, the run warns `The baseline on probed classes failed (<cause>); running every mutant against the whole suite` and goes on without coverage.

## Why does TIMEOUT count as detected?

A mutant that makes a test run past the deadline usually turned a loop or a recursion endless: the tests noticed a change, they just never finished. A TIMEOUT is confirmed before it counts, because a busy machine or a tight deadline can also stop tests that would have finished.

- **Deadline.** Per mutant, from the start of the tests (after class loading): 4 times the sum of how long the mutant's test classes ran on the original classes and the time of the baseline's longest test class, plus 4 s. The longest class allows for class loading and shared set-up (a Spring context) that every mutant's run pays again. A mutant that runs the whole suite gets 4 times the whole suite's time plus 4 s. A child JVM that passes it is killed and replaced.
- **Bound.** An explicit `timeoutMs` caps the deadline. Left unset, 60 s is only a floor and the bound grows with the tests, up to 10 minutes.
- **Confirmation.** The mutant runs once more, with the same tests, in a new test JVM, with twice its deadline, at most the bound (and at the bound again when the first run already had it). If the tests pass, the mutant is SURVIVED. If a test fails, it is KILLED by that test (confirmed like any other kill, see [flaky tests](#what-about-flaky-tests)). Only a second timeout keeps it TIMEOUT. A rerun whose test JVM does not start makes the mutant ERROR with that cause. A real hang costs one more run of up to twice its deadline.

Each TIMEOUT's `statusReason` in the JSON and HTML reports gives both deadlines and where the first came from:

- `Timed out twice, after 12.4 s (4 x 2.4 s of covering tests, set-up and warm-up + 4 s) and after 24.8 s on a rerun`: set by the baseline (`of the whole suite` for a mutant that ran every test class).
- `Timed out twice, after 60.0 s (capped at timeoutMs = 60 s, configured) and after 60.0 s on a rerun`: cut by a `timeoutMs` the build sets.
- `capped at 600 s, the most a default timeoutMs allows`: cut by the bound of an unset `timeoutMs`. The JSON `config.timeoutMs` (the bound the run used) and `config.timeoutSource` say the same.

A timeout far above the tests' own time is likely a real hang; one capped at `timeoutMs` may be a slow kill. The console score line counts them apart from the kills: `Score: 87.5% (13 killed, 1 timed out)`.

**Many TIMEOUTs.** The suite is too slow for the deadline. When `timeoutMs` cut it, the run warns with `Per-mutant deadline capped at timeoutMs` and names the value to set. Raise `timeoutMs` or lower `threads`: deadlines scale from a baseline run alone, so `threads` above the core count can cause false TIMEOUTs. The rerun clears a short stall, but a machine busy through both runs can still inflate the score.

**Explicit `timeoutMs` shorter than the tests.** A mutant whose selected tests (with their set-up, not the warm-up that only widens the deadline) take `timeoutMs` or longer on the original classes would time out whatever the mutation does, so it is not run: it ends ERROR with `deadline capped below the tests' baseline time (timeoutMs = 120 s, tests need about 200 s)` and stays out of the score. When that holds for every mutant that could run (NO_COVERAGE mutants are left out of the check) the task fails after writing the report, naming the `timeoutMs` that fits.

**Baseline deadline.** 5 times an explicit `timeoutMs` (its JVM starts cold), 30 minutes when `timeoutMs` is unset, so a suite that takes more than 5 minutes needs no setting. The task logs `MutKt baseline: tests still running after 3 min` each minute.

## What about flaky tests?

Before any mutant, MutKt runs the selected tests once on the original classes. If anything fails there, the task fails with `The tests fail on the original classes, so no mutant was scored` and writes no report (it removes the last run's, so none looks current), so a red suite can never count as kills. The first failure of each failing test class, with its stack trace (at most 40 frames per exception, with its `Caused by` chain and suppressed exceptions), goes to `build/reports/mutkt/baseline-failures.txt`, and the error ends with `Stack traces: <path>`. A test that fails only in the coverage run on the instrumented classes does not stop the task: its class is left out ([above](#which-tests-run-against-a-mutant)).

That baseline runs once, so it does not catch flakiness. Instead, kills are confirmed:

1. The first time a test class kills a mutant, it runs once more, whole, on the original classes, in a new test JVM, so nothing the mutant's run left behind (a server bound to a fixed port, a running thread, a system property) can fail it.
2. If it passes there, its kills count.
3. If it fails, the tests of it that the mutant ran (the methods selected for it) rerun the same way and decide, so a method the mutant never ran cannot condemn its kill. If they fail too, that mutant and every later one they kill are ERROR with `<name> killed the mutant but also fails on the original classes when run alone, so the kill is not trusted`, and are left out of the score.

Each class, and each such set of methods, is confirmed at most once per run. A kill by a JVM exit names no test class and is not rerun. This catches a test that fails alone or fails every time, not every intermittent flake: one that passes its single confirmation by luck keeps its kills. Tag known flaky tests and leave them out:

```kotlin
mutkt { excludeTags.add("flaky") }
```

**Shared state and `threads`.** The child JVMs run at the same time on the same machine. Each gets its own `java.io.tmpdir`, but they share the working directory, any fixed path (a storage directory hard-coded as `/tmp/<name>`), fixed ports and databases. A test that clears or counts files there fails while another child runs it, and a clash can make a mutant look killed by a test that only collided with a sibling run. The `test` task runs one test JVM unless `maxParallelForks` says otherwise, so the same suite passes there. Run one child at a time with `mutkt { threads = 1 }`, or give each JVM its own location: a path under `System.getProperty("java.io.tmpdir")`, or a JUnit `@TempDir`.

**Time limits under load.** The confirmation runs alone, so a test whose time limit fails only while other mutants run would pass it. A kill whose failure names a time limit (a `timeout`, `timed out`, `did not complete within` or `is not completing` message or exception name, as from `@Timeout`, `assertTimeout`, `withTimeout`, `runTest` or Awaitility) is therefore decided by the mutant run again, alone: tests that pass make it SURVIVED, and a failure or a run past the deadline keeps it KILLED. A test that measures time itself (`assertTrue(elapsed < 100)`) is not recognised and can read as a kill under load; give it a wider limit, tag it out, or set `threads = 1`.

A kill is confirmed while no other mutant run is active (each confirmation waits until the longest active sibling run ends, up to its deadline or a TIMEOUT rerun, and no new mutant starts meanwhile), so such interference does not make a real kill flaky; only a test that fails on the original classes even when it runs alone is ERROR with that cause.

## Equivalent mutants

Some mutants cannot change behavior (`x * 1` to `x / 1`), so no test can kill them. MutKt does not detect them; [operators.md](operators.md) lists the known cases per operator. To skip code where they appear, annotate it:

```kotlin
@SuppressMutations(operators = ["arithmetic"], reason = "multiplying by 1 keeps the call sites uniform")
fun scale(x: Int): Int = x * 1
```

The annotation is `com.github.rodrigotimoteo.mutkt.annotations.SuppressMutations` from `io.github.rodrigotimoteo:mutkt-annotations` (`compileOnly` is enough: MutKt reads it from the bytecode). It applies to a class or a function, and to the lambdas and classes declared inside it. Without `operators` it suppresses every operator. An unknown operator id fails the run when the annotation is on a targeted class or on code enclosing one; elsewhere it is ignored. `excludedClasses` and `excludedMethods` ([dsl.md](dsl.md#class-globs)) skip code by name instead.

To skip one line, end it with `// mutkt:ignore` or `// mutkt:ignore(arithmetic: reason)`; the syntax and its limits are in [operators.md](operators.md#ignoring-a-line). For code that cannot take a comment (generated or shared files), list the mutants in `mutkt-exclusions.txt`: see [Exclusion file](operators.md#exclusion-file). A source file marked with the JDK's or Jakarta's `@Generated` is skipped whole: see [Sources marked @Generated](operators.md#sources-marked-generated).

**Logging branches.** Code that only serves logging is skipped by default: the message lambda of `log.info { ... }`, the lambda of an inline logging helper, and a guard whose block only builds a message and makes log calls (`if (x < 0) log.warn("...")`), for slf4j, `android.util.Log`, Timber, kotlin-logging and `java.util.logging`. `logFunctions` adds your own loggers ([operators](operators.md#log-only-code), [dsl.md](dsl.md#settings)). What the filter keeps is code that also does other work, such as a guard that counts or calls other code: test the effect, or annotate the function with `@SuppressMutations`.

## Why is there no mutant for the getter of my property?

kotlinc writes the getter and setter of a property that is only a field (`val label: String`, `var open = false`, a constructor property, a data class's) and the accessors of a delegated one (`by lazy`, `by mutableStateOf`), and MutKt skips them like any generated member: a mutant of `return field` says nothing about your code. The default value itself is in the constructor, which MutKt never mutates. A getter you write with a body (`get() = n + 1`, `get() = _items`) is code of yours and keeps its mutants; the skipped accessors are counted as `property accessors` in the summary.

## Where are the mutants of my `inline` functions?

In the callers. kotlinc copies an `inline fun` into each call site, so MutKt skips the function's own method (no test reaches it, and its mutants would survive for that reason) and mutates each caller's copy, reported at the function's line, or at the call when the function is in another file: a function called from three places has up to three mutants per site, grouped into one line in the console and Markdown reports (the score counts each). A survivor there means the tests that run that caller do not pin that behaviour. Library inline functions (`map`, `filter`, `let`, `use`) are not mutated, only the lambdas you pass to them. A function nothing in the module calls has no mutant. See [operators](operators.md#inline-functions-of-the-project).

## Why is code a passing test calls NO_COVERAGE?

Coverage records the code that runs, not the code a test mentions. A test that hands its code to a library, such as a lambda or composable passed to a screenshot or snapshot capture, reaches it only if the library calls it. Tests that call the code directly (a Compose rule's `setContent`, for instance) are not affected.

**Every mutant NO_COVERAGE.** When tests ran in the baseline but none reached any mutant, the task still writes the report and the score is 0%, and it warns `No test reached any of the N mutants, so all are NO_COVERAGE and the score is 0%`. The usual cause is a module whose only tests are a template's `ExampleUnitTest` (`assertEquals(4, 2 + 2)`) or whose real tests live in another module; `targetClasses` that name other code than the tests call, or a test selection that leaves the useful classes out, give the same result. A run in which no test runs at all fails instead ([No test ran in the baseline](dsl.md#baseline)).

**Roborazzi.** `captureRoboImage { }` returns before composing its content unless a record, verify or compare run is active, so a component test through it passes without running the component. Its mutants are NO_COVERAGE, with the test class absent from their `coveredBy` (and from the JSON report's `testFiles`). Roborazzi's Gradle plugin sets `roborazzi.test.record`, `roborazzi.test.verify` and `roborazzi.test.compare` only for a run of its own tasks, so the `mutkt` task does not get them. Set one on the Test task that `testTask` names:

```kotlin
tasks.withType<Test>().configureEach { systemProperty("roborazzi.test.compare", "true") }
```

Compare mode writes no reference images and does not fail on a difference. When compare fails because the reference images in the checkout are Git LFS pointers, not images, set `roborazzi.test.record` instead.

**Same line, other code.** Coverage is recorded per bytecode instruction, not per line, so a NO_COVERAGE mutant can sit on a line that ran: an untaken branch, a lazy default or a catch block shares its line with code that did. When a test reached another mutant on the same line (one with a nonempty `coveredBy`), its `statusReason` reads `No test ran the branch or call this mutant changes; other code on this line did run`; otherwise `No test ran this code: add a test that calls it`. The status is NO_COVERAGE either way.

**A getter nobody called.** A NO_COVERAGE mutant in a property's getter (`getName`, `isReady`, a data class's `componentN`) on a line where a test reached another mutant reads `No test called this property getter (the declaration line ran, the getter did not)`. The line of a constructor parameter or an initializer runs whenever the object is built, but the getter is a separate method: a mock, a direct field access inside the class or a generated `equals` or `toString` read the field without calling it. Add a test that reads the property through the getter. The name decides, so a method named `isValid()` with a real body on such a line reads the same.

**Survivors of skipped tests.** A test an assumption (`assumeTrue`) cuts short checks nothing and is not a kill. A mutant that makes every selected test skip (an assumption, or an `@EnabledIf` condition, that calls the mutated code) is SURVIVED with the reason `Every test selected for this mutant was skipped or disabled`, and is not kept in the [result history](dsl.md#result-history): the tests ran on the original classes, so the mutant is what stopped them. That holds only when the baseline cut short no test of a covering class (any class, when the mutant runs the whole suite). Otherwise the code counts as untested: the mutant is NO_COVERAGE, names the classes that reach it and says how many tests were skipped. A survivor whose covering classes had skipped tests, in the baseline or against the mutant, says so (`no test in FooTest failed; 2 tests skipped (assumption failed)`), is not kept in the result history either, and the console summary counts those of the baseline. A NO_COVERAGE mutant says skipped tests might have reached it when coverage is unknown. `@Disabled` tests are not counted. When a class's tests are gated on a property or a file (an APK, a credential) that the run does not provide, its survivors can only be killed with it set on the Test task that `testTask` names.

## Why are TestKit and spawned-JVM tests not counted?

A test that runs the code in another JVM does not reach the mutants. Gradle TestKit (`GradleRunner`) runs the build in a separate Gradle daemon, and a test that starts a process (a `java` command, a Docker container, an instrumentation test on a device) runs its code there. MutKt loads the mutated classes only in its own child JVMs, so that code runs the original classes and the coverage recorded in the child JVMs never sees it. A mutant that no in-process test reaches is NO_COVERAGE with the reason `No test ran this code: add a test that calls it`, even when an out-of-process test runs its code.

- Test the logic in-process: for a Gradle plugin, `ProjectBuilder.builder().build()` gives a project inside the test JVM. Apply the plugin to it and check its tasks and extensions there.
- Keep the TestKit or container tests for end-to-end behaviour, and leave them out with `excludeTests` or `excludeTags` when they fail in the baseline.
- `targetClasses` or `excludedClasses` skip code that only out-of-process tests run (a task action, a container entry point), so it yields no mutants.
- Mark such code with `@SuppressMutations` and a `reason` ([Equivalent mutants](#equivalent-mutants)).

`@QuarkusTest` is not supported for the same reason: Quarkus starts the application in its own class loader, built from the build's class directories, so those tests run the original classes and every mutant they reach would survive. Tag them and leave them out with `excludeTags`; plain unit tests in a Quarkus project run as usual.

## Why do tests pass with the test task but fail in MutKt?

MutKt runs the tests in its own child JVMs, not through the `test` task (or the Test task `testTask` names, [dsl.md](dsl.md#test-task)). Each child copies the task's JVM arguments (coverage agents excepted), system properties, environment variables, working directory and Java launcher, and uses its classpath in the task's order. The main and test classes come from MutKt's copies, each standing where the first of its directories or jars was on that classpath (on Android, just before the jar of main classes AGP builds for the unit tests; first when the classes are not on it at all), so classes and resources, such as Robolectric's `robolectric.properties`, resolve as in the `test` task.

**Differences to check:**

- **Not copied.** `forkEvery`: a child runs every selected test class of a run in the same JVM, and the baseline runs the whole selected suite in one JVM, so classes that pass only because the task restarts its JVM every N classes can fail. `maxParallelForks`: `threads` sets how many children run at once, one per worker thread, each serving one mutant at a time; a child is reused for the next mutant (Robolectric gets a fresh one per run); tests that share a fixed path, port or database fail each other ([flaky tests](#what-about-flaky-tests)). A variable the task removes from its `environment` stays set in the children, which inherit the Gradle daemon's. `--tests`: only the task's `filter { }` patterns and its `include`/`exclude` class-file patterns select tests, then `includeTests` and `excludeTests` ([dsl.md](dsl.md#test-classes)); leave other classes out with `excludeTests`.
- **Engines.** The task's `includeEngines` and `excludeEngines` are not read: with `engines` unset, MutKt runs every engine on the test runtime classpath that it has an id for ([dsl.md](dsl.md#engines)), also one the task leaves out. Set the ones to run: `mutkt { engines = setOf("junit-jupiter") }`.
- **Heap.** A `test` task that sets no heap (`maxHeapSize`, or `-Xmx` in `jvmArgs`) runs with Gradle's default of 512 MB, which `allJvmArgs` leaves out; the children get the same `-Xmx512m`. Each child has its own heap, so `threads` children use up to `threads` times that: lower `threads` on a small machine.
- **Other Test tasks.** When `test` does not run the tests itself but depends on other Test tasks that do (one per database, each with its own system properties and JDBC driver), the children get none of those settings and the baseline fails. Set `testTask` to one of them: `mutkt { testTask = "testH2" }` ([dsl.md](dsl.md#test-task)).
- **Task dependencies.** `mutkt` runs the tasks the Test task depends on (its `dependsOn` and the producers of its inputs), so a file a task generates for the tests, or a local repository a task publishes to, is there before the baseline. Test tasks it depends on directly do not run, and the finalizers (`finalizedBy`) of the tasks that do run run too. A file the tests read that no such task produces (one written by a `doFirst` of the Test task itself) is missing in the children: move that work to a task of its own and make the Test task depend on it.
- **System properties set in a `doFirst`.** The children copy what the Test task holds when `mutkt` runs: `systemProperty`, `systemProperties`, `jvmArgs` and what its `jvmArgumentProviders` return, as in `allJvmArgs`. A `doFirst` (or `doLast`) action of the Test task, which a plugin may use to add properties such as `roborazzi.*`, runs only with the task, and `mutkt` does not run it, so those properties are missing in the children and the baseline can fail. Set them when the build is configured (`tasks.named("test") { systemProperty("roborazzi.test.record", "false") }`, or an argument provider) instead. `./gradlew mutkt --info` lists the properties that were forwarded, by name, as `JVM argument: -Dkey=…` lines.
- **Thread ids.** A test that compares a thread id by identity (`assertSame(Long.valueOf(id), event.threadId)`) is fragile: `Thread.getId()` boxes to a cached `Long` only up to 127, and a test thread's id is the count of threads the JVM created before it. Each mutant run starts its own worker thread and a child serves many runs, so the id passes 127 after about a hundred runs; the `test` task has a small id only because its worker thread is created early. Compare ids with `assertEquals`, or leave the test out with `excludeTests`.
- **System class loader.** A child's system class loader holds only MutKt's jars ([ADR 0014](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0014-child-system-class-loader.md)). It finds the project's classes and resources as resources (`ClassLoader.getSystemResource`, `getSystemResourceAsStream`, `getSystemResources`, and so ASM's `ClassReader(String)`), a mutated class as its mutated bytes; a resource in both the project and MutKt's jars reads as the project's copy. It hides the project's `META-INF/services` files, and `ClassLoader.getSystemClassLoader().loadClass` of a project class fails, since each run loads the project's classes in a class loader of its own. So a test fails in the baseline when it scans the system loader and loads what it finds (Guava's `ClassPath.from(ClassLoader.getSystemClassLoader())` followed by `ClassInfo.load()`: the loader is a `URLClassLoader` over MutKt's jars, which Guava lists instead of `java.class.path`), or when a library redefines the project's classes through it (Byte Buddy's `ClassReloadingStrategy.fromInstalledAgent()` redefines only the classes that loader initiated and defines a copy of any other, which fails with `NoClassDefFoundError` on the first project type it names). Leave such tests out with `excludeTests`. A `-Djava.system.class.loader` on the `test` task (the IntelliJ Platform's `PathClassLoader`) is not forwarded, since the children need their own; nor is the IntelliJ Platform's `-javaagent:…/coroutines-javaagent.jar`, whose Premain class lives in the project's `kotlinx-coroutines-core`, which a child cannot load at startup.
- **`java.class.path`.** It lists the same classpath, the copies in place of the class directories, and during a mutant run a directory holding the mutated class comes first, so a test that starts a JVM with `-cp` from it runs the project's classes, the mutant included. It does not change what the system class loader loads.
- **Context class loader.** The JUnit Platform finds its engines through the thread's context class loader, so MutKt sets it to the run's class loader before it discovers or runs each test class and restores it after.
- **Classpath from the class loader.** Annotation processor test libraries (Google compile-testing, `room-compiler-processing-testing`) read the compile classpath from the test's class loader chain. Every loader in it below the platform one is a `URLClassLoader`, and their URLs are the classpath above, without the mutated class's directory: code compiled against that classpath sees the original class files. A test that runs kapt itself still fails in the baseline: kapt loads processors in a class loader whose parent is the system class loader, which loads no project or test dependency class (above), so the processor gets a second copy of the test library. With `room-compiler-processing-testing` (`runProcessorTest`, `runKaptTest`) the failure reads `[kapt] Can't load annotation processor class …TestDelegateProcessor$KaptTestDelegateAP0: Required value was null`; its `runKspTest` and `runJavaProcessorTest` pass. Leave the kapt tests out with `excludeTests`.
- **Output.** A child's stdout and stderr are plain output (MutKt talks to it over a loopback socket), so JVM log flags such as `-verbose:gc` or `-Xlog` to stdout, and native code that writes there, do not disturb it.

**Compare the two JVMs.** When the baseline fails, it still runs every test class, and the error lists each failing class with its first failure (also when it then times out), so an environment problem shows up as a list of classes, not one name; `baseline-failures.txt`, named on the error's last line, holds each failure with its stack trace. Run `./gradlew mutkt --info`: the task logs `MutKt test JVM: <java>` with the working directory, the names of the environment variables the task sets or changes (a child starts from the Gradle daemon's environment, as the task's JVM does), each JVM argument and each classpath entry in search order, plus the directories it copied the classes from. Environment variables and system properties show their name only (`-Dkey=…`), since values may hold secrets; other JVM arguments appear in full. `./gradlew test --info` logs the `test` task's own command line.

## Which `-javaagent` arguments are forwarded?

The child JVMs copy the `test` task's JVM arguments, `-javaagent` included, except coverage agents: an agent whose jar name contains `jacoco`, `kover` or `intellij-coverage` is dropped, so coverage never records mutant runs or rewrites its data files. The IntelliJ Platform's `coroutines-javaagent.jar` is dropped too (`--info` lists what is left out). Other agents, such as a mocking library's, run in the child JVMs as they do in the `test` task. Every child JVM runs them, so an agent that writes one output file (JCov, an OpenTelemetry or Datadog agent) has each child write to it, and `-agentlib:jdwp` with a fixed port clashes when `threads` is above 1.

## Do mocking libraries work?

Yes, including inline mocking. Measured on JDK 17 and 21 with MockK 1.14 mocking a static method of a project class:

- Without a `-javaagent`, MockK attaches its agent at runtime in the child JVMs as in the `test` task (JDK 21 prints a dynamic agent loading warning).
- With the agent set on the `test` task and dynamic loading turned off (`jvmArgs '-XX:-EnableDynamicAgentLoading', '-javaagent:<byte-buddy-agent jar>'`), the agent is forwarded and the tests pass in both tasks. Mockito 5's `-javaagent:<mockito-core jar>` setup is forwarded the same way (not measured).

## Does Kotest work?

Yes, with the Kotest engine on the test runtime classpath: `engines`, unset, selects it next to Jupiter, and a run warns when Kotest specs are in the test classes but `engines` leaves Kotest out. Every run gets a fresh class loader, so Kotest would scan the whole classpath for its project config and `@AutoScan` extensions in every run, which on a large classpath takes longer than the preparation limit. When Kotest is on the test runtime classpath, MutKt turns those scans off in its child JVMs (`kotest.framework.classpath.scanning.config.disable`, `kotest.framework.classpath.scanning.autoscan.disable`) and names the project config it finds among the test classes and the class directories of the test runtime classpath in `kotest.framework.config.fqn`.

- The config scan stays on when there are several project configs or a dependency jar has a class that refers to `AbstractProjectConfig` (a project config held by a dependency cannot be named).
- The `@AutoScan` scan stays on when a test class, class directory or dependency jar has an `@AutoScan` class.
- Kotest's own jars are not searched. A value the `test` task sets for one of these properties is kept.

## Do `suspend` tests work?

Not on JUnit 6 yet. Jupiter 6 runs a `suspend fun` test in a plain `test` task, but in a MutKt child it finds no such test (the run reads `NoTests`), because the Platform lives in MutKt's loader and the project's Kotlin in the run's, so the two `kotlin.Unit` differ. A mutant only such a test would kill then survives or reads NO_COVERAGE. Jupiter 5 never ran `suspend` tests, so nothing changes there. Wrap the body in `runBlocking { }` or `runTest { }` in a normal `fun`; the cause is in [ADR 0008](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0008-forked-jvm-pool.md).

## JUnit 4: "Cannot create Launcher without at least one TestEngine"

MutKt runs the tests through the JUnit Platform, and a JUnit 4 build (`useJUnit()`, AGP's default) has no Platform engine. On Android, unset `engines` then selects the vintage engine; elsewhere the task fails with `has JUnit 4: set engines = setOf("junit-vintage")`. Select the vintage engine:

```kotlin
mutkt { engines = setOf("junit-vintage") }
```

MutKt then adds `junit-vintage-engine`, of the JUnit version it ships with, to its test JVMs; `junit:junit` must be on the test runtime classpath. A project that already has a vintage engine there keeps its own. A project with its own `junit-platform-launcher` on the test runtime classpath runs on that Platform, which MutKt's engine may not match, so the task fails until you add `org.junit.vintage:junit-vintage-engine` of your JUnit Platform version to `testRuntimeOnly`.

## Does Robolectric work?

Yes, at the cost of one child JVM per mutant. A child JVM normally runs mutant after mutant, but Robolectric caches its sandbox, with the copy of each project class it instrumented, in JVM-wide statics it never resets, so a reused JVM would test the class it loaded first and give wrong counts. When the test runtime classpath has Robolectric (`org/robolectric/internal/SandboxManager.class`), every run gets a fresh child JVM, which pays the JVM and sandbox start-up each time.

**Baseline fails under Robolectric, the unit-test task passes.** Run `./gradlew mutkt --info`. With Robolectric on the test classpath, the first test JVM's `MutKt test JVM:` launch log ends with its `robolectric.*` system properties and the `robolectric.properties` files its class loader finds first for each package, each with its path and content: compare them with the unit-test task's.

**Not supported: the JUnit 5 Robolectric extension.** A project that runs Robolectric through `tech.apter.junit.jupiter.robolectric` fails in the baseline: the extension installs a launcher interceptor that allows one launcher session per class loader, and MutKt's launcher opens a session for each discover and execute (`IllegalStateException: interceptedClassLoader is already set`); with one session per run the baseline still fails, because Robolectric's application is null in the tests (etchdroid). Use JUnit 4 with `@RunWith(RobolectricTestRunner::class)` or `RobolectricTestRunner` through the vintage engine, or leave those classes out with `excludeTests`.

**Known issue.** On some Android apps, Robolectric tests that load Android resources fail in the baseline while they pass under the `test` task: a drawable resolves to a placeholder colour and the test fails with `Resources$NotFoundException: File (null) from resource ID …`. System properties, R ids, classpath order and state left between test classes are not the cause. The resource APK differs: a plugin that wires resources only when a Test task is in the task graph builds placeholders when `mutkt` runs alone, as `mutkt` leaves Test tasks out of the graph. Request the unit-test task in the same invocation, `./gradlew :app:testDebugUnitTest --tests '*SomeTest' :app:mutkt` ([Android](ANDROID.md#troubleshooting)); the failure message lists the resource APKs with their sizes and whether a Test task was in the graph. Otherwise leave those classes out with `excludeTests`, or choose the classes to run with `includeTests` ([dsl.md](dsl.md#test-classes)). When you report it, attach `baseline-failures.txt` and the `--info` launch log.

## Do Koin, Spring Boot and other global test contexts work?

Yes. Each run loads the dependency jars again in its own class loader, so a library's JVM-wide statics start empty in every run: a Koin `GlobalContext` started by `startKoin` with no `stopKoin`, or Spring's test context cache, never hands a later mutant the classes of an earlier one. Plain JVM statics outside that loader (system properties, security providers) do carry over within a child JVM; Robolectric is the known case and gets a fresh JVM per run ([above](#does-robolectric-work)).

**Spring Boot.** Slice tests and full `@SpringBootTest` both work. A mutated class that is a bean is rebuilt with the context of its own run, and a context cannot be reused across mutants, because the mutated class is defined inside the loader of its own run.

- **Cost.** The application context starts again for every mutant. Measured on three open-source Spring Boot projects, context start-up was about half of a mutant's time (46% to 57% where Spring's test framework starts it), the test bodies about a quarter, and child start, class loading and discovery 2% to 6%.
- **Fresh JVMs.** On the three projects every run on a reused child left the project's loader reachable, which marks the child dirty. Every kill from such a run is run once more on a fresh JVM, which counts. That costs time, not correctness: statuses were identical on reused and fresh JVMs. After 5 such runs in a row whose mean time is at least a cold start, MutKt stops reusing test JVMs and runs each mutant on a fresh one (`--info` shows the notice), so the second run is gone: spring-petclinic-kotlin took 26% less wall time.
- **Fixed ports.** With `server.port=8080` or `webEnvironment = DEFINED_PORT`, a later run can fail with `address already in use` while the earlier run's server threads still live. Use `RANDOM_PORT` (or `server.port=0`) in tests. Such a failure is a kill by exception, which says little about the tests; a kill from a dirty child is run again on a fresh JVM, where the port is free.
- **Shorter runs.** `spring.main.lazy-initialization=true` can shorten context start-up when the tests need few beans: set it as a system property or JVM argument on the mutants' [Test task](dsl.md#test-task). Narrow the work with `includeTests` ([dsl](dsl.md#test-classes)), `targetClasses` ([dsl](dsl.md#class-globs)), [`since`](dsl.md#changed-classes-only), `samplePercent` and `timeBudgetMinutes` ([dsl](dsl.md#sampling-and-time-budget)).

JDBC drivers are one such JDK static that MutKt handles: `java.sql.DriverManager` reads the drivers' `META-INF/services/java.sql.Driver` files once per JVM and gives a caller only the drivers its class loader can see, so a later run's `getDriver` or `getConnection` (as connection pools such as HikariCP call it with just a `jdbcUrl`) would fail with `No suitable driver`. The first run in a child JVM leaves the lookup to DriverManager; each later run loads the drivers its classpath declares in service files before its tests and deregisters them after. A driver that cannot load is named in the `--info` log. A driver named only in the `jdbc.drivers` system property, without a service file, is not found; load it with `Class.forName` or set the pool's `driverClassName`.

## Why was a class skipped?

MutKt recomputes the stack frames of every class it mutates, which needs the supertypes of the types its branches join. It finds them in the test runtime classpath, the main compile classpath (so `compileOnly` types resolve) and the JDK running Gradle. A type missing from all of them, such as a JDK class newer than the Gradle JVM, makes MutKt skip that class: the build log shows `Skipped <class>: cannot resolve <type> to compute stack frames`, and the class has no mutants in the reports. Every other class is still analysed. Running Gradle on the same JDK as the tests avoids this.

ASM also caps the work of computing one method's frames. A method with very many local variables and branches, as generated code can have, passes the cap although the JVM runs it: the build log shows `Skipped <class>: Too many operations` (or `Too many allocated bytes`), and the class is skipped the same way. `excludedClasses` ([dsl](dsl.md#class-globs)) leaves it out without the message.

A class whose bytecode ASM itself cannot read, such as a jump past the end of the method, is skipped the same way: the build log shows `Skipped <class>: <exception>: <message> (at <ASM frame>)`. Please report it with the class if you can share it. A failure in MutKt's own code (an unreadable SMAP, a broken operator, duplicate class names) still ends the run. At the end of the run the log lists the skipped classes (the first ten), and a run in which every target class is skipped fails with one message instead of writing empty reports.

## Why was a mutant skipped as too large?

The JVM limits a method to 65535 bytes of code and a class to 65535 constant pool entries. A mutation that adds bytes to a method or class already at a limit cannot be written: the build log shows `Skipped a <operator> mutant of <class>: Method too large: …` (or `Class too large: …`), and that mutant is in no report and not scored. The other mutants of the class still run.

## Android: "MutKt cannot load the Android Gradle plugin's classes"

MutKt compiles against AGP but does not ship it, so its class loader must see the one your build uses. That holds when AGP is declared in the same `plugins { }` block as MutKt or in a parent project's, for example both in the root with `apply false` ([ANDROID.md](ANDROID.md)). AGP declared only in a module below the one that declares MutKt fails with this message, as does MutKt added from an init script to a module whose own `plugins { }` block declares AGP: apply MutKt in that block, or declare AGP in the root with `apply false`.

## Android: "variant 'release' has no unit tests"

AGP 9 turns on `android.onlyEnableUnitTestForTheTestedBuildType` by default, so only the tested build type (`debug`) has unit tests. To mutate against another build type's tests, add `android.onlyEnableUnitTestForTheTestedBuildType=false` to `gradle.properties`. The message lists the variants that have unit tests; a variant disabled with `enableUnitTest = false` is left out of it too.

## Android: can MutKt run instrumented tests?

No. MutKt runs a variant's local unit tests (`src/test`, on the JVM, Robolectric included). Instrumented tests (`src/androidTest`, `connectedAndroidTest`) need a device or an emulator, and running them per mutant means one APK install per mutant. See [ADR 0012](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0012-android-instrumented-tests.md) for the cost estimate and what would reopen it.

## Android: why are R, BuildConfig or binding classes not mutated?

An Android module starts `excludedClasses` with globs for the classes the build generates (R, BR, BuildConfig, Hilt, Dagger, view and data binding, Compose). The globs go by name, so a class of yours that fits one is skipped too: `**.R`, `**.BR` and `**.BuildConfig` match any class with that simple name, `**.*_*Factory` any class with an underscore that ends in `Factory`, and `**.databinding.*Binding*Impl` such a class in any `databinding` package. `excludedClasses = [...]` replaces the globs; [dsl.md](dsl.md#android-generated-classes) lists them all.

## Gradle dependency locking or verification fails after applying the plugin

A build that locks its dependencies (`dependencyLocking`, `gradle.lockfile`) or verifies them (`gradle/verification-metadata.xml`) rejects the plugin and its artifacts until they are recorded: the build fails with `Resolved 'io.github.rodrigotimoteo:mutkt-core:<version>' which is not part of the dependency lock state` or `Dependency verification failed for configuration 'classpath'`. This is Gradle's check, not MutKt's. Update the lock state (`./gradlew dependencies --write-locks`) and the verification metadata (`./gradlew --write-verification-metadata sha256 help`) once after adding the plugin, and again after each MutKt upgrade.

## Where are the reports, and why is there no output?

`build/reports/mutkt/` of the project (of each module, on Android too) holds `mutation-report.html`, `mutation-report.json` (Stryker schema), `mutation-report.sarif` (SARIF 2.1.0), `mutation-report.md` (for a pull request comment), `mutkt.txt` and `timings.json` ([phase times](json-schema.md#timingsjson)). An up-to-date run prints nothing: the reports from the last run are still there. `reports.console = false` keeps the summary out of the build log; the files are written on every run that gets past the baseline. A run whose baseline fails writes only `baseline-failures.txt` there ([flaky tests](#what-about-flaky-tests)).

## Does MutKt work with isolated projects?

Yes. The plugin reads only its own project's state and hands the dependencies of the Test task to Gradle to resolve, so `org.gradle.isolated-projects=true` (`org.gradle.unsafe.isolated-projects` on Gradle 8) works with the plugin applied to any number of projects. The tasks the Test task declares with `dependsOn`, and the producers of its input files, run before `mutkt`; the Test tasks it declares do not, but a Test task that only produces an input file of the `test` task does.

## How do I run MutKt on a very large module?

Set `samplePercent` and `timeBudgetMinutes` ([dsl.md](dsl.md#sampling-and-time-budget)). `samplePercent = 20` runs a fixed fifth of the mutants (the same ones on every run of the same code), and `timeBudgetMinutes = 20` stops starting new mutants after 20 minutes, with the mutants taken one class at a time in turn so a partial run covers the module evenly. Mutants left out or not started are counted in the summary (`Sample: 20% of 1331 mutants`, `Time budget of 20 min spent: 640 of 1331 mutants evaluated`), are in no result and not in the score. Results are kept in the [history](dsl.md#result-history), so the next run with a bigger sample or budget only runs what is new.

## Why doesn't `check` run it?

A run executes the test suite once per mutant, which is too slow for every build. Opt in with `tasks.check { dependsOn("mutkt") }`.
