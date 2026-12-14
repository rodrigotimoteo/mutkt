# History, sampling and partial runs

A full run costs one test run per mutant. These features run fewer, either by reusing results or by leaving mutants out.

| Feature | What runs | Score covers | Since |
|---|---|---|---|
| [Result history](dsl.md#result-history), on by default | Mutants whose code, covering tests or reached classes changed | all mutants, reused ones included | 0.6.1 or earlier |
| [Changed classes only](dsl.md#changed-classes-only), `since` | Classes whose source file changed against a git ref | those classes | 0.7.0 |
| [Sampling](dsl.md#sampling-and-time-budget), `samplePercent` | A fixed pseudo-random share of the mutants | the sample | 0.7.0 |
| [Time budget](dsl.md#sampling-and-time-budget), `timeBudgetMinutes` | Mutants started before the budget is spent | the evaluated mutants | 0.7.0 |
| [Replay](dsl.md#replaying-mutants), `-Pmutkt.mutants` | The named ids; no gates | those mutants | 0.7.0 |
| Cap, `maxMutantsPerClass` | The first mutants of each class | the evaluated mutants | 0.6.1 or earlier |

The baseline still runs the whole selected test suite once in each of these. To keep the history between CI runs, see [CI](ci.md#keep-results-between-ci-runs).
