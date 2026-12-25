#!/usr/bin/env bash
# Starts or updates FitPlatform from the code next to this script. On the server, to update:
#   cd /opt/fitplatform && git pull && infra/server/deploy.sh
# A server with less than 3 GB of memory can't build the backend: it gets smaller memory limits, and a jar built
# elsewhere, whose path is JAR. push.sh does all of that from your own computer, for the first run and for updates.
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
# Garmin and pushes: add their lines here when you have them, then run deploy.sh again.
SETTINGS
  echo "Wrote $ENV_FILE"
fi

# The password of the app's own database user. Servers from before get one now.
if ! grep -q '^DB_APP_PASSWORD=' "$ENV_FILE"; then
  [ -z "$(tail -c 1 "$ENV_FILE")" ] || echo >> "$ENV_FILE"
  echo "DB_APP_PASSWORD=$(openssl rand -hex 24)" >> "$ENV_FILE"
fi

cd "$HERE"
if [ -n "${JAR:-}" ]; then
  mkdir -p dist
  install -m 644 "$JAR" dist/backend.jar
fi
if [ -f dist/backend.jar ]; then export BACKEND_TARGET=prebuilt; fi

MEMORY_MB="${SERVER_MEMORY_MB:-$(awk '/^MemTotal/ { print int($2 / 1024) }' /proc/meminfo)}"
if [ "$MEMORY_MB" -lt 3000 ]; then
  if [ ! -f dist/backend.jar ]; then
    echo "This server has $MEMORY_MB MB of memory, too little to build the backend on. Run infra/server/push.sh from your own computer instead." >&2
    exit 1
  fi
  echo "Small server ($MEMORY_MB MB): using the small memory settings"
  # 736 MB in all, which leaves room for the system on a 1 GB server. Measured with three 8-hour activities and a full
  # export: the backend stays near 400 MB. Uploads are held in memory, so the largest one is smaller too.
  export BACKEND_MEMORY=512m POSTGRES_MEMORY=160m CADDY_MEMORY=64m
  export BACKEND_JAVA_OPTIONS="-Xmx256m -XX:+UseSerialGC -Xss512k -XX:ReservedCodeCacheSize=64m"
  export POSTGRES_BUFFERS=64MB POSTGRES_CONNECTIONS=30 MAX_UPLOAD=25MB
fi

docker compose --env-file "$ENV_FILE" up -d --wait postgres
{
  cat db-user.sql
  echo "alter role fitplatform_app password '$(grep '^DB_APP_PASSWORD=' "$ENV_FILE" | cut -d= -f2-)';"
} | docker compose --env-file "$ENV_FILE" exec -T postgres psql -q -v ON_ERROR_STOP=1 -U fitplatform -d fitplatform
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
