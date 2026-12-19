#!/usr/bin/env bash
# Puts your Garmin Personal API key in this server's settings, restarts the backend, and says what Garmin answered.
# The key comes in on standard input, as the line GARMIN_PERSONAL_API_KEY=..., and is never printed. From Windows
# PowerShell, with that line in .fitplatform\garmin.env in your user folder:
#   Get-Content "$HOME\.fitplatform\garmin.env" | ssh -i "$HOME\.ssh\fitplatform_server" root@<server IP> /opt/fitplatform/infra/server/garmin-key.sh
# Run it again with a new key when the old one expires.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
export ENV_FILE="${ENV_FILE:-/etc/fitplatform/server.env}"
NAME=GARMIN_PERSONAL_API_KEY

# Windows adds carriage returns; quotes and spaces around the value don't belong to it.
KEY="$(tr -d '\r' | sed -n "s/^.*$NAME=//p" | head -n 1 | sed -e 's/^[[:space:]"'\'']*//' -e 's/[[:space:]"'\'']*$//')"
[ -n "$KEY" ] || { echo "No line $NAME=... came in, so nothing changed." >&2; exit 1; }
[[ "$KEY" =~ ^[[:graph:]]+$ && "$KEY" != *\'* ]] || { echo "That key has characters a key can't have, so nothing changed." >&2; exit 1; }
[ -f "$ENV_FILE" ] || { echo "This server isn't set up yet: $ENV_FILE is missing." >&2; exit 1; }

# A new file put in place at once, so the settings are never half-written. Quoted: "$" in a value means something.
umask 077
NEW="$(mktemp "$ENV_FILE.XXXXXX")"
trap 'rm -f "$NEW"' EXIT
grep -v "^$NAME=" "$ENV_FILE" > "$NEW"
printf "%s='%s'\n" "$NAME" "$KEY" >> "$NEW"
mv "$NEW" "$ENV_FILE"
echo "Saved the key in the server's settings. Restarting the backend…"

SINCE="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
"$HERE/deploy.sh"

# The server asks Garmin half a minute after it starts.
echo "Checking the key with Garmin (a minute or two)…"
logs() { docker compose -f "$HERE/compose.yml" --env-file "$ENV_FILE" logs --no-log-prefix --since "$SINCE" backend 2>&1; }
for _ in $(seq 1 60); do
  LOG="$(logs)"
  if [[ "$LOG" == *"Got a Garmin access token"* ]]; then
    sleep 5 # the list of activities comes right after
    LOG="$(logs)"
  fi
  if [[ "$LOG" == *"Garmin sync stopped: "* ]]; then
    echo "Garmin didn't work: $(sed -n 's/.*Garmin sync stopped: //p' <<< "$LOG" | tail -n 1)" >&2
    exit 1
  fi
  if [[ "$LOG" == *"Got a Garmin access token"* ]]; then
    echo "Garmin accepted the key. Your activities arrive in the app by themselves."
    exit 0
  fi
  sleep 3
done
echo "The key is saved, but the server hasn't said yet whether Garmin accepts it. The app shows it under Profile." >&2
exit 1
