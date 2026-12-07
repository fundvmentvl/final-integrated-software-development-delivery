#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
DOCKER=${DOCKER:-docker}
command -v "$DOCKER" >/dev/null 2>&1 || DOCKER=/Applications/Docker.app/Contents/Resources/bin/docker
[[ ! -d .workflow-lock ]] || { echo 'A workflow may be running; stop before this check.' >&2;exit 1; }
PROBE=src/main/java/concurrent_reservation_service/IntentionalBuildFailure.java
[[ ! -e "$PROBE" ]] || { echo 'Probe already exists; refusing overwrite';exit 1; }
BEFORE=$("$DOCKER" inspect cen4025-final-demo --format '{{.Id}} {{.Image}}')
RELEASE_BEFORE=$(curl -sf http://localhost:8083/api/release | jq -er .release)
trap 'rm -f "$PROBE"' EXIT
printf 'package concurrent_reservation_service; public class IntentionalBuildFailure { invalid Java syntax }\n' > "$PROBE"
set +e
bash scripts/workflow.sh
rc=$?
set -e
rm "$PROBE";trap - EXIT
[[ "$rc" != 0 ]] || { echo 'Expected workflow failure';exit 1; }
AFTER=$("$DOCKER" inspect cen4025-final-demo --format '{{.Id}} {{.Image}}')
[[ "$BEFORE" == "$AFTER" ]]
RELEASE_AFTER=$(curl -sf http://localhost:8083/api/release | jq -er .release)
[[ "$RELEASE_AFTER" == "$RELEASE_BEFORE" ]]
echo "FAILURE CHECK PASSED: inner workflow exit=$rc; deployed container and image unchanged; release=$RELEASE_AFTER"
echo "$AFTER"
