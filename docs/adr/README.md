# Architecture decision records

One file per decision: `NNNN-title.md` with Context, Decision, Consequences.

| ADR | Topic | Status |
|---|---|---|
| 0001 | Package name, coordinates, plugin id | accepted (package com.github…, group io.github…) |
| 0002 | Statuses and score | accepted |
| 0003 | Report formats | accepted |
| 0004 | No test-side API / runner module | accepted |
| 0005 | Support matrix (JDK, Gradle, engines) | accepted |
| 0006 | Android design | accepted (2026-11-26) |
| 0007 | KMP scope: one JVM target, `target` DSL; native, JS, wasm and the Android target out | accepted (2026-12-02) |
| 0008 | Forked JVM pool instead of WorkerExecutor | accepted (autopilot, owner to confirm) |
| 0009 | Single release pipeline | accepted (autopilot, owner to confirm) |
| 0010 | Per-test coverage selects each mutant's tests; amends NO_COVERAGE of 0002 | accepted (autopilot, owner to confirm) |
| 0011 | Result history: reuse unchanged mutants' results between runs | accepted (autopilot, owner to confirm) |
| 0012 | Android instrumented tests: out of scope for 0.6.0 | accepted |
| 0013 | Survivor baseline: accepted survivors keyed by id and method code | accepted (autopilot, owner to confirm) |
| 0014 | Child JVM system class loader: project resources, current-run loader field | accepted (owner delegated) |
