#!/usr/bin/env bash
# Runs run.sh on each named repo in turn, for long unattended corpus runs (see "Queue" in tools/e2e/README.md).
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
limit=${MUTKT_REPO_TIMEOUT:-2700}
min_free=${MUTKT_MIN_FREE_GB:-10}
export MUTKT_E2E_TIME_BUDGET_MINUTES=${MUTKT_E2E_TIME_BUDGET_MINUTES:-20}
export MUTKT_E2E_NO_DAEMON=1

# The least free space among the places a run writes to. POSIX df: the fourth column is the available 1K blocks.
free_gb() {
  local gradle_home=${GRADLE_USER_HOME:-$HOME/.gradle}
  [[ -d $gradle_home ]] || gradle_home=$HOME
  df -Pk "$cache" "$reports" "$gradle_home" |
    awk 'NR > 1 { gb = int($4 / 1048576); if (min == "" || gb < min) min = gb } END { print min }'
}

# Processes whose environment holds this repo's marker. macOS hides the environment of Apple's own binaries; those are
# found as members of the group or children below.
marked_pids() {
  if [[ -d /proc/self ]]; then
    grep -lsxzF "MUTKT_E2E_RUN=$1" /proc/[0-9]*/environ | cut -d/ -f3
  else
    # The marker reaches awk by environment: as an argument it would show up in awk's own ps line.
    ps -axEww -o pid=,command= | mark="MUTKT_E2E_RUN=$1" awk 'index($0 " ", " " ENVIRON["mark"] " ") { print $1 }'
  fi
}

# Live processes of one run: its session's group and the marked ones (a forked Gradle daemon leaves the group), plus all
# their children when <children> is 1. Usage: repo_pids <group> <marker> <children>
repo_pids() {
  local seeds
  seeds=$(marked_pids "$2" | tr '\n' ' ')
  ps -A -o pid=,ppid=,pgid=,stat= | awk -v group="$1" -v seeds="$seeds" -v children="$3" '
    BEGIN { n = split(seeds, s, " "); for (i = 1; i <= n; i++) hit[s[i]] = 1 }
    $4 !~ /^Z/ { parent[$1] = $2; if ($3 == group) hit[$1] = 1 }
    END {
      do {
        more = 0
        if (children) for (p in parent) if (!(p in hit) && (parent[p] in hit)) { hit[p] = 1; more = 1 }
      } while (more)
      for (p in hit) if (p in parent) print p
    }'
}

# TERM, then KILL, until nothing of the run is left. After the first round only the group and the marker count: no pid is
# remembered, since it may belong to another process by then. Usage: kill_repo <group> <marker>
kill_repo() {
  local signal pids children=1
  for signal in TERM KILL KILL KILL; do
    pids=$(repo_pids "$1" "$2" "$children")
    [[ -n $pids ]] || return 0
    kill -"$signal" $pids 2>/dev/null
    children=0
    sleep 3
  done
  pids=$(repo_pids "$1" "$2" 0)
  [[ -z $pids ]] || echo "queue: processes survived SIGKILL: $(echo $pids)" >&2
}

run= marker=
trap '[[ -z $run ]] || kill_repo "$run" "$marker"; echo "queue: interrupted" >&2; exit 130' INT TERM HUP

# Runs a command under the wall-clock limit, then kills whatever it left. Sets rc and timed_out.
# Usage: limited <label> <output file> <command>...
limited() {
  local out=$2 start=$SECONDS
  marker=$$-$RANDOM-$1 timed_out=
  shift 2
  # A new session gives the run its own process group, on macOS too (no setsid command there).
  MUTKT_E2E_RUN=$marker python3 -I -c 'import os, sys; os.setsid(); os.execv(sys.argv[1], sys.argv[1:])' \
    "$@" >"$out" 2>&1 &
  run=$!
  # No coreutils timeout on macOS.
  while kill -0 "$run" 2>/dev/null; do
    if ((SECONDS - start >= limit)); then timed_out=yes; break; fi
    sleep 2
  done
  kill_repo "$run" "$marker"
  wait "$run" 2>/dev/null
  rc=$?
  run=
}

# Once for the whole queue, so every repo runs the same build of MutKt; retried, as a download can fail once.
# A caller that published already (perf-run.sh) sets MUTKT_E2E_PUBLISH=skip.
if [[ ${MUTKT_E2E_PUBLISH:-} != skip ]]; then
  export MUTKT_E2E_PUBLISH=only
  for attempt in 1 2 3; do
    echo "queue: publishing MutKt, attempt $attempt of 3"
    limited publish "$reports/publish.txt" "$e2e/run.sh" --corpus "$corpus"
    [[ -z $timed_out ]] && ((rc == 0)) && break
    if ((attempt == 3)); then
      echo "queue: stopped: MutKt was not published, see $reports/publish.txt" >&2
      exit 4
    fi
    sleep 10
  done
fi
export MUTKT_E2E_PUBLISH=skip

for name in "$@"; do
  if [[ -f $reports/queue.log ]] && awk -v n="$name" '$1 == n { found = 1 } END { exit !found }' "$reports/queue.log"; then
    echo "queue: $name already has a result, skipped"
    continue
  fi
  free=$(free_gb)
  if ((free < min_free)); then
    echo "queue: stopped before $name: $free GB free, below $min_free GB (MUTKT_MIN_FREE_GB)" >&2
    exit 3
  fi
  dir=$cache/repos/$name
  module_dir=$(python3 -I "$e2e/e2e.py" fields "$corpus" "$name" 2>/dev/null | awk -F'\t' '{ print $NF }')
  report_dir=$dir/${module_dir:+$module_dir/}build/reports/mutkt
  report=$report_dir/mutation-report.json timings=$report_dir/timings.json
  # build/ survives checkouts: a report left by an earlier run must not be taken for this one's.
  rm -f "$report" "$timings" "$reports/$name.json" "$reports/$name.timings.json"

  echo "queue: running $name"
  start=$SECONDS
  limited "$name" "$reports/$name.txt" "$e2e/run.sh" --corpus "$corpus" "$name"
  seconds=$((SECONDS - start))
  minutes=$((seconds / 60))

  status=PASS reason=
  if [[ -n $timed_out ]]; then
    status=FAIL rc=124 reason="timeout after $limit s"
  elif ((rc != 0)); then
    status=FAIL
    # The first FAIL row's detail, cut to 80 characters; a run that died before its table has none.
    reason=$(sed -n 's/^[^ ][^ ]* *FAIL  *//p' "$reports/$name.txt" | head -n 1 | cut -c1-80)
    reason=${reason:-runner stopped}
  fi
  free=$(free_gb)
  # A failure on a full disk says nothing about the repo: no result line, so a resumed queue runs it again.
  if [[ $status == FAIL && -z $timed_out ]] && ((free < min_free)); then
    rm -rf "${cache:?}/repos/${name:?}"
    echo "queue: stopped during $name: $free GB free, below $min_free GB (MUTKT_MIN_FREE_GB)" >&2
    exit 3
  fi
  copied=no
  [[ -f $report ]] && cp "$report" "$reports/$name.json" && copied=yes
  [[ -f $timings ]] && cp "$timings" "$reports/$name.timings.json"
  echo "$name status=$status rc=$rc minutes=$minutes seconds=$seconds report=$copied reason=$reason" >>"$reports/queue.log"
  # Only the repo that just finished is removed: its processes are gone, and the next checkout does not exist yet.
  if ((free < 30)); then rm -rf "${cache:?}/repos/${name:?}"; fi
done
