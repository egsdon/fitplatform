#!/usr/bin/env bash
# Copies the database and the original activity files to BACKUP_DIR, keeping the last 14 of each.
# With the owner's public key next to ENV_FILE (backups.sh key puts it there) they are locked with it: then nobody can
# read them, not even this server, without the other half on the owner's computer. They're on the same server, so they
# protect against mistakes, not against losing it: backups.sh fetch brings them home.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
export ENV_FILE="${ENV_FILE:-/etc/fitplatform/server.env}"
BACKUP_DIR="${BACKUP_DIR:-/var/backups/fitplatform}"
LOCK="$(dirname "$ENV_FILE")/backup.pem"
STAMP="$(date -u +%Y-%m-%dT%H%MZ)"
mkdir -p "$BACKUP_DIR"
chmod 700 "$BACKUP_DIR"

if [ -f "$LOCK" ]; then
  ENDING=.locked
  lock() { openssl cms -encrypt -binary -stream -outform DER -aes-256-cbc -recip "$LOCK" -keyopt rsa_padding_mode:oaep; }
else
  ENDING=""
  lock() { cat; }
  echo "Not locked: there is no $LOCK (infra/server/README.md, Backups)"
fi
# keep <name> <command…>: what the command writes, under its name only once all of it is there.
keep() {
  local file="$BACKUP_DIR/$1$ENDING"
  shift
  "$@" | lock > "$file.tmp"
  mv "$file.tmp" "$file"
}

cd "$HERE"
rm -f "$BACKUP_DIR"/*.tmp
keep "db-$STAMP.dump" docker compose --env-file "$ENV_FILE" exec -T postgres pg_dump -U fitplatform -Fc fitplatform
keep "files-$STAMP.tar.gz" docker compose --env-file "$ENV_FILE" exec -T backend tar -C /app/data -czf - .

for kind in db files; do
  ls -1t "$BACKUP_DIR"/"$kind"-* 2>/dev/null | tail -n +15 | xargs -r rm -f
done
echo "Backed up to $BACKUP_DIR: db-$STAMP.dump$ENDING, files-$STAMP.tar.gz$ENDING"
