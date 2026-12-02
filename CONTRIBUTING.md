# Contributing

1. Open a GitHub issue or pick an existing one.
2. Branch from `master`, named after the issue. Commit and push as you go; several commits per issue are fine. Parallel tasks use separate `git worktree`s. Merge only via PR into `master`.
3. Follow [AGENTS.md](AGENTS.md): layering, size limits, tests first, no speculative features.
4. Run `./gradlew build`: it must pass locally; CI runs ktlint, detekt, tests (JDK 17 and 21) and the coverage gate.
5. To try a change in another project, publish it with `./gradlew publishToMavenLocal -Pmutkt.version=<v>` and apply the plugin with version `<v>` from `mavenLocal()`; without `-Pmutkt.version` the artefacts are `0.0.0-SNAPSHOT`. Including the clone with `includeBuild` also works ([getting-started](docs/getting-started.md#apply-the-plugin)).
6. Open a PR using the template; link the issue; describe what was verified and what was not.

Security issues: see [SECURITY.md](SECURITY.md). Conduct: see [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).
