<!-- Hand-written input of tools/e2e/benchmark_report.py: its "## " sections are copied into docs/benchmark-0.6.1.md. -->

## Setup

- MutKt: TODO version or commit the corpus ran on, and the settings used (threads, timeoutMs, targetClasses per repo as in the corpus file).
- Machine: TODO model, cores, memory.
- JDKs: TODO the JDKs the corpus used (each repo's `jdk` in the corpus file).

## Noise

TODO share of generated-code mutants before (0.6.0) and after (0.6.1) the filters, on a sample of repos re-run with both versions.

## What the run found

Issues the run found in MutKt, one line each with its MUTKT-n.

### False results

- TODO one line (MUTKT-n)

### Noise

- TODO one line (MUTKT-n)

### Build failures

- TODO one line (MUTKT-n)

### Report usefulness

- TODO one line (MUTKT-n)

### Still open

- TODO one line (MUTKT-n)

## Examples of test gaps

TODO a few surviving mutants in public code, each with the test that would kill it.

## Limits

- Kotlin Multiplatform projects without a JVM-only Gradle module are not supported yet (planned for 0.7.0).
- MutKt mutates the module it runs on, so tests that live in another module do not reach it.
- Tests that run the code in a separate Gradle build (TestKit) do not cover it: its mutants are NO_COVERAGE.
- TODO other known gaps.
