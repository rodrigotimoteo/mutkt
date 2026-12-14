# Timeouts, memory and speed

The defaults need no tuning for most modules. Change them when the log warns, mutants end in TIMEOUT or ERROR, or a run takes too long.

## Timeouts

Each mutant's deadline comes from the baseline: 4 times the time of its tests and of the longest test class, plus 4 s ([per-mutant deadline](dsl.md#per-mutant-deadline)). `timeoutMs` bounds it.

| Symptom | Change |
|---|---|
| Warning `Per-mutant deadline capped at timeoutMs` | Set `timeoutMs` to at least the value it names |
| Many TIMEOUTs on a busy machine | Lower `threads` |
| ERROR `deadline capped below the tests' baseline time` | Raise `timeoutMs` or leave it unset ([tests longer than the bound](dsl.md#tests-longer-than-the-bound)) |

## Memory

Mutants run in child JVMs with the heap of the Test task, or Gradle's default 512 MB when it sets none. Up to `threads` children run at once, each with its own heap.

| Symptom | Change |
|---|---|
| ERROR `the test JVM ran out of memory`, or the baseline runs out | Raise the Test task's heap: `tasks.test { maxHeapSize = "2g" }` |
| ERROR `killed by signal 9`, or the machine swaps | Lower `threads`, or the heap |

Since 0.7.0 a mutant that ends its JVM with an `OutOfMemoryError` is ERROR and stays out of the score; 0.6.1 counts it as a kill.

## Speed

| Lever | Effect |
|---|---|
| `targetClasses` | Mutate only the code you care about ([class selection](dsl.md#class-selection)) |
| `excludeTests`, `excludeTags` | Leave out slow end-to-end tests that kill little ([test selection](dsl.md#test-selection)) |
| History cache on CI | Rerun only what changed ([CI](ci.md#keep-results-between-ci-runs)) |
| `since`, `samplePercent`, `timeBudgetMinutes` (0.7.0) | Run part of the mutants ([partial runs](partial-runs.md)) |

`threads` defaults to the available processors. Set `threads = 1` when tests share a fixed path, port or database ([flaky tests](faq.md#what-about-flaky-tests)). With Robolectric each mutant gets a fresh JVM, so runs are slower ([why](faq.md#does-robolectric-work)).
