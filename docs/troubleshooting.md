# Troubleshooting

Symptom, cause and fix, from failures met on public projects. To look up an error message, see [errors and exit codes](errors.md).

Start with `./gradlew mutkt --info`: it logs the first test JVM's java, working directory, arguments and classpath, to compare with `./gradlew test --info`. A failed baseline writes `build/reports/mutkt/baseline-failures.txt`.

## Engines and tests not found

| Symptom | Cause | Fix |
|---|---|---|
| `Cannot create Launcher without at least one TestEngine`, or `registers no JUnit Platform engine` | JUnit 4 build without a Platform engine | [`engines = setOf("junit-vintage")`](faq.md#junit-4-cannot-create-launcher-without-at-least-one-testengine) |
| `No test ran in the baseline` | `engines`, tags, globs or the Test task's filter leave no test | [The message names which](dsl.md#baseline) |
| 0.6.1: Kotest or JUnit 4 tests are ignored | 0.6.1 runs only `junit-jupiter` unless `engines` says otherwise | Set [`engines`](dsl.md#engines) to the engines you use |
| An engine the `test` task excludes runs and fails | `includeEngines`/`excludeEngines` are not read | Set `engines` |

## Tests pass in the test task but fail in MutKt

| Symptom | Cause | Fix |
|---|---|---|
| Failures that need a property, file or JVM restart | Set in a `doFirst`, or relies on `forkEvery` | [What is and is not copied](faq.md#why-do-tests-pass-with-the-test-task-but-fail-in-mutkt) |
| Different failures from run to run | Tests share a path, port or database between parallel JVMs | [`threads = 1`](faq.md#what-about-flaky-tests) |
| `test` only depends on other Test tasks | MutKt reads `test`'s settings | [`testTask`](dsl.md#test-task) |

## Robolectric

| Symptom | Cause | Fix |
|---|---|---|
| `Resources$NotFoundException: File (null) from resource ID` | A plugin builds real resources only when a Test task is in the task graph | [Request the unit-test task too](ANDROID.md#troubleshooting) |
| Other baseline failure | Settings differ from the unit-test task's | [Compare the `robolectric.*` settings](faq.md#does-robolectric-work) |
| Runs are slow | One fresh JVM per mutant, by design | [Reduce the work](tuning.md#speed) |
| Screenshot-tested code is NO_COVERAGE | Roborazzi composes only in a record, verify or compare run | [Set a Roborazzi property](faq.md#why-is-code-a-passing-test-calls-no_coverage) |

## Forked test JVM limits

Mutants run in MutKt's own JVMs with isolated class loaders, which some tests notice.

| Symptom | Cause | Fix |
|---|---|---|
| `[kapt] Can't load annotation processor class` | A test runs kapt itself; the system class loader holds no project class | [Exclude the test](faq.md#why-do-tests-pass-with-the-test-task-but-fail-in-mutkt) |
| Classpath scan through the system class loader finds nothing, or Byte Buddy redefinition throws `NoClassDefFoundError` | Same | Exclude the test |
| TestKit, spawned processes, `@QuarkusTest`: mutants NO_COVERAGE or surviving | The code runs outside the child JVM | [Test in-process](faq.md#why-are-testkit-and-spawned-jvm-tests-not-counted) |
| `killed by signal 9`, `ran out of memory` | Too much memory in use | [Heap and threads](tuning.md#memory) |

## IntelliJ Platform plugins

| Symptom | Cause | Fix |
|---|---|---|
| `The test JVM arguments set java.system.class.loader`, or the child JVM does not start with `coroutines-javaagent.jar` | The IntelliJ Platform Gradle plugin adds both to the `test` task | Fixed in 0.7.0, which leaves both out |
| `Class <path> is in both` for instrumented and plain test classes | `instrumentTestCode` copies the test classes | Identical copies are accepted since 0.7.0 |

## Results that look wrong

| Symptom | Cause | Fix |
|---|---|---|
| `Mutants: 0` | `targetClasses` matches no class, or only code without sites | [Read the warning](dsl.md#class-globs); `*` stays within one package, `**` crosses them |
| A class has no mutants and the log says `Skipped <class>` | A type cannot be resolved, or a method is too complex | [Why a class is skipped](faq.md#why-was-a-class-skipped) |
| Code you test is NO_COVERAGE | The test does not run it | [Why](faq.md#why-is-code-a-passing-test-calls-no_coverage) |
| Many TIMEOUTs | Slow suite or busy machine | [Timeouts](tuning.md#timeouts) |
| Nothing printed | The task was up to date, or `reports.console = false` | [Where the reports are](faq.md#where-are-the-reports-and-why-is-there-no-output) |

Still stuck: [open an issue](https://github.com/rodrigotimoteo/mutkt/issues) with the message, `baseline-failures.txt` and the `--info` launch log (check them for secrets first).
