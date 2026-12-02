#!/usr/bin/env bash
# Runs the Plugin Portal upload command, then waits until the Portal serves the plugin marker.
# A version the Portal holds or never serves fails the job (the wait ends with a non-zero exit).
# Usage: tools/release/publish-plugin.sh <version> <wait-seconds> <upload command...>
set -euo pipefail

version=${1:?usage: publish-plugin.sh <version> <wait-seconds> <upload command...>}
wait_seconds=${2:?usage: publish-plugin.sh <version> <wait-seconds> <upload command...>}
shift 2
(($#)) || { echo "usage: publish-plugin.sh <version> <wait-seconds> <upload command...>" >&2; exit 2; }
here=$(cd "$(dirname "$0")" && pwd)

"$@"
"$here/published.sh" plugin-portal "$version" "$wait_seconds"
