# Reading the results

Every run that gets past the baseline writes five files (four in 0.6.1) to `build/reports/mutkt/` of the module. A failed baseline writes only `baseline-failures.txt`.

| File | Use it to |
|---|---|
| `mutkt.txt` (also in the build log) | See the score and where to add tests next |
| `mutation-report.html` | Read survivors in their source, offline |
| `mutation-report.json` | Script over the results ([schema](json-schema.md)) |
| `mutation-report.sarif` | Show survivors in GitHub code scanning ([upload](ci.md#github-actions)) |
| `mutation-report.md` (0.7.0) | Post a pull request comment ([content](dsl.md#markdown-for-pull-request-comments)) |

## Where to look first

1. **Score and counts.** The score counts KILLED and TIMEOUT as detected and leaves ERROR out ([statuses](statuses.md)). A note after the score says how many mutants were not run or sites skipped ([score line](dsl.md#score-line)).
2. **Survivors.** Grouped by source file, the worst first (0.6.1 groups them by method), each with its line, operator and covering tests ([console summary](dsl.md#console-summary)).
3. **NO_COVERAGE.** No test reached the code ([why](faq.md#why-is-code-a-passing-test-calls-no_coverage)).
4. **ERROR.** Listed after the survivors with the cause ([troubleshooting](troubleshooting.md)).

In the HTML report, open a file and click a mutant: `statusReason` says in words what changed and, for a survivor, what the tests do not check. Then follow [what to do with a survivor](survivors.md).

## Query the JSON

List the survivors with `jq`:

```bash
jq -r '.files | to_entries[] | .key as $file | .value.mutants[]
  | select(.status == "Survived") | "\($file):\(.location.start.line) \(.id)"' \
  build/reports/mutkt/mutation-report.json
```

## SARIF levels

| Mutant | Level |
|---|---|
| SURVIVED | `warning` |
| NO_COVERAGE | `note` |
| Other statuses | not listed |

Paths and GitHub annotations are in [SARIF and annotations](dsl.md#sarif-and-github-annotations).

## Missing or old files

An up-to-date run prints nothing and keeps the last files. A [replay](dsl.md#replaying-mutants) (0.7.0) replaces them with the replayed mutants only.
