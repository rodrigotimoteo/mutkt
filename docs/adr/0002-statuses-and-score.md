# 0002 Statuses and score

## Context

Mutation results need a fixed status set and one score formula (ROD-82). A mutant can also end the child JVM that runs its tests (`System.exit`, an `OutOfMemoryError`), which is a real behavior change but not a test failure (ROD-201).

## Decision

Statuses are `KILLED`, `SURVIVED`, `TIMEOUT`, `NO_COVERAGE` and `ERROR`. Score = (KILLED + TIMEOUT) / (total - ERROR). The score is null when nothing is scorable. Scores assume the baseline run of the tests on the original classes was green; a red baseline stops the run before any mutant is scored.

A child JVM that exits after it reported `Started` (ADR 0008) is KILLED: `killedBy` is `JVM exit <code>`. One that an `OutOfMemoryError` ended is ERROR (`the test JVM ran out of memory`; the child sends it as a last `OutOfMemory` frame, not as an exit code, so a mutant's `System.exit(4)` stays a kill; only a child too short of memory to send it ends with code 117, which the parent reads the same way), unlike in PIT: the heap's limit says nothing about the tests, and a TIMEOUT or a kill would count in the score for an allocation loop (amended after ROD-201). An exit code above 128 means a signal ended the child (the OS out-of-memory killer, a user); that is usually the machine, not the mutant, so it is ERROR with the cause `killed by signal <N>`. A child that dies or stalls before `Started` (start-up, class loading and linking, test discovery), a protocol error and a class the JVM refuses (`LinkageError`) stay ERROR: they say nothing about the tests. So does a child that fails on MutKt's side, before or after `Started`: an exception that escapes MutKt's own code (the launcher, the frame loop) is sent to the parent as a last `Failed` frame before the child exits with code 3, and the parent reports it as the cause, so the exit code alone never decides between MutKt's failure and a mutant's `System.exit(3)`.

A kill is confirmed by running the killing test class once more, whole, on the original classes, in a new test JVM, the first time that class kills in a run (ROD-251); only when it fails there do the tests of it that the mutant ran (its selected methods) rerun the same way, once per such set, and decide. If they fail there too, they are flaky and their failures say nothing about the mutants, so that mutant and every later one they kill are ERROR with the cause `<name> killed the mutant but also fails on the original classes when run alone, so the kill is not trusted`; if they pass, their kills stand without another rerun. The new JVM keeps what the mutant's run left behind (a bound port, a running thread) from failing the original classes, and rerunning only what the mutant ran keeps a test it never ran from deciding its kill. This catches tests that fail alone or every time, not every intermittent flake. A kill that names no test class (a JVM exit) is not rerun.

## Consequences

- `mutkt-core` domain `Status` and `Score` hold these rules; the forked executor (`mutkt-junit`) reports a death after `Started` as a kill and replaces the child.
- A mutant killed by a JVM exit names no test; any `System.exit` reached while the tests run counts as detected.
- A baseline whose child exits fails the run with `the test JVM exited with code <N> on the original classes`; one whose child fails on MutKt's side names the exception instead.
- Reports (ADR 0003) use the same statuses and score.
- ADR 0010 widens NO_COVERAGE to a mutant no test class reaches, which is not run.
