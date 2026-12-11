# Statuses and score

Every mutant ends in one status, and the statuses make the score.

| Status | Meaning | Score |
|---|---|---|
| KILLED | A test or container failed while the mutant was loaded ([what counts as killed](faq.md#what-counts-as-killed)) | detected |
| SURVIVED | Every test that ran passed: [what to do](survivors.md) | not detected |
| TIMEOUT | The tests passed the mutant's deadline, twice ([why it counts](faq.md#why-does-timeout-count-as-detected)) | detected |
| NO_COVERAGE | No test reaches the mutated code, so none ran ([coverage](coverage.md)) | not detected |
| ERROR | The mutant could not be loaded or run, or its kill is not trusted ([flaky tests](faq.md#what-about-flaky-tests)) | left out |

```text
score = (KILLED + TIMEOUT) / (all mutants - ERROR)
```

The JSON report names them `Killed`, `Survived`, `Timeout`, `NoCoverage` and `RuntimeError` ([JSON schema](json-schema.md)).

## Gates

| Setting | Fails the task when |
|---|---|
| `failBelowScore` | the score is below the percentage ([score gate](dsl.md#score-gate)) |
| `failOnNewSurvivors` | a SURVIVED or NO_COVERAGE mutant is not in the committed baseline ([survivor baseline](dsl.md#survivor-baseline)) |

Neither is set by default, so surviving mutants alone do not fail a build. A [partial run](partial-runs.md) scores only the mutants it evaluated.
