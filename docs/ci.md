# CI and pull requests

Run `./gradlew mutkt` in a job of its own: it is not part of `check`. This page covers GitHub Actions, pull request runs, the history cache and gates.

## GitHub Actions

On a GitHub runner (`GITHUB_ACTIONS=true`) the task logs the first 50 survivors as warning annotations, which show on the pull request diff; an up-to-date run logs none. To list survivors and uncovered mutants under code scanning alerts too, upload the SARIF file:

```yaml
jobs:
  mutation:
    runs-on: ubuntu-latest
    permissions:
      contents: read
      security-events: write
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 21
      - run: ./gradlew mutkt
      - uses: github/codeql-action/upload-sarif@v4
        if: always()
        with:
          sarif_file: build/reports/mutkt/mutation-report.sarif
          category: mutkt
```

`if: always()` uploads the report when `failBelowScore` fails the build; a red baseline writes no report, so that step fails too. Paths in the file are relative to the checkout (`GITHUB_WORKSPACE`), so a module in a subdirectory works as is: point `sarif_file` at that module's `build/reports/mutkt/`, and give each module's upload its own `category`.

To post the survivors as a pull request comment, add `pull-requests: write` to the permissions and a step after the run (`mutation-report.md` stays under 60 KB, so it fits a comment; the file is new in 0.7.0, [what it holds](dsl.md#markdown-for-pull-request-comments)):

```yaml
      - run: gh pr comment ${{ github.event.pull_request.number }} --body-file build/reports/mutkt/mutation-report.md
        if: always() && github.event_name == 'pull_request'
        env:
          GH_TOKEN: ${{ github.token }}
```

## Mutate only what a pull request changes

**Since 0.7.0** (not in 0.6.1).

`mutkt -Pmutkt.since=origin/master` (or `since = "origin/master"` in the `mutkt { }` block) mutates only the mutants on the lines that changed against that git ref, uncommitted changes included, so a pull request job costs what the pull request touches. Since 0.8.0 this is the default (`sinceScope = "lines"`); `sinceScope = "classes"` mutates every mutant of each changed class, as 0.7.0 did ([dsl.md](dsl.md#changed-classes-only)). The checkout needs the ref and the history up to the merge base:

```yaml
- uses: actions/checkout@v4
  with:
    fetch-depth: 0
- run: ./gradlew mutkt -Pmutkt.since=origin/${{ github.base_ref }}
```

A missing git, a project outside a repository or an unknown ref fails the task with one message instead of running everything. Combine it with the history cache below: results of unchanged mutants stay valid.

A pull request that only changes tests mutates nothing under the default `sinceMode = "changes"`. Add `-Pmutkt.since=...` with `sinceMode = "tests"` in the build script (or `"both"` to also keep the changed sources) to run the mutants the changed tests cover; the baseline then probes every mutant, so the job costs the baseline of a full run ([dsl.md](dsl.md#changed-tests)).

## Keep results between CI runs

`mutkt` stores its results in `build/mutkt/history.json` and the next run reuses those of mutants whose code, covering tests and reached classes did not change ([dsl.md](dsl.md#result-history)). A fresh CI checkout has no `build/`, so keep the file with your CI's cache. On GitHub Actions, restore the newest history before the run and save a new one after it:

```yaml
- uses: actions/cache@v4
  with:
    path: "**/build/mutkt/history.json"
    key: mutkt-history-${{ runner.os }}-${{ github.sha }}
    restore-keys: mutkt-history-${{ runner.os }}-
- run: ./gradlew mutkt
```

A cache entry cannot be overwritten, so the key changes with every commit and `restore-keys` picks the latest one. The history records absolute paths, so it is reused on the same runner image, not across operating systems or between a laptop and CI. A stale or foreign history only costs time: MutKt reruns every mutant whose inputs differ.

## Fail the build

| Gate | Setting |
|---|---|
| Minimum score | `failBelowScore = 80` ([score gate](dsl.md#score-gate)) |
| No new survivors | `failOnNewSurvivors = true` with a committed `mutkt-baseline.json` ([survivor baseline](dsl.md#survivor-baseline)) |

Both write the reports before they fail, so upload them with `if: always()`.
