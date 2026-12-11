# What do I do with a survivor?

A survivor is a change to your code that every test that ran against it let pass. It does not say the code is wrong: it says no test would notice if the code did something else. This page shows how to read one (the wording is that of 0.7.0), what to do about it, and four real ones.

## Reading one

The console summary, the HTML report and `mutation-report.json` give the same facts for each survivor ([getting started](getting-started.md#run)):

```
line 42  negate-conditionals  ifeq -> ifne  covered by com.example.ParserTest
```

The console shows the change as bytecode (`ifeq -> ifne`). The same change in words is in `statusReason`, in the JSON report and in the HTML viewer.

- **The operator** names the kind of change; [operators](operators.md#examples) shows each one as source.
- **Covered by** lists the test classes, by qualified name, that ran this code. A SURVIVED mutant is covered: tests reach the line and do not check what it does. A NO_COVERAGE mutant has no such test, so there is nothing to strengthen yet: see [why a passing test can leave code uncovered](faq.md#why-is-code-a-passing-test-calls-no_coverage), or add one that calls the code.
- **`statusReason`** puts the change in words (the condition was inverted, the boundary moved, a value became null or zero), then `no test in com.example.FooTest failed` (`no test that ran failed` when the whole suite ran), then `Hint:` and what the tests do not check. Every operator with a hint adds one ([dsl](json-schema.md#statusreason)).

## Decide

1. **A test is missing or too weak.** The usual case. Add an assertion that fails for the mutant, as below.
2. **The change cannot alter behavior.** It is an equivalent mutant. No test can kill it: suppress it with `@SuppressMutations` and a reason ([FAQ](faq.md#equivalent-mutants)).
3. **You accept it for now.** Record it with `./gradlew mutktUpdateBaseline`, which stores the SURVIVED and the NO_COVERAGE mutants, and set `failOnNewSurvivors = true`, so only new survivors fail the build ([survivor baseline](dsl.md#survivor-baseline)).

To tell 1 from 2, write the mutant by hand: change the code the way the report says and ask whether any caller could see a different result. If one could, a test can check it.

## Four survivors

Each is from a run on a public Kotlin project with the default operators. The snippets are illustrative: they show the shape of the code, not its text. The operator and the covering test class are as the report names them.

### A boundary no test touches

[appintro](https://github.com/AppIntro/AppIntro), `LogHelper.kt`, operator `conditionals-boundary`, covered by `com.github.appintro.internal.LogHelperTest`:

```kotlin
// Illustrative
fun shorten(tag: String, length: Int): String =
    if (tag.length > length) tag.take(length - 1) + "~" else tag
```

The mutant turns `>` into `>=`. The report's hint reads `no test checks the value exactly at the boundary`. A test with a tag of exactly the limit kills it:

```kotlin
@Test
fun `a tag of exactly the limit stays whole`() {
    assertEquals("abcd", shorten("abcd", 4))
}
```

### Only one side of a condition

[dd-sdk-android](https://github.com/DataDog/dd-sdk-android), `ApmNetworkInstrumentationExt.kt`, operator `negate-conditionals`, covered by `com.datadog.android.trace.internal.net.ApmNetworkInstrumentationTest`:

```kotlin
// Illustrative
val priority = if (isSampled) USER_KEEP else USER_REJECT
```

The mutant swaps the two branches, and the test passed either way: the hint says no test checks both sides of the condition. Assert the priority for `isSampled = true` and for `false`; each assertion pins one branch.

### A nullable result nobody reads

[ivy-wallet](https://github.com/Ivy-Apps/ivy-wallet), `CurrencyRepository.kt`, operator `null-returns`, covered by `com.ivy.data.backup.BackupDataUseCaseTest`:

```kotlin
// Illustrative
fun getDefaultFIATCurrency(): Currency? = repository.defaultOrNull()
```

The mutant returns `null`. The only covering test is a backup use case's, which evidently does not assert on the currency. Test the function on its own and assert that the result is the stored currency. If callers truly ignore the value, the mutant is equivalent.

### A return value the test only uses

[nextcloud](https://github.com/nextcloud/android), `ClockImpl.kt`, operator `return-vals`, covered by `com.nextcloud.client.logger.LoggerTest`:

```kotlin
// Illustrative
override val currentTime: Long get() = System.currentTimeMillis()
```

The mutant returns `0`. The covering test uses the clock without asserting on the number. Either assert the value (a fake source of time lets you compare it) or accept the survivor: a clock wrapper is thin enough that baselining it is reasonable.

## Check the new test

Copy the survivor's `id` from `build/reports/mutkt/mutation-report.json` and run only that mutant:

```bash
./gradlew mutkt '-Pmutkt.mutants=conditionals-boundary:com.example.Tags#shorten(Ljava/lang/String;I)Ljava/lang/String;:1'
```

The id is illustrative. The mutant should now be KILLED; see [replaying mutants](dsl.md#replaying-mutants) for what a replay does and does not gate.

## Killed by an exception

A mutant is KILLED by any failing test, including one that throws because of the change. The console splits kills into assertions and exceptions ([what counts as killed](faq.md#what-counts-as-killed)). A kill by an exception is often weak: a null return that fails three calls later says little about what the test checks. If many of your kills are exceptions, add assertions on results.

## Where to start with many

- Read the table by class: the lowest score with the most survivors in code you wrote is the best first target.
- Take domain logic before wiring and glue. A boundary in a price rule matters more than one in a getter.
- Start with SURVIVED mutants, which have tests to strengthen. Take NO_COVERAGE after them, unless a whole class has it: that needs a new test, not a stronger one.
- Use `since` to look only at classes changed on a branch ([dsl](dsl.md#changed-classes-only)).
- The Kotlin operators (`operators.addAll(kotlinOperators)`) add `when` branches, null checks and `copy`; enable them after the default survivors are handled ([operators](operators.md#kotlin-preset)).
