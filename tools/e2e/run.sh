#!/usr/bin/env bash
# Runs MutKt, built from this working tree, on the pinned repos of a corpus and checks each report against its
# expectations. Local only (see tools/e2e/README.md).
# Usage: tools/e2e/run.sh [--corpus <corpus.json>] [repo name]
set -euo pipefail

e2e=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$e2e/../.." && pwd)
corpus=$e2e/corpus.json
if [[ ${1:-} == --corpus ]]; then
  corpus=$(cd "$(dirname "${2:?--corpus needs a file}")" && pwd)/$(basename "$2")
  shift 2
fi
only=${1:-}
cache=${MUTKT_E2E_CACHE:-$HOME/.cache/mutkt-e2e}
local_repo=$root/build/e2e-repo
json() { python3 -I "$e2e/e2e.py" "$@"; }

# JAVA_HOME of JDK $1: $MUTKT_JDKS/jdk-<N> when set or when macOS's java_home is absent (Linux: default ~/jdks).
find_jdk() {
  local dir
  if [[ -z ${MUTKT_JDKS:-} && -x /usr/libexec/java_home ]]; then
    /usr/libexec/java_home -v "$1" 2>/dev/null || echo "no JDK $1 installed" >&2
  else
    dir=${MUTKT_JDKS:-$HOME/jdks}/jdk-$1
    if [[ -x $dir/bin/java ]]; then echo "$dir"; else echo "no JDK $1: expected $dir (MUTKT_JDKS moves the directory)" >&2; return 1; fi
  fi
}

[[ -f $corpus ]] || { echo "no corpus at $corpus" >&2; exit 1; }
# Fails before any clone when the corpus or the repo name is wrong.
fields=$(json fields "$corpus" ${only:+"$only"})
mkdir -p "$cache/repos" "$cache/logs"

version=${MUTKT_E2E_VERSION:-0.0.0-e2e}
# queue.sh sets it: a Gradle daemon from an earlier build would escape its process-tree kill, and the kill must not take
# a Kotlin daemon that other builds share.
daemon_args=${MUTKT_E2E_NO_DAEMON:+--no-daemon -Pkotlin.compiler.execution.strategy=in-process}
# queue.sh publishes once (only), then runs each repo without publishing (skip).
if [[ ${MUTKT_E2E_PUBLISH:-} != skip ]]; then
  echo "Publishing MutKt $version to $local_repo"
  env -u ORG_GRADLE_PROJECT_signingInMemoryKey "$root/gradlew" -p "$root" -q $daemon_args publishAllPublicationsToCentralRepository \
    "-Pmutkt.version=$version" "-Pmutkt.publishUrl=file://$local_repo"
fi
[[ ${MUTKT_E2E_PUBLISH:-} != only ]] || exit 0

# Checks out the pinned commit into a clean tree, keeping build outputs so reruns stay incremental.
checkout() {
  local dir=$1 url=$2 commit=$3
  [[ -d $dir/.git ]] || git init -q "$dir"
  # Some builds read the remote (owncloud: git remote -v); fetching by URL adds none.
  git -C "$dir" remote get-url origin >/dev/null 2>&1 || git -C "$dir" remote add origin "$url"
  git -C "$dir" cat-file -e "$commit^{commit}" 2>/dev/null || git -C "$dir" fetch -q --depth 1 "$url" "$commit"
  git -C "$dir" checkout -q --force --detach "$commit"
  git -C "$dir" clean -qfd
  # A failed submodule fetch is tolerated: the build then says what is missing.
  git -C "$dir" submodule update -q --init --recursive || true
  [[ ! -f $dir/gradlew ]] || chmod +x "$dir/gradlew"
}

# Prints one result line: PASS or FAIL, then the details. Gradle's output goes to the log.
run_repo() {
  local name=$1 url=$2 commit=$3 module=$4 jdk=$5 apply=$6 patch=$7 module_dir=$8
  local dir=$cache/repos/$name log=$cache/logs/$name.log
  local expect=$(dirname "$corpus")/expectations/$name.json
  [[ -f $expect ]] || { echo "FAIL no expectations file $expect"; return; }
  checkout "$dir" "$url" "$commit" >"$log" 2>&1 || { echo "FAIL checkout failed (log: $log)"; return; }
  local written
  written=$(json write-files "$corpus" "$name" "$dir" 2>&1) || { echo "FAIL $written"; return; }
  # Small machines (the 15 GB test box) lose Gradle daemons to the OOM killer: daemons from earlier repos linger, so each build runs without a daemon.
  local low_mem_args=
  if [[ -r /proc/meminfo ]] && (( $(awk '/MemTotal/ { print int($2 / 1048576) }' /proc/meminfo) < 20 )); then
    low_mem_args="-Dorg.gradle.jvmargs=-Xmx3g -Dkotlin.daemon.jvm.options=-Xmx1536m --max-workers=2 --no-daemon -Pkotlin.compiler.execution.strategy=in-process"
  fi
  # A project without a wrapper is built with MutKt's own (8.11+).
  local gw=$dir/gradlew
  [[ -f $gw ]] || gw=$root/gradlew
  if [[ $apply == patch ]]; then
    git -C "$dir" apply "$(dirname "$corpus")/$patch" >>"$log" 2>&1 || { echo "FAIL patch $patch does not apply"; return; }
  fi
  json entry "$corpus" "$name" >"$cache/logs/$name.entry.json"
  # The cache does not track the entry file the init script reads, so a reused cache keeps the previous settings.
  rm -rf "$dir/.gradle/configuration-cache"
  local task=${module%:}:mutkt
  local java_home gradle_args=() arg args_text
  args_text=$(json gradle-args "$corpus" "$name" 2>&1) || { echo "FAIL $args_text"; return; }
  [[ -z $args_text ]] || while IFS= read -r arg; do gradle_args+=("$arg"); done <<<"$args_text"
  java_home=$(find_jdk "$jdk" 2>&1) || { echo "FAIL $java_home"; return; }
  # --no-scan is the only switch that beats a build's own publishing.onlyIf { true }: Develocity ORs every onlyIf.
  # Lenient verification: the init script adds MutKt's artifacts, which no repo's verification metadata lists.
  # Run from the repo: some builds read files relative to the working directory (pluto's version.properties).
  build() {
    (cd "$dir" && JAVA_HOME=$java_home "$gw" $daemon_args $low_mem_args --no-scan --dependency-verification lenient \
      --init-script "$e2e/mutkt-e2e.init.gradle" \
      "-Dmutkt.e2e.repo=file://$local_repo" "-Dmutkt.e2e.version=$version" "-Dmutkt.e2e.entry=$cache/logs/$name.entry.json" \
      "-Dmutkt.e2e.samplePercent=${MUTKT_E2E_SAMPLE_PERCENT:-}" "-Dmutkt.e2e.timeBudgetMinutes=${MUTKT_E2E_TIME_BUDGET_MINUTES:-}" \
      "$@" ${gradle_args[@]+"${gradle_args[@]}"} "$task") >>"$log" 2>&1
  }
  local built=true
  if ! build; then
    # See the init script: such a build takes MutKt from its pluginManagement repositories alone.
    if grep -q "you cannot add repositories to 'buildscript.repositories'" "$log"; then
      build -Dmutkt.e2e.pluginRepositoriesOnly=true || built=false
    else
      built=false
    fi
  fi
  # Scans carry the user name, host name and paths: one that got out anyway must not go unnoticed.
  if grep -Eq 'Publishing build scan|gradle\.com/s/' "$log"; then
    echo "FAIL build scan published: delete it at the URL in the log (log: $log)"
    return
  fi
  if [[ $built == false ]]; then
    echo "FAIL $task failed (log: $log)"
    grep -q 'MutKt cannot load the Android Gradle plugin' "$log" && echo "  AGP is not visible to MutKt: use patch mode"
    return
  fi
  local report=$dir/$module_dir/build/reports/mutkt/mutation-report.json
  local checked
  if checked=$(json check "$expect" "$report" 2>&1); then echo "PASS $checked"; else echo "FAIL $checked"; fi
}

results=()
while IFS=$'\t' read -r name url commit module jdk apply patch module_dir; do
  echo "Running $name ($module at ${commit:0:12})"
  # A repo that fails, even with a non-zero status, is a FAIL row: the loop goes on to the next repo.
  if ! outcome=$(run_repo "$name" "$url" "$commit" "$module" "$jdk" "$apply" "$patch" "$module_dir"); then
    [[ $outcome == FAIL* ]] || outcome="FAIL runner stopped: ${outcome:-no output}"
  fi
  results+=("$name"$'\t'"$outcome")
done <<<"$fields"

status=0
echo
printf '%-28s %-6s %s\n' REPO RESULT DETAIL
for result in "${results[@]}"; do
  name=${result%%$'\t'*}
  outcome=${result#*$'\t'}
  printf '%-28s %-6s %s\n' "$name" "${outcome%% *}" "${outcome#* }"
  [[ $outcome == PASS* ]] || status=1
done
exit "$status"
