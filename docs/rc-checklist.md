# Release candidate checklist

Every item must be green before a release candidate tag is pushed. Run it on the commit that will be tagged. How the tag publishes is in [release.md](release.md).

## Repository checks

| Item | How it is verified |
|---|---|
| Lint, tests, build | `./gradlew ktlintCheck detekt build koverVerify`; CI jobs `Lint`, `Test (JDK 17, 21)`, `Build and coverage gate` |
| Architecture tests | `ArchitectureTest` in `mutkt-core` (part of `test`) |
| Coverage gate (85% line per published module) | `./gradlew koverVerify`; CI `Build and coverage gate` |
| Dogfood scores | `./gradlew -p tools/dogfood mutkt --continue` (see [dogfood.md](dogfood.md)); CI `Mutation score of MutKt on itself` |
| TestKit scenarios | `e2eTest` (runs in `check`, on the wrapper's Gradle 9.x); `./gradlew :mutkt-gradle:matrixTest` (Gradle 8.11.1 and 8.14.3 by default, `-Pmutkt.gradleVersions` overrides); CI `TestKit on Gradle 8.11.1 and 8.14.3` |
| Android | CI `Android (AGP ...)` and `Android sample (AGP ...)` |
| Forked executor on a second JUnit Platform | `./gradlew :mutkt-junit:platformCompatTest`; CI `Forked executor on a second JUnit Platform` (needs the network) |
| Parity: zero undocumented differences | `ParityTest` (every legacy-only or new-only site matches a deviation in `Deviations.kt`, and no deviation is unused) and `ParityDocTest` (the table in [parity.md](parity.md) matches it) in `mutkt-asm` |
| Operator docs match the registry | `OperatorDocTest` in `mutkt-asm` (the tables and examples of [operators.md](operators.md)); `UserDocsTest` in `mutkt-gradle` (plugin ids and task names in the docs, the DSL table) |
| End-to-end suite | `tools/e2e/run.sh` on the release commit (local only, see [tools/e2e/README.md](../tools/e2e/README.md)); every repo passes, or the expectation changes in the same PR with the reason |
| Invariants: none `unchecked` that a change relied on | [invariants.md](invariants.md): every row a change touches names a test that fails when it breaks |
| File size limits (main ≤ 300 lines, tests ≤ 400) | Script below |
| No TODO/FIXME without an issue | `git grep -n -I -E "(//|/\*|^\s*\*|#)\s*(TODO|FIXME)\b" | grep -v -E "(ROD|MUTKT)-[0-9]+"` |
| License | Apache 2.0 `LICENSE` at the root, the same license in every POM (`mutkt.publishing`), linked from the README. Source files carry no per-file header |
| `SECURITY.md` current | Reporting channel, supported versions and the measures CI actually runs |
| Publication contents | `tools/release/dry-run.sh <version>` (an unsigned publication without a key, then a signed one); CI `Publish dry run` |
| Consumer rehearsal | A clean external project, fresh dependency cache, only the documented repositories, a fixture whose killed and surviving mutants were predicted by hand: the `mutkt` run matches the prediction |
| Docs | Links and anchors resolve; settings, defaults and messages match the code; `UserDocsTest` and the other doc tests pass |
| Performance vs the last release | The [benchmark](benchmark.md) repos run on the release commit and on the last release tag, same machine and settings: wall time and mutant counts compared with [benchmark-0.6.1.md](benchmark-0.6.1.md); a slowdown is explained or fixed, a count that moved is traced to a rule |
| Released CHANGELOG sections unchanged since their tag | For each version since the last release, the section equals the one at its tag: `git diff v<last>..HEAD -- CHANGELOG.md` shows changes only under `[Unreleased]` and the new version's heading |
| Reviewer pass over the diff since the last release | `reviewer` agent; findings fixed or recorded |
| CHANGELOG | `[Unreleased]` moved under the new version with its date ([release.md](release.md), step 1); `tools/release/notes.sh <version>` prints it; `tools/release/changelog-check.sh` passes |

File sizes:

```bash
git ls-files '*.kt' '*.kts' '*.java' | while read f; do
  n=$(wc -l < "$f")
  case "$f" in */src/test/*|*/src/*Test/*) lim=400;; *) lim=300;; esac
  [ "$n" -gt "$lim" ] && echo "OVER $n/$lim $f"
done
```

## Owner actions

One-time repository settings; the publish job reads the secrets and does nothing without them.

| Item | Where |
|---|---|
| Secrets `GPG_SIGNING_KEY`, `GPG_SIGNING_PASSWORD`, `SONATYPE_USERNAME`, `SONATYPE_PASSWORD` | Repository settings, Secrets (see [release.md](release.md#secrets)); Central namespace verified; public key on `keys.openpgp.org` |
| Secrets `GRADLE_PUBLISH_KEY`, `GRADLE_PUBLISH_SECRET` | Repository settings, Secrets |
| `release` environment | Settings, Environments: deployments limited to `v*` tags; add required reviewers to gate publishing |
| `v*` tag protection | Settings, Rules: a ruleset that blocks deleting or moving `v*` tags |
| Private vulnerability reporting enabled (the channel `SECURITY.md` names) | Settings, Code security |
| Tag pushed on a commit that passed CI; the release run approved | `release.yml` run: Central, Plugin Portal, GitHub release |
| Public consumer verification | The rehearsal repeated after publication, with the release run link, coordinates, build output and report summaries recorded in the release PR |
| Close GitHub issue #298 (testballon report) once 0.7.0 is released; it stays open until then. | GitHub issues |
