#!/usr/bin/env bash
# Checks CHANGELOG.md (no duplicate bullet within a version, versions newest first, an rc below its final version) and that
# the plugin snippets of the README and the guides use the newest released version.
# Usage: tools/release/changelog-check.sh. ROOT points it at another tree.
set -euo pipefail
export LC_ALL=C

root=${ROOT:-$(cd "$(dirname "$0")/../.." && pwd)}
changelog="$root/CHANGELOG.md"

# Duplicate bullets: the same line twice under one version heading.
dups=$(awk '
  /^## \[/ { delete seen; heading = $0; next }
  /^- / { if (seen[substr($0, 1, 60)]++) print heading ": " substr($0, 1, 80) }
' "$changelog")
[[ -z "$dups" ]] || { printf 'changelog-check: duplicate entries\n%s\n' "$dups" >&2; exit 1; }

# Sort key of a version: a final release sorts above its pre-releases (1.0.0 above 1.0.0-rc.1).
key() {
  local v=$1 core=${1%%-*} pre=
  [[ "$v" == *-* ]] && pre=${v#*-}
  IFS=. read -r a b c <<<"$core"
  if [[ -z "$pre" ]]; then printf '%05d.%05d.%05d.1.0\n' "$a" "$b" "$c"
  else printf '%05d.%05d.%05d.0.%s\n' "$a" "$b" "$c" "$(awk -F. '{ for (i = 1; i <= NF; i++) printf (i < NF ? "%s." : "%s"), ($i ~ /^[0-9]+$/ ? sprintf("%05d", $i) : $i) }' <<<"$pre")"; fi
}
prev=
latest=
while IFS= read -r version; do
  [[ "$version" == Unreleased ]] && continue
  k=$(key "$version")
  if [[ -n "$prev" && ! "$k" < "$prev" ]]; then
    echo "changelog-check: $version is listed below an older or equal version" >&2; exit 1
  fi
  prev=$k
  [[ -z "$latest" && "$version" != *-* ]] && latest=$version
done < <(sed -nE 's/^## \[([^]]+)\].*/\1/p' "$changelog")

[[ -n "$latest" ]] || { echo "changelog-check: no released version in $changelog" >&2; exit 1; }
snippets=("$root/README.md" "$root/docs/index.md" "$root/docs/getting-started.md" "$root/docs/ANDROID.md" "$root/docs/kmp.md")
bad=$(grep -nE 'io\.github\.rodrigotimoteo\.mutkt["'"'"']\)? version ["'"'"']' "${snippets[@]}" | grep -v "version [\"']$latest[\"']" || true)
[[ -z "$bad" ]] || { printf 'changelog-check: plugin snippets not at %s\n%s\n' "$latest" "$bad" >&2; exit 1; }
echo "changelog-check passed (latest release $latest)"
