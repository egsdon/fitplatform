#!/usr/bin/env bash
# Puts the email account this server sends codes from in its settings, restarts the backend, and says whether it works.
# The lines MAIL_HOST, MAIL_PORT, MAIL_USER, MAIL_PASSWORD, MAIL_FROM and OPEN_SIGN_UP come in on standard input; what
# isn't there stays as it was. The password is never printed. From Windows PowerShell, with the lines in
# .fitplatform\mail.env in your user folder:
#   Get-Content "$HOME\.fitplatform\mail.env" | ssh -i "$HOME\.ssh\fitplatform_server" root@<server IP> /opt/fitplatform/infra/server/mail.sh
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
export ENV_FILE="${ENV_FILE:-/etc/fitplatform/server.env}"
[ -f "$ENV_FILE" ] || { echo "This server isn't set up yet: $ENV_FILE is missing." >&2; exit 1; }

INPUT="$(tr -d '\r')"
umask 077
NEW="$(mktemp "$ENV_FILE.XXXXXX")"
trap 'rm -f "$NEW"' EXIT
cat "$ENV_FILE" > "$NEW"
FOUND=0
for NAME in MAIL_HOST MAIL_PORT MAIL_USER MAIL_PASSWORD MAIL_FROM OPEN_SIGN_UP; do
  # Quotes and spaces around a value don't belong to it.
  VALUE="$(sed -n "s/^[^A-Z]*$NAME=//p" <<< "$INPUT" | head -n 1 | sed -e 's/^[[:space:]"'\'']*//' -e 's/[[:space:]"'\'']*$//')"
  [ -n "$VALUE" ] || continue
  [[ "$VALUE" != *\'* ]] || { echo "$NAME can't have a ' in it, so nothing changed." >&2; exit 1; }
  { grep -v "^$NAME=" "$NEW" || true; } > "$NEW.2"
  printf "%s='%s'\n" "$NAME" "$VALUE" >> "$NEW.2"
  mv "$NEW.2" "$NEW"
  FOUND=1
done
[ "$FOUND" = 1 ] || { echo "No MAIL_ lines came in, so nothing changed." >&2; exit 1; }
mv "$NEW" "$ENV_FILE"
echo "Saved. Restarting the backend…"

SINCE="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
"$HERE/deploy.sh"
for _ in $(seq 1 40); do
  LOG="$(docker compose -f "$HERE/compose.yml" --env-file "$ENV_FILE" logs --no-log-prefix --since "$SINCE" backend 2>&1)"
  case "$LOG" in
    *"Email: ready"*) echo "Email works."; exit 0 ;;
    *"Email: off"*) echo "MAIL_HOST is missing, so email is still off." >&2; exit 1 ;;
    *"Email: the mail server refused"*) echo "The mail server refused: check MAIL_USER and MAIL_PASSWORD." >&2; exit 1 ;;
  esac
  sleep 3
done
echo "Saved, but the server hasn't said yet whether email works." >&2
exit 1
