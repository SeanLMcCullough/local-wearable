#!/bin/sh
# Tests the integration on a throwaway Home Assistant in Docker.
# Set KEEP=1 to leave it running at http://localhost:8124 (alex / throwaway-password).
set -e
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")/.."
root=$(pwd -W 2>/dev/null || pwd)
image=${HA_IMAGE:-ghcr.io/home-assistant/home-assistant:stable}
name=local-wearable-ha-test

docker rm -f "$name" >/dev/null 2>&1 || true
[ -n "$KEEP" ] || trap 'docker rm -f "$name" >/dev/null' EXIT
docker run -d --name "$name" -p 127.0.0.1:8124:8123 \
    -v "$root/custom_components:/config/custom_components:ro" \
    -v "$root/blueprints:/blueprints:ro" -v "$root/tests/home_assistant:/tests:ro" "$image" >/dev/null

if ! docker exec "$name" python3 /tests/end_to_end.py; then
    docker logs "$name" 2>&1 | grep -iE 'error|local_wearable|traceback' -A12 | tail -60
    exit 1
fi
problems=$(docker logs "$name" 2>&1 | grep -E 'ERROR|WARNING' | grep local_wearable | grep -vE 'has not been tested|invalid authentication' || true)
[ -z "$problems" ] || { echo "Logged problems:"; echo "$problems"; exit 1; }
