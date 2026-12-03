#!/usr/bin/env bash
# Runs run.sh on each named repo in turn and keeps its Stryker report, for long corpus runs on a small disk. Each repo
# is removed after its run when its report was copied and less than 30 GB is free; a failed run never stops the queue.
# Usage: tools/e2e/queue.sh <corpus.json> <reports-dir> <repo>...
set -uo pipefail

e2e=$(cd "$(dirname "$0")" && pwd)
[[ $# -ge 3 ]] || { echo "usage: queue.sh <corpus.json> <reports-dir> <repo>..." >&2; exit 2; }
corpus=$1 reports=$2
shift 2
mkdir -p "$reports"
reports=$(cd "$reports" && pwd)
cache=${MUTKT_E2E_CACHE:-$HOME/.cache/mutkt-e2e}
export MUTKT_E2E_CACHE=$cache
mkdir -p "$cache"

# POSIX df: the fourth column is the available 1K blocks.
free_gb() { df -Pk "$cache" | awk 'NR == 2 { print int($4 / 1048576) }'; }

for name in "$@"; do
  start=$SECONDS
  "$e2e/run.sh" --corpus "$corpus" "$name" >"$reports/$name.txt" 2>&1 &
  run=$!
  # No coreutils timeout on macOS: a watchdog stops a repo that exceeds MUTKT_REPO_TIMEOUT seconds.
  (sleep "${MUTKT_REPO_TIMEOUT:-5400}" && kill "$run" 2>/dev/null && pkill -f "cache/repos/$name/") 2>/dev/null &
  dog=$!
  wait "$run"
  rc=$?
  kill "$dog" 2>/dev/null
  pkill -f "cache/repos/$name/" || true
  minutes=$(((SECONDS - start) / 60))
  dir=$cache/repos/$name
  module_dir=$(python3 -I "$e2e/e2e.py" fields "$corpus" "$name" | awk -F'\t' '{ print $NF }')
  report=
  [[ -n $module_dir && -d $dir/$module_dir ]] &&
    report=$(find "$dir/$module_dir" -path '*/build/reports/mutkt/mutation-report.json' 2>/dev/null | head -n 1)
  copied=no
  [[ -n $report ]] && cp "$report" "$reports/$name.json" && copied=yes
  # The first FAIL row's detail, cut to 80 characters; a run that died before its table has none.
  reason=$(sed -n 's/^[^ ][^ ]* *FAIL  *//p' "$reports/$name.txt" | head -n 1 | cut -c1-80)
  echo "$name rc=$rc minutes=$minutes report=$copied reason=$reason" >>"$reports/queue.log"
  # Only the repo that just finished is removed: its run has ended, and the next repo's checkout does not exist yet.
  if [[ $copied == yes && -d $dir && $(free_gb) -lt 30 ]]; then rm -rf "${cache:?}/repos/${name:?}"; fi
done
