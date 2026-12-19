#!/usr/bin/env bash
# Builds the backend on this computer, copies it to your server, and sets the server up or updates it. From the
# repository (in Git Bash on Windows), with JAVA_HOME set to a JDK 21:
#   infra/server/push.sh <server IP> <your sign-up email> [domain]
# Without a domain the server gets a free sslip.io address made from its IP. SSH_KEY: the key to sign in with.
# The server takes the rest of its files from the main branch on GitHub, so push from an up-to-date main.
set -euo pipefail

SERVER="${1:?Usage: push.sh <server IP> <email> [domain]}"
OWNER_EMAIL="${2:?Usage: push.sh <server IP> <email> [domain]}"
DOMAIN="${3:-}"
SSH_KEY="${SSH_KEY:-$HOME/.ssh/fitplatform_server}"
SSH_OPTIONS=(-i "$SSH_KEY" -o IdentitiesOnly=yes -o BatchMode=yes -o ConnectTimeout=15)
UPLOAD=/root/fitplatform-upload

# These end up in a command on the server, so only plain characters.
[[ "$OWNER_EMAIL" =~ ^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+$ ]] || { echo "That email doesn't look right: $OWNER_EMAIL" >&2; exit 1; }
[[ "$DOMAIN" =~ ^[A-Za-z0-9.-]*$ ]] || { echo "That domain doesn't look right: $DOMAIN" >&2; exit 1; }

cd "$(dirname "$0")/../.."
./gradlew :backend:bootJar --console=plain

ssh "${SSH_OPTIONS[@]}" "root@$SERVER" "mkdir -p $UPLOAD"
scp "${SSH_OPTIONS[@]}" backend/build/libs/backend.jar infra/server/setup.sh "root@$SERVER:$UPLOAD/"
ssh "${SSH_OPTIONS[@]}" "root@$SERVER" "DOMAIN='$DOMAIN' OWNER_EMAIL='$OWNER_EMAIL' JAR=$UPLOAD/backend.jar bash $UPLOAD/setup.sh"
