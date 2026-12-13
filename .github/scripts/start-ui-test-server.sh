#!/usr/bin/env bash
# Starts the UI test server (backend + embedded PostgreSQL + test data) in the background and waits
# until it has seeded its data. It keeps running for the later steps of the job.
set -euo pipefail
log="ui-test-server.log"
nohup ./gradlew :backend:uiTestServer --console=plain > "$log" 2>&1 &
server=$!
for _ in $(seq 1 180); do
  if grep -q "UI test server ready" "$log"; then
    grep "UI test server ready" "$log"
    exit 0
  fi
  kill -0 "$server" 2>/dev/null || break
  sleep 2
done
echo "The UI test server did not start. Last lines of its log:"
tail -n 80 "$log"
exit 1
