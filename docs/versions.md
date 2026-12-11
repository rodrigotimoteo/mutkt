# Versions

The latest release is **0.6.1**; the plugin snippets on these pages use it. **0.7.0 is not released yet**: what the pages mark as 0.7.0 needs a build from source ([how](getting-started.md#apply-the-plugin)). The site has one version; the [changelog](changelog.md) lists what each release changed.

## New or changed in 0.7.0

| Area | 0.7.0 |
|---|---|
| Platforms | [Kotlin Multiplatform JVM target](kmp.md) |
| Running less | [`since`](dsl.md#changed-classes-only), [`samplePercent`, `timeBudgetMinutes`](dsl.md#sampling-and-time-budget), [replay](dsl.md#replaying-mutants) |
| Operators | [Kotlin preset](operators.md#kotlin-preset); opt-in `logical-connectives`, `precondition-removal`, `constants`, `delay-zero` |
| Noise | [Log-only code](operators.md#log-only-code) and more generated code skipped, [skip counts](operators.md#skipped-site-counts) |
| Output | `mutation-report.md`, progress lines, survivors grouped by file, run facts in [`config`](json-schema.md#config) |
| Defaults | [`engines`](dsl.md#engines) and the Android `variant` |

What can change in an existing build is in [migration](migration.md#upgrading-from-061-to-070).
