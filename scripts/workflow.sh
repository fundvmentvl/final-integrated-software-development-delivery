#!/usr/bin/env bash
# Single initiating action: build, test, package, candidate checks, deploy, verify.
set -Eeuo pipefail
cd "$(dirname "$0")/.."
DOCKER=${DOCKER:-docker}
command -v "$DOCKER" >/dev/null 2>&1 || DOCKER=/Applications/Docker.app/Contents/Resources/bin/docker
for tool in curl jq shasum; do command -v "$tool" >/dev/null || { echo "Missing $tool" >&2;exit 1; };done
[[ -f .env ]] || { echo 'Create the ignored .env file with RESERVATION_API_KEY first.' >&2;exit 1; }
KEY=$(sed -n 's/^RESERVATION_API_KEY=//p' .env)
[[ ${#KEY} -ge 24 ]] || { echo 'Configured API key is too short.' >&2;exit 1; }
"$DOCKER" info >/dev/null
mkdir .workflow-lock 2>/dev/null || { echo 'Workflow lock exists; check active work before removing it.' >&2;exit 1; }
RUN_ID="$(date -u +%Y%m%dT%H%M%SZ)-$$"
LOG_DIR="evidence/logs/$RUN_ID"
mkdir -p "$LOG_DIR"
exec > >(tee "$LOG_DIR/workflow.log") 2>&1
SERVICE=cen4025-final-demo
CANDIDATE="cen4025-final-candidate-$$"
BACKUP="cen4025-final-backup-$$"
VOLUME=cen4025-final-demo-data
STAGE=preflight
PROMOTING=0
BACKED_UP=0
OLD_STOPPED=0
cleanup() {
  rc=$?;trap - EXIT
  if (( rc != 0 ));then
    echo "WORKFLOW FAILED stage=$STAGE exit=$rc"
    if (( PROMOTING ));then
      "$DOCKER" logs "$SERVICE" > "$LOG_DIR/failed-runtime.log" 2>&1 || true
      "$DOCKER" rm -f "$SERVICE" >/dev/null 2>&1 || true
      if (( BACKED_UP ));then "$DOCKER" rename "$BACKUP" "$SERVICE";"$DOCKER" start "$SERVICE";echo 'Previous container restarted; data is not rolled back.';fi
    elif (( OLD_STOPPED ));then
      "$DOCKER" start "$SERVICE" >/dev/null 2>&1 || true
    fi
  fi
  "$DOCKER" rm -f "$CANDIDATE" >/dev/null 2>&1 || true
  rmdir .workflow-lock || true
  echo "Evidence directory: $LOG_DIR"
  exit "$rc"
}
trap cleanup EXIT
RELEASE=$(sed -n 's/^app.release=//p' src/main/resources/application.properties | tr -d '\r')
[[ "$RELEASE" == 3.0.0 || "$RELEASE" == 3.1.0 ]] || { echo 'Unsupported release';exit 1; }
SOURCE_HASH=$({ shasum -a 256 pom.xml Dockerfile;find src -type f -exec shasum -a 256 {} \; | LC_ALL=C sort; } | shasum -a 256 | cut -c1-16)
IMAGE="cen4025-final:run-$RUN_ID"
echo "RUN=$RUN_ID RELEASE=$RELEASE SOURCE=$SOURCE_HASH"
STAGE=build
echo 'STAGE build: Maven tests and JAR packaging inside Docker'
"$DOCKER" build --no-cache --progress=plain --label cen4025.project=final --label "cen4025.source=$SOURCE_HASH" -t "$IMAGE" . 2>&1 | tee "$LOG_DIR/build.log"
IMAGE_ID=$("$DOCKER" image inspect "$IMAGE" --format '{{.Id}}')
echo "ARTIFACT image=$IMAGE id=$IMAGE_ID"
wait_ready() {
  local base=$1
  for attempt in $(seq 1 60);do
    if curl -sf --max-time 2 "$base/api/release" > "$LOG_DIR/release.json";then
      jq -e --arg version "$RELEASE" '.release==$version' "$LOG_DIR/release.json" >/dev/null && return 0
    fi
    sleep 1
  done
  echo "Readiness failed: $base" >&2;return 1
}
STAGE=candidate
echo 'STAGE candidate: verify the exact built image'
"$DOCKER" run -d --name "$CANDIDATE" --label cen4025.project=final --cpus=1 --memory=512m --env-file .env -p 127.0.0.1::8080 "$IMAGE"
PORT=$("$DOCKER" port "$CANDIDATE" 8080/tcp | awk -F: '{print $NF}')
wait_ready "http://127.0.0.1:$PORT"
EXPECTED_RELEASE="$RELEASE" bash scripts/verify-waitlist.sh "http://127.0.0.1:$PORT" | tee "$LOG_DIR/candidate-http.log"
STAGE=deploy
echo 'STAGE deploy: replace only the managed final-project service, retaining its data'
"$DOCKER" volume create "$VOLUME" >/dev/null
if "$DOCKER" container inspect "$SERVICE" >/dev/null 2>&1;then
  [[ $("$DOCKER" inspect "$SERVICE" --format '{{index .Config.Labels "cen4025.project"}}') == final ]] || { echo 'Refusing to replace an unmanaged service';exit 1; }
  "$DOCKER" stop "$SERVICE" >/dev/null;OLD_STOPPED=1
  "$DOCKER" rename "$SERVICE" "$BACKUP";BACKED_UP=1;OLD_STOPPED=0
fi
PROMOTING=1
"$DOCKER" run -d --name "$SERVICE" --label cen4025.project=final --cpus=1 --memory=512m --env-file .env -p 127.0.0.1:8083:8080 --mount "type=volume,source=$VOLUME,target=/app/data" "$IMAGE"
STAGE=verification
wait_ready http://localhost:8083
EXPECTED_RELEASE="$RELEASE" bash scripts/verify-waitlist.sh http://localhost:8083 | tee "$LOG_DIR/deployed-http.log"
[[ $("$DOCKER" inspect "$SERVICE" --format '{{.Image}}') == "$IMAGE_ID" ]]
"$DOCKER" inspect "$SERVICE" --format 'container={{.Id}} image={{.Image}} ports={{json .NetworkSettings.Ports}}' | tee "$LOG_DIR/deployment.txt"
"$DOCKER" logs "$SERVICE" > "$LOG_DIR/runtime.log" 2>&1
curl -sf http://localhost:8083/api/release | tee "$LOG_DIR/deployed-release.json";echo
if (( BACKED_UP ));then "$DOCKER" rm "$BACKUP" >/dev/null;fi
PROMOTING=0
printf 'run=%s\nrelease=%s\nsource=%s\nimage=%s\nimage_id=%s\nurl=http://localhost:8083\n' "$RUN_ID" "$RELEASE" "$SOURCE_HASH" "$IMAGE" "$IMAGE_ID" > "$LOG_DIR/summary.txt"
echo "WORKFLOW PASSED release=$RELEASE source=$SOURCE_HASH image=$IMAGE_ID"
