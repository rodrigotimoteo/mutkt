#!/usr/bin/env bash
# Runs the performance set (tools/e2e/perf/set.json) for variance measurement, see "Performance set" in tools/e2e/README.md.
# Usage: tools/e2e/perf-run.sh <out dir>
#
# For each repo, repeat n and mode, strictly one after the other (a clean timing needs an idle machine), through queue.sh:
#   cold  the checkout's ignored files (build outputs and the project's .gradle cache) are deleted first, so the run
#         compiles and configures from scratch; the Gradle user home (downloaded dependencies) stays.
#   warm  the same checkout re-run straight after its cold run, with build outputs and caches present but the
#         MutKt result history (build/mutkt/history.json) deleted: with it every mutant is reused and the
#         mutation phase measures nothing.
# Both modes build with --no-daemon (queue.sh's rule), so no daemon state separates them. Unsampled, 60 minute budget.
#
# Writes <out>/<name>/<mode>-<n>.timings.json, .json (the report) and .txt (run.sh's output). A run that wrote no
# timings.json is reported FAIL and runs again on the next call; one with a timings file is skipped.
# PERF_DRY_RUN=1 prints the planned runs ("<name> <mode> <n>"), one per line, and runs nothing. PERF_SET picks another set file.
set -uo pipefail

e2e=$(cd "$(dirname "$0")" && pwd)
[[ $# -eq 1 ]] || { echo "usage: perf-run.sh <out dir>" >&2; exit 2; }
out=$1
set_file=${PERF_SET:-$e2e/perf/set.json}
corpus=$e2e/perf/corpus.json
cache=${MUTKT_E2E_CACHE:-$HOME/.cache/mutkt-e2e}
export MUTKT_E2E_CACHE=$cache
export MUTKT_E2E_TIME_BUDGET_MINUTES=60
export MUTKT_REPO_TIMEOUT=${MUTKT_REPO_TIMEOUT:-4500}
unset MUTKT_E2E_SAMPLE_PERCENT

planned=$(python3 -I -c '
import json, sys
s = json.load(open(sys.argv[1]))
for names in s["buckets"].values():
    for name in names:
        for n in range(1, s["repeats"] + 1):
            for mode in s["modes"]:
                print(name, mode, n)
' "$set_file") || { echo "perf-run: cannot read $set_file" >&2; exit 2; }

if [[ -n ${PERF_DRY_RUN:-} ]]; then
  echo "$planned"
  exit 0
fi

mkdir -p "$out"
out=$(cd "$out" && pwd)
published=
# Descriptor 3, so a child that reads stdin cannot swallow the plan.
while read -r name mode n <&3; do
  base=$out/$name/$mode-$n
  [[ ! -f $base.timings.json ]] || continue
  mkdir -p "$out/$name"
  work=$out/$name/work-$mode-$n
  rm -rf "$work"
  # Ignored files only: queue.sh's checkout keeps them, so a warm run finds them.
  if [[ $mode == cold && -d $cache/repos/$name/.git ]]; then git -C "$cache/repos/$name" clean -qfdX; fi
  if [[ $mode == warm && -d $cache/repos/$name ]]; then
    find "$cache/repos/$name" -path '*/build/mutkt/history.json' -type f -delete
  fi
  # The first run publishes MutKt (queue.sh's own step); the others reuse it.
  [[ -z $published ]] || export MUTKT_E2E_PUBLISH=skip
  "$e2e/queue.sh" "$corpus" "$work" "$name" >"$out/$name/$mode-$n.queue.txt" 2>&1
  queue_rc=$?
  if ((queue_rc == 3 || queue_rc == 4 || queue_rc == 130)); then
    echo "perf-run: stopped at $name $mode $n (queue exit $queue_rc), see $out/$name/$mode-$n.queue.txt" >&2
    exit "$queue_rc"
  fi
  published=yes
  seconds=$(sed -n 's/.* seconds=\([0-9]*\).*/\1/p' "$work/queue.log" 2>/dev/null)
  [[ -f $work/$name.txt ]] && mv "$work/$name.txt" "$base.txt"
  [[ -f $work/$name.json ]] && mv "$work/$name.json" "$base.json"
  if [[ -f $work/$name.timings.json ]]; then
    mv "$work/$name.timings.json" "$base.timings.json"
    echo "$name $mode $n ${seconds:-n/a}"
  else
    echo "$name $mode $n FAIL no timings.json (see $base.txt)"
  fi
  rm -rf "$work"
done 3<<<"$planned"
