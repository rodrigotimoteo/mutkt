#!/usr/bin/env bash
# Self-test of the e2e runner on a local fixture: one repo whose build fails, one whose expectations hold, one whose
# expectations fail, one whose log shows a build scan upload and one whose files leave the checkout. The fixture's
# included build has exclusive repository content, which the init script must leave alone.
# Usage: tools/e2e/selftest/run.sh
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../../.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fail() { echo "selftest: $*" >&2; exit 1; }

# The fixture becomes a git repository with the root's Gradle wrapper, like a real corpus repo.
cp -R "$here/fixture" "$work/fixture"
cp -R "$root/gradle" "$root/gradlew" "$work/fixture/"
rm -f "$work/fixture/gradle/libs.versions.toml"
git -C "$work/fixture" init -q
git -C "$work/fixture" add -A
git -C "$work/fixture" -c user.name=e2e -c user.email=e2e@example.invalid commit -q -m fixture
commit=$(git -C "$work/fixture" rev-parse HEAD)

mkdir "$work/corpus"
cp -R "$here/expectations" "$work/corpus/"
sed -e "s|@FIXTURE_URL@|$work/fixture|" -e "s|@FIXTURE_COMMIT@|$commit|" "$here/corpus.json" >"$work/corpus/corpus.json"
export MUTKT_E2E_CACHE="$work/cache"

if "$root/tools/e2e/run.sh" --corpus "$work/corpus/corpus.json" | tee "$work/all.txt"; then
  fail "the whole corpus passed, but fixture-fail must fail"
fi
grep -Eq '^fixture-broken +FAIL +:lib:mutkt failed ' "$work/all.txt" || fail "fixture-broken did not fail its build"
grep -Eq '^fixture-pass +PASS ' "$work/all.txt" || fail "fixture-pass did not pass"
grep -Eq '^fixture-fail +FAIL ' "$work/all.txt" || fail "fixture-fail did not fail"
grep -Eq '^fixture-leak +FAIL +build scan published: ' "$work/all.txt" || fail "fixture-leak did not fail on its scan"
grep -Eq '^fixture-escape +FAIL +fixture-escape: files path ' "$work/all.txt" || fail "fixture-escape did not fail"
[[ ! -e $work/cache/repos/escaped.txt && ! -e $work/cache/repos/fixture-escape/inside.txt ]] ||
  fail "fixture-escape wrote a file"

checkout=$work/cache/repos/fixture-pass
[[ $(git -C "$checkout" remote get-url origin) == "$work/fixture" ]] || fail "the checkout has no origin remote"
[[ $(<"$checkout/local.properties") == e2e.placeholder=unused ]] || fail "local.properties was not written"
[[ -f $checkout/nested/dir/empty.properties && ! -s $checkout/nested/dir/empty.properties ]] ||
  fail "the empty nested file was not written"

# Absolute paths, "..", and a symlink in the repo that points outside it are refused too.
mkdir "$work/outside" "$work/target"
ln -s "$work/outside" "$work/target/link"
for path in "$work/outside/absolute" a/../../outside/dots link/symlink ""; do
  printf '{"repos": [{"name": "bad", "files": {"%s": "x"}}]}' "$path" >"$work/bad.json"
  python3 -I "$root/tools/e2e/e2e.py" write-files "$work/bad.json" bad "$work/target" 2>/dev/null &&
    fail "files path '$path' was accepted"
done
[[ -z $(ls -A "$work/outside") ]] || fail "a refused files path was written"

"$root/tools/e2e/run.sh" --corpus "$work/corpus/corpus.json" fixture-pass | tee "$work/one.txt" ||
  fail "fixture-pass alone failed"
grep -q '^fixture-fail' "$work/one.txt" && fail "running fixture-pass alone also ran fixture-fail"
echo "selftest passed"
