# Statuses and score

Every mutant ends in one status, and the statuses make the score.

| Status | Meaning | Score |
|---|---|---|
| KILLED | A test or container failed while the mutant was loaded ([what counts as killed](faq.md#what-counts-as-killed)) | detected |
| SURVIVED | Every test that ran passed, or the mutant made [every selected test skip](faq.md#why-is-code-a-passing-test-calls-no_coverage) and the baseline cut none of them short: [what to do](survivors.md) | not detected |
| TIMEOUT | The tests passed the mutant's deadline, twice ([why it counts](faq.md#why-does-timeout-count-as-detected)) | detected |
| NO_COVERAGE | No test reaches the mutated code, so none ran ([coverage](coverage.md)), or none started and the baseline had already cut tests of its classes short | not detected |
| ERROR | The mutant could not be loaded or run, or its kill is not trusted ([flaky tests](faq.md#what-about-flaky-tests)) | left out |

Once `timeBudgetMinutes` is spent, a mutant whose kill still needs a solo run (its confirmation, or the rerun of a kill by a time limit) is reported as not evaluated, not as KILLED: it has no status and is not in the score ([budget](dsl.md#sampling-and-time-budget)).

```text
score = (KILLED + TIMEOUT) / (all mutants - ERROR)
```

When some mutants are NO_COVERAGE, the console and Markdown reports add the score of the covered code, `(KILLED + TIMEOUT) / (all mutants - ERROR - NO_COVERAGE)`, to the score line (`Score: 62.0% (74.5% of covered code)`); it is left out when no mutant is covered, and the JSON and HTML reports do not carry it. `failBelowScore` gates the full score.

The JSON report names them `Killed`, `Survived`, `Timeout`, `NoCoverage` and `RuntimeError` ([JSON schema](json-schema.md)).

## Gates

| Setting | Fails the task when |
|---|---|
| `failBelowScore` | the score is below the percentage ([score gate](dsl.md#score-gate)) |
| `failOnNewSurvivors` | a SURVIVED or NO_COVERAGE mutant is not in the committed baseline ([survivor baseline](dsl.md#survivor-baseline)) |

Neither is set by default, so surviving mutants alone do not fail a build. A [partial run](partial-runs.md) scores only the mutants it evaluated.
