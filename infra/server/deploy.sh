#!/usr/bin/env bash
# Starts or updates FitPlatform from the code next to this script. On the server, to update:
#   cd /opt/fitplatform && git pull && infra/server/deploy.sh
# The settings live in ENV_FILE (default /etc/fitplatform/server.env, readable by root only). The first run writes
# it, with new random secrets, from DOMAIN and OWNER_EMAIL. Later runs keep it: changing JWT_SECRET signs everyone
# out, and changing TOKEN_ENCRYPTION_KEY loses the Garmin connection.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
export ENV_FILE="${ENV_FILE:-/etc/fitplatform/server.env}"
BACKUP_DIR="${BACKUP_DIR:-/var/backups/fitplatform}"

if [ ! -f "$ENV_FILE" ]; then
  : "${DOMAIN:?First run: set DOMAIN}"
  : "${OWNER_EMAIL:?First run: set OWNER_EMAIL}"
  mkdir -p "$(dirname "$ENV_FILE")"
  umask 077
  cat > "$ENV_FILE" <<SETTINGS
# FitPlatform's settings on this server. Names and notes: infra/.env.example in the repository.
# Never put this file in the repository or a chat.
DOMAIN=$DOMAIN
ALLOWED_EMAILS=$OWNER_EMAIL
DB_PASSWORD=$(openssl rand -hex 24)
JWT_SECRET=$(openssl rand -base64 48 | tr -d '\n')
TOKEN_ENCRYPTION_KEY=$(openssl rand -base64 32 | tr -d '\n')
# Garmin, the coach and pushes: add their lines here when you have them, then run deploy.sh again.
SETTINGS
  echo "Wrote $ENV_FILE"
fi

cd "$HERE"
docker compose --env-file "$ENV_FILE" up -d --build --remove-orphans
docker image prune -f >/dev/null

# A backup every night at 03:30, the last 14 kept (backup.sh). Only where there is a system cron to add it to.
if [ "$(id -u)" = 0 ] && [ -d /etc/cron.d ]; then
  cat > /etc/cron.d/fitplatform-backup <<CRON
30 3 * * * root ENV_FILE=$ENV_FILE BACKUP_DIR=$BACKUP_DIR $HERE/backup.sh >> /var/log/fitplatform-backup.log 2>&1
CRON
fi

DOMAIN_NOW="$(grep '^DOMAIN=' "$ENV_FILE" | cut -d= -f2-)"
echo "Started. The app's server address: https://$DOMAIN_NOW/"
