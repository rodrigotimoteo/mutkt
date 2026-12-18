# Corpus bug shapes

Mutant-generation, filter and execution bugs fixed after corpus runs (`v0.6.1` to `master`), grouped by the Kotlin or bytecode shape that triggered them, so [`ProgramGenerator`](../mutkt-testing/src/main/kotlin/com/github/rodrigotimoteo/mutkt/testing/ProgramGenerator.kt) can grow one template per shape. Report, docs, CI, release, DSL and refactor changes are left out; a PR that fixed several shapes has one row per shape. Add a row when a corpus run finds a new bug.

Columns: Area = where the fix lives (`asm` filter or operator, `junit` loader or fork, `core` use case). Gen = whether the generator emits the shape: yes, partly, no, or n/a when the shape is in the tests or the child JVM, which a program generator cannot reach. Guard = the test class that fails if the fix is reverted (`-` when none is named).

Sections run from the most rows to the fewest.

## Compiler-generated members and forwarders (8)

kotlinc output with user-looking branches or constants; each fix recognises one exact shape and leaves user code mutated.

| PR | Id | Symptom | Area | Gen | Guard |
|---|---|---|---|---|---|
| #290 | MUTKT-319 | `@JvmStatic` companion member: its static forwarder in the outer class got a mutant on the wrong line | asm filter | partly (companion, no `@JvmStatic`) | `StaticForwardersTest` |
| #297 | MUTKT-340 | Field-only getters and setters and delegate accessors mutated as user code | asm filter | partly (`by lazy` in a class; no plain or local delegates) | `GeneratedAccessorsTest` |
| #297 | MUTKT-340 | `$annotationImpl$` serialization classes and classes from `build/generated-src` or without a source file mutated | asm filter | no | `ParcelizeSkipRulesTest` |
| #297, #320 | MUTKT-340 | Line-less `DefaultImpls` forwarders (also under `-Xjvm-default=disable`) and `component1$module` internal data members mutated | asm filter | no (data class yes, no interface default, no `internal`) | `DefaultImplsForwardersTest`, `DataClassMembersTest` |
| #308 | MUTKT-366 | A lambda that only writes a local delegated property was dropped as the extracted accessor | asm filter | no | `ComposeDelegateLambdasTest` |
| #395 | MUTKT-495 | A companion accessor that forwards to the outer class's field mutated | asm filter | no | `CompanionAccessorsTest` |
| #369 | MUTKT-495 | Null-safety removed `checkNotNull` and `checkNotNullExpressionValue`: 63 of 73 survivors, no kills | asm operator | partly (`!!`, `?.`, `?:`; no Java platform call, no reference parameters) | `NullSafetyOperatorTest` |
| #292 | MUTKT-323 | `f$lambda$N` SAM wrapper: a `String.valueOf` call read as boxing | asm filter | no | `SamWrappersTest` |

## Test JVM environment (8)

The project's own loaders, agents, file systems and engine versions seen from the forked child.

| PR | Id | Symptom | Area | Gen | Guard |
|---|---|---|---|---|---|
| #304 | MUTKT-353, 338, 339, 341 | Killed builds filled `/tmp`, an instrumented duplicate stopped a run, `pkgs` URL handlers failed, a heap-exhausting mutant counted as a kill | junit loader | n/a | `ClassStagingTest`, `ForkedUrlHandlerTest`, `OutOfMemoryStatusTest` |
| #305 | MUTKT-369 | Tests that read the classpath from the loader chain failed the baseline: the loader was not a `URLClassLoader` | junit loader | n/a | `ForkedLoaderClasspathTest` |
| #315 | MUTKT-370 | Gradle TestKit in-process builds could not reflect: the system parent lacked kotlin-reflect | junit loader | n/a | `ForkedSystemParentTest` |
| #319 | MUTKT-401 | IntelliJ Platform plugin: `-Djava.system.class.loader` and a manifest-only coroutines agent could not start in the child | gradle, junit | n/a | `MutKtTaskJvmTest` |
| #322 | MUTKT-339 | jimfs `Path.of(URI)` could not see the project's NIO provider service files | junit loader | n/a | `ForkedFileSystemProviderTest` |
| #345 | MUTKT-471 | macOS unix socket path over 104 bytes under the nested temp directory | junit fork | n/a | `ForkDirsTest`, `ForkedTempDirTest` |
| #351 | MUTKT-478 | Jupiter 5.11 hit `NoSuchMethodError`: the bundled Platform commons overrode the project's newer one | junit loader | n/a | `EngineClasspathTest`, `ForkedPlatformCompatTest` |
| #357 | MUTKT-482 | Bundled vintage engine called `ClassFilter`, removed in commons 1.12 | junit loader | n/a | `EngineClasspathTest` |

## Inline function body copied into the caller (7)

kotlinc pastes the body at the call site, often at the caller's line and without a marker.

| PR | Id | Symptom | Area | Gen | Guard |
|---|---|---|---|---|---|
| #296 | MUTKT-349, 330, 262 | Copied `@InlineOnly` idioms (`isNotEmpty`, `getOrNull`, `takeIf`, `ifBlank`, `runCatching`, `Char(Int)`) left survivors on lines with no logic | asm filter | partly (`let`, `also`, `run`; none of the idioms) | `InlineOnlyIdiomsTest`, `InlineOnlyIdiomsKeepTest`, `InlineOnlyLoopsTest` |
| #394 | MUTKT-497 | Copied body of `Int.mod` and siblings (xor, or, shift fix-up) mutated | asm filter | no (`%` is an opcode, not `.mod()`) | `InlineOnlyModTest` |
| #293 | MUTKT-328 | Project inline function: statements got no mutants in their callers, and coverage used a different class set | asm | no (`hof` is not inline) | `InlineFunctionSkipTest`, `InlineCoverageTest` |
| #364 | MUTKT-382 | Each caller of a project inline function listed the same survivor | asm | no | `InlinedSiteTest`, `InlineSuppressionTest` |
| #301 | MUTKT-365 | kotlinc 2.1 to 2.4 write `-1` in the SMAP `KotlinDebug` section for an inlined call without a line; the run aborted | asm | no | `SourceMapTest` |
| #308 | MUTKT-367 | A hand-written `isFailure` check lost its mutants to the `Result` idiom filter | asm filter | no | `InlineOnlyResultsKeepTest` |
| #309 | MUTKT-358 | Returns inside `synchronized`, `withLock` and `use` pointed at the call line | asm | partly (`finally` yes; no return in an inline block) | `ReturnLinesTest`, `FoldedFinallyTest` |

## Log calls and guards (5)

| PR | Id | Symptom | Area | Gen | Guard |
|---|---|---|---|---|---|
| #287 | MUTKT-229, 302 | Message lambdas and `if (log.isDebugEnabled)` guards mutated: noise no test kills | asm filter | no | `LogOnlyFilterTest` |
| #291 | MUTKT-321 | A logging facade method (only guarded logger calls) lost its level gate | asm filter | no | `LogOnlyFilterTest` |
| #306 | MUTKT-352 | A getter read inside a log lambda is not a pure read; the limit is documented | asm filter | no | `LogOnlyGetterTest` |
| #340 | MUTKT-429 | A guard on a private top-level logger goes through `access$get..$p`, not a field read | asm filter | no | `LogOnlyAccessorTest` |
| #341 | MUTKT-448 | Discovery numbered sites without the log-only ones, apply and probes with them: probes sat on the wrong instruction | asm | no | `LogOnlyOrdinalsTest` |

## Mutant side effects on the child (5)

A mutant that breaks discovery, memory, time or the tests it should run.

| PR | Id | Symptom | Area | Gen | Guard |
|---|---|---|---|---|---|
| #307 | MUTKT-363 | An engine that runs project code during discovery (TestBalloon) failed under a mutant: the whole child looked broken | junit, core | n/a | `RunMutationAnalysisDiscoveryKillTest` |
| #363 | MUTKT-488, 489, 494 | Heap exhaustion under `-XX:+ExitOnOutOfMemoryError` read as a kill or a bare exit code; a retained loader | junit fork | n/a | `ForkedOutOfMemoryTest` |
| #367 | MUTKT-468, 470, 474 | A kill that only hit a time limit under load, a mutant that skipped its tests, a lost probe each gave a wrong status | core | n/a | `RunMutationAnalysisLoadedKillTest`, `RunMutationAnalysisWaitingTest` |
| #366 | MUTKT-486 | Covering tests of aborted runs were lost | core | n/a | `RunMutationAnalysisAbortTest` |
| #311 | MUTKT-351 | Survivor read as "no test failed" while the covering tests were skipped by an assumption | junit, core | n/a | `JUnitTestExecutorAbortTest` |

## Suspend state machine and suspend lambdas (4)

| PR | Id | Symptom | Area | Gen | Guard |
|---|---|---|---|---|---|
| #297 | MUTKT-340 | Suspend-lambda plumbing mutated | asm filter | partly (`suspend fun` with no suspension point, so no state machine) | `CoroutineFiltersTest` |
| #395 | MUTKT-495 | The Boolean branch a state machine adds when it spills a Boolean was mutated; a spilled `&&`/`\|\|` operand has the same instructions, so only the pure diamond is dropped | asm filter | no | `BooleanSpillFilterTest` |
| #395 | MUTKT-495 | The Unit-or-null result of a suspend lambda mutated | asm filter | no | `SuspendUnitResultFilterTest` |
| #308 | MUTKT-366 | Nullable suspend lambdas lost their user mutants | asm filter | no | `SuspendLambdaReturnsTest` |

## Reused test JVM state (4)

| PR | Id | Symptom | Area | Gen | Guard |
|---|---|---|---|---|---|
| #312 | MUTKT-371 | The baseline reused the JVM of a red probed run; a once-per-JVM test failed it | junit fork | n/a | `ForkedIsolatedRunTest`, `ForkedContextLoaderTest` |
| #314 | MUTKT-331 | Heap-inspecting tests saw the previous mutant's classes in a reused JVM: statuses flipped between identical runs | junit fork | n/a | `ForkedDirtyChildTest`, `DirtyChildTest` |
| #392 | MUTKT-517 | Spring Boot keeps the loader reachable on every run, so every kill ran twice | junit fork | n/a | `DirtyStreakTest`, `ForkedFreshChildTest` |
| #393 | MUTKT-519 | kotlin-reflect's soft `ClassValue` held the loader; `System.gc` does not clear soft references, so kills ran twice | junit fork | n/a | `ForkedDirtyChildTest` |

## Test selection and names (3)

| PR | Id | Symptom | Area | Gen | Guard |
|---|---|---|---|---|---|
| #317 | MUTKT-373 | A test with `#` in its name cannot be selected on JUnit 5.14+: discovery failed under every mutant and counted as a kill | junit | n/a | `ForkedHashNameTest`, `JUnitTestExecutorSpecialNamesTest` |
| #339 | MUTKT-465 | Shared-instance annotations on interfaces, superclasses or meta-annotations were missed: single methods failed alone and counted as kills | junit | n/a | `JUnitTestExecutorCoverageTest` |
| #346 | MUTKT-472 | A test-less nested helper naming a hidden Android type failed all vintage discovery | junit | n/a | `JUnitTestExecutorVintageSelectionTest` |

## Very large methods and unreadable classes (3)

| PR | Id | Symptom | Area | Gen | Guard |
|---|---|---|---|---|---|
| #335 | MUTKT-427 | One very large method threw `LimitExceededException` from frame computation and ended the task | asm | no | `ComputeLimitTest` |
| #338 | MUTKT-430 | One mutant that makes a method or class too large ended discovery | asm | no | `TooLargeMutantsTest` |
| #355 | MUTKT-467 | A class ASM cannot read ended the run | asm | no | `ClassFailureTest` |

## Framework-generated lambdas (2)

| PR | Id | Symptom | Area | Gen | Guard |
|---|---|---|---|---|---|
| #397 | MUTKT-524 | Compose `$changed = 14 & $dirty` test in an inlined lazy-list lambda: constants, jumps and `\|\|` mutated | asm filter | no (needs the Compose compiler) | `ComposeItemsLambdaTest` |
| #379 | MUTKT-407 | Koin `single` and `factory` definition lambdas: 149 NO_COVERAGE mutants in 10 repos | asm filter | no (needs Koin types) | `KoinDefinitionSkipRuleTest` |

## Next generator templates

The five program shapes (not test or child shapes, which need a test-side generator) with the most fixes that `ProgramGenerator` does not yet emit, most fixes first.

1. Compiler-generated members (8): an interface default, a `@JvmStatic` companion member and a local delegate.
   ```kotlin
   interface Greeter { fun hi(n: Int): Int = n + 1 }
   class Impl { companion object { @JvmStatic fun k(x: Int) = x * 2 }; fun f(a: Int): Int { var c by Delegates.vetoable(0) { _, _, _ -> true }; val r = { c = a }; r(); return c } }
   ```
2. Inline function copies (7): a project `inline` function, a stdlib idiom and `.mod`, a return inside `synchronized`.
   ```kotlin
   inline fun <T> pick(c: Boolean, f: () -> T): T? = if (c) f() else null
   fun m(a: Int, b: Int): Int = synchronized(this) { return listOf(a).getOrNull(b) ?: a.mod(3) }
   ```
3. Log calls and guards (5): a logger field, a guarded call, a message lambda.
   ```kotlin
   class Log { fun isDebug() = true; fun debug(f: () -> String) {} }
   fun m(a: Int, b: Int): Int { if (log.isDebug()) log.debug { "a=$a" }; return a + b }
   ```
4. Suspend state machine (4): a suspension point with a spilled Boolean and a suspend lambda.
   ```kotlin
   suspend fun step(x: Int): Boolean = x > 0
   suspend fun m(a: Int, b: Int): Int = if (step(a) && step(b)) a else b
   ```
5. Very large method (3): hundreds of branches in one method, to reach ASM's frame-computation limit and the method-size limit.
   ```kotlin
   fun m(a: Int, b: Int): Int { var t = 0; /* repeat 2000x: */ if (a > 1) t += b; return t }
   ```
