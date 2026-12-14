#!/usr/bin/env bash
# Runs MutKt, built from this working tree, and PITest on the same module, targetClasses, JDK and thread count of each
# corpus repo, then keeps both reports, logs and wall times. Results: docs/vs-pitest.md. No time limit: PITest never
# returned on kotlin-process, where a test's "cat" child never exited.
# Usage: tools/e2e/vs-pitest.sh [--corpus <corpus.json>] <repo name>...
# MUTKT_VS_THREADS (default 4), MUTKT_VS_TOOLS (default "mutkt pitest"), MUTKT_VS_CACHE, MUTKT_E2E_PUBLISH=skip.
set -euo pipefail

e2e=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$e2e/../.." && pwd)
corpus=$e2e/corpus.json
if [[ ${1:-} == --corpus ]]; then
  corpus=$(cd "$(dirname "${2:?--corpus needs a file}")" && pwd)/$(basename "$2")
  shift 2
fi
[[ $# -gt 0 ]] || { echo "usage: vs-pitest.sh [--corpus <corpus.json>] <repo name>..." >&2; exit 1; }
cache=${MUTKT_VS_CACHE:-$HOME/.cache/mutkt-vs-pitest}
threads=${MUTKT_VS_THREADS:-4}
tools=${MUTKT_VS_TOOLS:-mutkt pitest}
version=0.0.0-e2e
local_repo=$root/build/e2e-repo

[[ ${MUTKT_E2E_PUBLISH:-} == skip ]] || MUTKT_E2E_PUBLISH=only "$e2e/run.sh" --corpus "$corpus"

# Runs one Gradle invocation of the current repo with the current tool's init script.
gradle_run() {
  (cd "$dir" && JAVA_HOME=$java_home "$gw" --no-daemon --no-scan --no-build-cache --no-configuration-cache \
    -Dorg.gradle.unsafe.isolated-projects=false \
    --dependency-verification lenient --init-script "$init" "-Dmutkt.e2e.repo=file://$local_repo" \
    "-Dmutkt.e2e.version=$version" "-Dmutkt.e2e.entry=$out/entry.json" "-Dmutkt.vs.threads=$threads" \
    ${gradle_args[@]+"${gradle_args[@]}"} "$@")
}

run_repo() {
  local name=$1 url commit module jdk variant
  IFS=$'\t' read -r _ url commit module jdk _ < <(python3 -I "$e2e/e2e.py" fields "$corpus" "$name")
  dir=$cache/repos/$name out=$cache/results/$name
  mkdir -p "$dir" "$out"
  [[ -d $dir/.git ]] || git init -q "$dir"
  git -C "$dir" remote get-url origin >/dev/null 2>&1 || git -C "$dir" remote add origin "$url"
  git -C "$dir" cat-file -e "$commit^{commit}" 2>/dev/null || git -C "$dir" fetch -q --depth 1 origin "$commit"
  git -C "$dir" checkout -q --force --detach "$commit"
  git -C "$dir" submodule update -q --init --recursive || true
  chmod +x "$dir/gradlew"
  python3 -I "$e2e/e2e.py" write-files "$corpus" "$name" "$dir"
  python3 -I "$e2e/vs-pitest.py" entry "$corpus" "$name" "$threads" >"$out/entry.json"
  gw=$dir/gradlew
  gradle_args=()
  local arg
  while IFS= read -r arg; do [[ -z $arg ]] || gradle_args+=("$arg"); done \
    < <(python3 -I "$e2e/e2e.py" gradle-args "$corpus" "$name")
  java_home=$(/usr/libexec/java_home -v "$jdk" 2>/dev/null || echo "${MUTKT_JDKS:-$HOME/jdks}/jdk-$jdk")

  variant=$(python3 -I -c 'import json,sys; v=json.load(open(sys.argv[1])).get("variant"); print(v[0].upper()+v[1:] if v else "")' "$out/entry.json")
  local prefix=${module%:} test_task=test pitest_task=pitest tool task start status
  [[ -z $variant ]] || { test_task=test${variant}UnitTest pitest_task=pitest$variant; }

  for tool in $tools; do
    if [[ $tool == mutkt ]]; then init=$e2e/mutkt-e2e.init.gradle task=mutkt; else init=$e2e/vs-pitest.init.gradle task=$pitest_task; fi
    # Untimed: compiles and runs the suite under this tool's init script, so the timed run below compiles nothing.
    status=0
    gradle_run "$prefix:$test_task" >"$out/$tool.prime.log" 2>&1 || status=$?
    echo "$name $tool: unit tests exit $status"
    # MutKt reuses results from its history file, which would time a second run as a fraction of a first one.
    find "$dir" -path '*/build/mutkt/history.json' -delete
    touch "$out/$tool.start"
    start=$(date +%s)
    status=0
    gradle_run "$prefix:$task" --rerun >"$out/$tool.log" 2>&1 || status=$?
    printf '%s\t%s\t%s\t%s\n' "$tool" "$(($(date +%s) - start))" "$status" "$(uptime | sed 's/.*averages*: //')" \
      >"$out/$tool.time"
    echo "$name $tool: exit $status, $(cut -f2 "$out/$tool.time")s"
    rm -f "$out/$tool.report"
    local report
    report=$(find "$dir" -path '*/build/reports/*' \( -name mutation-report.json -o -name mutations.xml \) -newer "$out/$tool.start" |
      grep "/$([[ $tool == mutkt ]] && echo mutkt || echo pitest)/" | head -1) || true
    [[ $status != 0 || -z $report ]] || cp "$report" "$out/$tool.report"
  done
}

for name in "$@"; do
  run_repo "$name" || echo "$name: stopped before both runs" >&2
done
python3 -I "$e2e/vs-pitest.py" table "$cache/results" "$@"
