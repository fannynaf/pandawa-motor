#!/usr/bin/env bash
set -euo pipefail

server_port="${SERVER_PORT:-8080}"
backend_jar="${BACKEND_JAR:-pandawa-backend/target/pandawa-backend-0.1.0-SNAPSHOT.jar}"
log_file="$(mktemp)"
java -jar "$backend_jar" >"$log_file" 2>&1 &
backend_pid=$!

cleanup() {
    kill "$backend_pid" 2>/dev/null || true
    wait "$backend_pid" 2>/dev/null || true
    rm -f "$log_file"
}
trap cleanup EXIT

for attempt in {1..45}; do
    if ! kill -0 "$backend_pid" 2>/dev/null; then
        break
    fi
    response="$(curl -fsS --max-time 2 "http://127.0.0.1:$server_port/actuator/health" 2>/dev/null || true)"
    if [[ "$response" == '{"status":"UP"}' ]] && grep -q 'Started PandawaBackendApplication' "$log_file"; then
        printf '%s\n' 'Backend dan MySQL siap.'
        exit 0
    fi
    sleep 1
done

cat "$log_file" >&2
exit 1
