# Baseline 0.7.0: run-to-run noise

Source: tools/e2e/perf-run.sh, 12 repos x 3 runs x cold and warm, one run at a time on a MacBook with 11 cores (MutKt 0.7.0 plus the timing files of MUTKT-431 to 433). A noise band is (max - min) / median over the 3 runs of a repo and mode. Phases under one second in a run set are left out: their percentages mean nothing. Below, the median and the largest band over the repo and mode sets whose median phase is at least one second.

| phase | sets | median band | largest band |
|---|---|---|---|
| staging | 2 | 11% | 14% |
| generate | 4 | 5% | 66% |
| instrument | 2 | 7% | 9% |
| baseline | 18 | 8% | 20% |
| toFirstMutant | 22 | 6% | 53% |
| mutation | 22 | 4% | 22% |
| killConfirmation | 22 | 1% | 6% |
| reportWrite | 0 | n/a | n/a |
| wallSeconds | 24 | 2% | 51% |

The unstable sets are quicknovel cold (wall time, 51%: an 11 s run with a large spread) and dd-sdk-android warm (16%); judge a change on those two with more than three runs. A change to a phase counts only if it moves the median beyond the band of its repo (`phase_table.py --baseline`, with a 0.2 s floor).

Full table:

## Median seconds per phase (noise band: (max - min) / median)

### small

| repo | mode | staging | generate | instrument | baseline | toFirstMutant | mutation | killConfirmation | reportWrite | wallSeconds |
|---|---|---|---|---|---|---|---|---|---|---|
| kiwix | cold | 0.53 (23%) | 0.23 (19%) | 0.24 (29%) | 93.75 (3%) | 94.15 (3%) | 88.71 (1%) | 7.04 (0%) | 0.03 (18%) | 191.52 (1%) |
| kiwix | warm | 1.03 (14%) | 0.23 (11%) | 0.21 (18%) | 96.24 (2%) | 96.70 (2%) | 88.52 (0%) | 7.08 (1%) | 0.03 (14%) | 194.16 (1%) |
| dd-sdk-android | cold | 0.05 (33%) | 0.11 (18%) | 0.04 (26%) | 6.52 (18%) | 12.21 (4%) | 32.86 (5%) | 8.15 (2%) | 0.03 (20%) | 47.85 (5%) |
| dd-sdk-android | warm | 0.08 (49%) | 0.08 (3%) | 0.03 (12%) | 6.44 (2%) | 12.32 (19%) | 33.20 (22%) | 8.41 (3%) | 0.03 (11%) | 48.45 (16%) |
| alkaa | cold | 0.03 (6%) | 0.22 (5%) | 0.02 (0%) | 0.43 (20%) | 0.67 (11%) | 14.42 (2%) | 2.14 (1%) | 0.03 (19%) | 17.38 (2%) |
| alkaa | warm | 0.06 (36%) | 0.23 (16%) | 0.03 (18%) | 0.45 (7%) | 0.72 (2%) | 14.54 (0%) | 2.17 (1%) | 0.03 (16%) | 17.63 (0%) |

### medium

| repo | mode | staging | generate | instrument | baseline | toFirstMutant | mutation | killConfirmation | reportWrite | wallSeconds |
|---|---|---|---|---|---|---|---|---|---|---|
| firebase | cold | 0.04 (9%) | 0.11 (16%) | 0.03 (23%) | 9.08 (10%) | 9.23 (10%) | 47.37 (0%) | 23.93 (3%) | 0.03 (12%) | 80.90 (0%) |
| firebase | warm | 0.09 (5%) | 0.12 (3%) | 0.03 (0%) | 9.28 (9%) | 9.45 (8%) | 48.89 (4%) | 24.28 (5%) | 0.03 (13%) | 82.96 (5%) |
| davx5 | cold | 0.10 (119%) | 0.19 (4%) | 0.08 (8%) | 8.64 (6%) | 8.93 (6%) | 41.76 (2%) | 19.82 (1%) | 0.03 (35%) | 71.15 (2%) |
| davx5 | warm | 0.20 (12%) | 0.18 (4%) | 0.08 (8%) | 9.09 (7%) | 9.37 (6%) | 45.26 (4%) | 19.99 (1%) | 0.04 (6%) | 75.16 (1%) |
| auto-dev | cold | 0.03 (3%) | 0.55 (15%) | 0.08 (18%) | 0.92 (12%) | 1.55 (12%) | 9.81 (7%) | 6.96 (1%) | 0.05 (33%) | 18.66 (3%) |
| auto-dev | warm | 0.04 (37%) | 0.54 (10%) | 0.07 (23%) | 0.94 (3%) | 1.56 (6%) | 10.67 (4%) | 7.13 (1%) | 0.05 (33%) | 19.99 (2%) |

### large

| repo | mode | staging | generate | instrument | baseline | toFirstMutant | mutation | killConfirmation | reportWrite | wallSeconds |
|---|---|---|---|---|---|---|---|---|---|---|
| wordpress-fluxc | cold | 0.57 (15%) | 0.26 (8%) | 0.24 (59%) | 54.65 (2%) | 55.13 (2%) | 92.60 (4%) | 23.83 (0%) | 0.04 (8%) | 173.70 (2%) |
| wordpress-fluxc | warm | 1.12 (7%) | 0.26 (12%) | 0.25 (9%) | 55.83 (1%) | 56.33 (1%) | 96.24 (1%) | 24.27 (1%) | 0.05 (16%) | 178.83 (1%) |
| workflow-kotlin | cold | 0.11 (10%) | 0.32 (5%) | 0.05 (25%) | 3.89 (9%) | 4.28 (8%) | 197.59 (6%) | 6.31 (0%) | 0.05 (22%) | 208.45 (6%) |
| workflow-kotlin | warm | 0.19 (44%) | 0.31 (8%) | 0.06 (11%) | 3.96 (10%) | 4.37 (9%) | 203.44 (7%) | 6.58 (0%) | 0.06 (14%) | 214.95 (7%) |
| antennapod | cold | 0.01 (33%) | 0.15 (3%) | 0.02 (5%) | 3.15 (10%) | 3.33 (9%) | 143.84 (2%) | 9.46 (2%) | 0.04 (2%) | 156.86 (2%) |
| antennapod | warm | 0.02 (12%) | 0.16 (3%) | 0.02 (4%) | 3.33 (4%) | 3.52 (3%) | 151.97 (1%) | 9.58 (1%) | 0.05 (11%) | 165.26 (1%) |

### xlarge

| repo | mode | staging | generate | instrument | baseline | toFirstMutant | mutation | killConfirmation | reportWrite | wallSeconds |
|---|---|---|---|---|---|---|---|---|---|---|
| uhabits | cold | 0.06 (19%) | 0.83 (9%) | 0.15 (3%) | 2.91 (20%) | 10.75 (9%) | 195.69 (4%) | 14.50 (1%) | 0.10 (10%) | 214.70 (4%) |
| uhabits | warm | 0.13 (3%) | 0.81 (4%) | 0.16 (4%) | 3.05 (12%) | 11.24 (8%) | 205.43 (3%) | 14.88 (1%) | 0.11 (7%) | 225.51 (2%) |
| podroid | cold | 0.17 (9%) | 4.00 (6%) | 0.78 (3%) | 1.23 (9%) | 6.00 (6%) | 137.76 (4%) | 22.52 (0%) | 0.24 (19%) | 166.98 (3%) |
| podroid | warm | 0.24 (31%) | 4.31 (2%) | 0.80 (7%) | 1.24 (2%) | 6.34 (2%) | 134.38 (8%) | 22.96 (6%) | 0.23 (3%) | 164.55 (7%) |
| quicknovel | cold | 0.27 (66%) | 7.42 (66%) | 1.51 (9%) | 1.00 (23%) | 9.94 (53%) | 0.03 (15%) | 0.00 (0%) | 0.32 (26%) | 10.85 (51%) |
| quicknovel | warm | 0.41 (46%) | 7.62 (4%) | 1.49 (5%) | 0.85 (2%) | 9.96 (4%) | 0.03 (26%) | 0.00 (0%) | 0.27 (10%) | 11.04 (1%) |
