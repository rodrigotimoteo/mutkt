# Benchmark

MutKt on 10 open-source repos from the end-to-end suite. Each repo is pinned to a commit and checked against its expectations. Numbers are from the release-gate run of v0.6.0 (master `2c25bd1`, 2026-11-29), identical to those of v0.6.0-rc.2.

Score is (Killed + Timeout) / (mutants - ERROR), as in the console summary. NoCoverage mutants count against it.

| Repo | Kind | Test style | Mutants | Score | Killed / Survived / NoCoverage / Timeout | Wall time | Machine |
|---|---|---|---|---|---|---|---|
| nowinandroid | android-app | vintage, coroutines | 49 | 51.0% | 25 / 10 / 14 / 0 | 49s | MacBook, 11 cores |
| architecture-samples | android-app | vintage, coroutines | 149 | 56.4% | 84 / 4 / 61 / 0 | 42s | MacBook, 11 cores |
| tusky | android-app | vintage, robolectric, coroutines | 757 | 27.7% | 186 / 43 / 504 / 24 | 5m54s | MacBook, 11 cores |
| chucker | android-lib | jupiter, vintage, robolectric, mockk, coroutines | 812 | 38.8% | 312 / 50 / 447 / 3 | 4m56s | MacBook, 11 cores |
| pluto | android-lib | vintage, robolectric | 352 | 1.1% | 4 / 0 / 348 / 0 | 46s | MacBook, 11 cores |
| strikt | jvm-lib | jupiter | 425 | 82.6% | 351 / 15 / 59 / 0 | 48s | MacBook, 11 cores |
| spring-petclinic-kotlin | jvm-app | jupiter, mockk | 61 | 77.0% | 45 / 9 / 5 / 2 | 1m40s | MacBook, 11 cores |
| gradle-semver-plugin | jvm-lib | kotest | 182 | 16.5% | 30 / 0 / 152 / 0 | 26s | MacBook, 11 cores |
| http4k | jvm-lib | jupiter | 71 | 84.5% | 60 / 7 / 4 / 0 | 1m12s | MacBook, 11 cores |
| diffuse | jvm-app | vintage | 280 | 23.2% | 65 / 11 / 204 / 0 | 14s | MacBook, 11 cores |
