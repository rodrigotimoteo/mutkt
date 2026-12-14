# 0005 Support matrix

## Context

MutKt must state which JDKs, Gradle versions and JUnit engines it supports (ROD-85).

## Decision

JDK 17 and 21. Gradle 8.x. Jupiter engine by default; vintage and suite engines are opt-in. (Engine defaults superseded: see "Amended 2026-12-06".)

## Consequences

- Vintage and suite support are not part of the default setup.

## Amended 2026-11-26

Gradle 8.10 or later, including 9.x. Tested on 8.10, 8.14.3 and 9.9.2.

## Amended 2026-11-27

Owner decision 2026-11-27: the minimum Gradle is 8.11, and Gradle 8.10 is no longer supported from 0.6.0. The published modules are compiled against the Kotlin 2.0 API, since Kotlin 2.4 cannot target an older one, and Gradle loads plugins on its own embedded stdlib. On Gradle 8.10 (stdlib 1.9) any 2.0-only stdlib call would fail at runtime, which tests cannot rule out, so the minimum moves to 8.11, the first Gradle with Kotlin 2.0. Tests still pass on 8.10 today: it is unsupported, not known broken. Tested on 8.11.1, 8.14.3 and 9.9.2.

## Amended 2026-12-06

The Jupiter default is replaced by detection. Unset, `engines` is every JUnit Platform engine the test runtime classpath registers that MutKt has an id for (Jupiter, vintage, Kotest, Spek, Spock, jqwik, Cucumber), because a fixed Jupiter default silently dropped Kotest and JUnit 4 specs and had to be corrected by hand in every such project. The suite engine stays opt-in: it re-runs the classes the other engines found. An explicit `engines` still wins and is checked against the classpath. MutKt does not add a fallback Jupiter engine to a project that has none: a classpath with no engine fails before the baseline naming the artifact to add, since an engine MutKt chose would not match the project's Jupiter version. The exception is an Android classpath with JUnit 4, no engine and no `junit-jupiter-api`, AGP's default unit-test setup: it selects `junit-vintage`, which MutKt supplies. A run warns when test classes (Kotest, Spek and Spock specs, JUnit 4 tests) belong to an engine the selection leaves out.

## Amended 2026-12-12

A Gradle older than 8.11 no longer fails the build: MutKt logs a warning that the version is unsupported and may work, since discovery runs on Gradle 8.2 to 8.7 passed. The statement of support is unchanged: 8.11 or later. An Android Gradle plugin older than 8.4 still fails an Android module.
