#!/usr/bin/env bash
# Copies the database and the original activity files to BACKUP_DIR, keeping the last 14 of each.
# They're on the same server, so they protect against mistakes, not against losing the server: copy them
# elsewhere now and then, or turn on your provider's backups too.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
export ENV_FILE="${ENV_FILE:-/etc/fitplatform/server.env}"
BACKUP_DIR="${BACKUP_DIR:-/var/backups/fitplatform}"
STAMP="$(date -u +%Y-%m-%dT%H%MZ)"
mkdir -p "$BACKUP_DIR"
chmod 700 "$BACKUP_DIR"

cd "$HERE"
docker compose --env-file "$ENV_FILE" exec -T postgres pg_dump -U fitplatform -Fc fitplatform > "$BACKUP_DIR/db-$STAMP.dump.tmp"
mv "$BACKUP_DIR/db-$STAMP.dump.tmp" "$BACKUP_DIR/db-$STAMP.dump"
docker compose --env-file "$ENV_FILE" exec -T backend tar -C /app/data -czf - . > "$BACKUP_DIR/files-$STAMP.tar.gz.tmp"
mv "$BACKUP_DIR/files-$STAMP.tar.gz.tmp" "$BACKUP_DIR/files-$STAMP.tar.gz"

for kind in db files; do
  ls -1t "$BACKUP_DIR"/"$kind"-* 2>/dev/null | tail -n +15 | xargs -r rm -f
done
echo "Backed up to $BACKUP_DIR: db-$STAMP.dump, files-$STAMP.tar.gz"
