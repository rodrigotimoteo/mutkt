# 0004 No JUnit extension API or runner module

## Context

The question is whether MutKt should add a JUnit extension API or a runner module (ROD-84).

## Decision

No JUnit extension API and no runner module. Existing JUnit tests run unchanged against each mutant.

## Consequences

- `mutkt-junit` compiles against the JUnit Platform Launcher only and has no runtime JUnit dependency: JUnit runs only in the forked test JVMs, on the project's Platform or on the fallback Platform and vintage engine that the plugin jar ships, so the plugin adds no JUnit jars to a build's buildscript classpath.
- No runner module is published.
