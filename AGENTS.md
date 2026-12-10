# MutKt (rebuild)

Mutation testing for Kotlin/JVM: a Gradle plugin that mutates compiled bytecode and runs the project's existing JUnit tests against each mutant. Zero test changes required.

This branch (`master`) is a from-zero rebuild. The legacy code lives on branch `old-master` and tag `v0.3.3`: use it only as a behavior reference (`git worktree add ../mutkt-legacy v0.3.3`), never copy code from it.

Work comes from Linear: team ROD, project **MutKt Rebuild**. Read the issue, its blockers, and the project documents (architecture, legacy inventory, gap register) before starting.

## Principles

1. **Clean architecture.** Dependencies point inward: `domain` ← `application` ← adapters (`asm`, `junit`, `report`, `gradle`).
2. **YAGNI.** No feature, option, port or abstraction without an open task that needs it. Deferred features stay in Linear (P6/P7).
3. **Short code.** Main files ≤ 300 lines, test files ≤ 400, one operator per file, functions ≤ 40 lines.
4. **Correct before fast.** No performance work until the 0.4.0 RC (ROD-135).
5. **Real inputs in tests.** Bytecode tests run on real compiler output, not hand-made ASM only.

## Code style (low verbosity)

- Say it once: no restating comments, no KDoc on private code, one-line KDoc on public API only.
- Comments explain *why* (a bytecode quirk, a decision). Never narrate history, tickets or "previously".
- Prefer small immutable data classes, expression bodies, `when`, sealed types; no helper classes for one call site.
- No config knob, flag, interface or module "for later". Delete dead code in the same change.
- Errors: fail fast with one clear message; no catch-and-log-and-continue.
- Changelog entries: one sentence on what changed for the user, ending with a link to the doc section that holds the detail. Edge cases, limits and message texts go in that doc, not in the entry. No duplicate entries; versions newest first, a release candidate below its final version; `tools/release/changelog-check.sh` enforces the last two.
- Linear holds tasks and decisions only; code facts live in code and `docs/`, not in issue prose.

## Modules

| Module | Role | May depend on |
|---|---|---|
| `mutkt-annotations` | `@SuppressMutations` only | nothing |
| `mutkt-core` | `domain/` (Mutant, Status, Report, Score) and `application/` (use cases, ports, config) | nothing outside Kotlin stdlib |
| `mutkt-asm` | Operator framework, operators, `MutantGenerator` adapter | core, annotations, ASM |
| `mutkt-junit` | Isolated class loader, JUnit Platform `TestExecutor` | core; JUnit Platform Launcher at compile time only (the plugin jar ships the fallback Platform and vintage engine) |
| `mutkt-report` | Console, HTML, JSON writers | core |
| `mutkt-gradle` | Plugin, DSL, task, worker, wiring | everything above |
| `mutkt-testing` | Unpublished test support: `ClassBuilder`, `compileKotlin`, port fakes | core, ASM, kotlin-compile-testing |

Adapters never depend on each other. Only `mutkt-gradle` wires them together. Architecture tests (ROD-77) enforce this. Adapters may use `mutkt-testing` in test scope only.

Ports (application layer): `ClassSource`, `MutantGenerator`, `TestExecutor`, `ReportWriter`, `SourceLookup`. Add a port only when a task needs one.

## Hard rules

- No `object` singletons with mutable state; no global registries (except the coverage probe registry, ADR 0010, and a forked child's current project loader, ADR 0014).
- No `println`/`System.err` in main code.
- Domain classes hold no bytecode and no framework types.
- Mutant ids include the method descriptor.
- One operator definition drives both discovery and application (`sites()` then `apply()`); never duplicate predicates.
- Operators never reference other operators.
- Versions only in `gradle/libs.versions.toml`.
- Public API of published modules is explicit (`explicitApi()`).

## Test fixtures

`mutkt-testing` is the only way to build bytecode in tests: `compileKotlin("""...""")` for real compiler output, `buildClass(...)` for a one-method ASM class, `loadAndInvoke(...)` to run it in an isolated loader.
Do not write ASM `ClassWriter` code or custom class loaders in module tests. Extend the fixtures instead.
Port fakes land here with ROD-87.

## Decisions

- Code package `com.github.rodrigotimoteo.mutkt`; Maven group and plugin id `io.github.rodrigotimoteo` (Central rejects `com.github.*`; confirmed by owner). Package and group intentionally differ (ROD-81).
- Statuses `KILLED, SURVIVED, TIMEOUT, NO_COVERAGE, ERROR`; score = (KILLED + TIMEOUT) / (total − ERROR) (ROD-82).
- Reports: console + HTML + Stryker-schema JSON (ROD-83).
- No JUnit extension API or runner module (ROD-84).
- JDK 17 and 21, Gradle 8.11+ including 9.x; unset `engines` selects every registered engine MutKt has an id for, suite is opt-in, and Android with only JUnit 4 selects vintage (ROD-85, amended in ADR 0005).
- Android: same plugin id, activated by `com.android.application`/`library`, one variant (DSL `variant`, default the only debug variant) with its unit tests, AGP public `androidComponents` API via `compileOnly`, AGP 8.4 through 9.x (ROD-125, [ADR 0006](docs/adr/0006-android.md)).
- Releases: plain `maven-publish` + `signing` to Central, `plugin-publish` for the Plugin Portal, one tag-triggered workflow, no GitHub Packages (ROD-121, [docs/release.md](docs/release.md)).

## Commands

```bash
./gradlew build                  # compile + all checks + tests
./gradlew :mutkt-core:test       # one module
./gradlew ktlintCheck detekt     # lint (CI order: ktlint, detekt, test, build)
./gradlew ktlintFormat           # auto-fix style
./gradlew koverVerify            # coverage gate (85% line per published module)
```

Inline comments inside argument lists break ktlint: put comments on their own line.

## Workflow (humans and agents)

1. Pick an unblocked issue in the lowest open milestone. Check its label: `agent:worker`, `agent:implementer` or `agent:deep`.
2. Write the failing test first, then the smallest change that passes. Use skill `mutkt-dev`; for operators also `mutkt-operator`; for tests `mutkt-testing`.
3. Run module checks, then the full `./gradlew build` before reporting.
4. Run the `mutkt-reviewer` agent on every non-trivial diff. Fix findings or record why not.
5. Update the Linear issue (status + one comment: what changed, what was verified, what was not).
6. Commit and push as you go: small commits that each build and pass tests, several per issue is fine. Messages explain why and reference the issue (`ROD-n`). Push after each meaningful commit.

### Branches, worktrees, PRs

- `master` is the integration branch. Each issue works on its own branch off it, named with Linear's branch name (e.g. `rodrigotimoteo2603/rod-86-domain-model…`).
- One task at a time in this checkout. For a second concurrent task use a separate worktree: `git worktree add ../mutkt-rod-NN -b <branch> master`. Never run two tasks in the same working tree; remove the worktree after merge.
- Merge only through a PR into `master` (CI green, reviewer pass done). Squash is not required; keep the useful commits.
- Subagents write code but do not commit or push; the main session reviews the diff, re-runs checks, then commits and pushes. Never tag, publish, force-push, or touch secrets without the owner.

Subagent briefs follow `docs/agent-brief-template.md`. Agent output is a claim: re-run the checks and read the diff.

## Definition of done

Acceptance criteria in the issue met; tests added; `./gradlew build` green; no file over the size limits; architecture tests green; reviewer pass done; docs row/ADR updated when behavior or a decision changed.
