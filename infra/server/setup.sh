#!/usr/bin/env bash
# Sets up a fresh Ubuntu server (24.04) for FitPlatform, once, as root:
#   curl -fsSL https://raw.githubusercontent.com/egsdon/fitplatform/main/infra/server/setup.sh | \
#     DOMAIN=fit.example.com OWNER_EMAIL=you@example.com bash
# What it does: installs Docker, opens only SSH, HTTP and HTTPS in the firewall, adds swap for building, gets the
# code into /opt/fitplatform, and runs deploy.sh. Safe to run again.
set -euo pipefail

: "${DOMAIN:?Set DOMAIN to the name that points at this server, e.g. DOMAIN=fit.example.com}"
: "${OWNER_EMAIL:?Set OWNER_EMAIL to the email you will sign up with; nobody else can}"
REPO="${REPO:-https://github.com/egsdon/fitplatform.git}"
DIR="${DIR:-/opt/fitplatform}"

[ "$(id -u)" = 0 ] || { echo "Run as root." >&2; exit 1; }
export DEBIAN_FRONTEND=noninteractive

if ! docker compose version >/dev/null 2>&1; then
  apt-get update -q
  apt-get install -y -q docker.io docker-compose-v2 git
  systemctl enable --now docker
fi
command -v git >/dev/null || apt-get install -y -q git

# Firewall: SSH, and HTTP/HTTPS for Caddy. HTTP stays open for Let's Encrypt and redirects to HTTPS.
if command -v ufw >/dev/null; then
  ufw allow OpenSSH >/dev/null
  ufw allow 80/tcp >/dev/null
  ufw allow 443/tcp >/dev/null
  ufw allow 443/udp >/dev/null
  ufw --force enable >/dev/null
fi

# Building the backend needs more memory than the server has free next to a running database: 2 GB of swap.
if ! swapon --show | grep -q .; then
  fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile >/dev/null && swapon /swapfile
  grep -q '^/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

if [ -d "$DIR/.git" ]; then
  git -C "$DIR" pull --ff-only
else
  git clone "$REPO" "$DIR"
fi

DOMAIN="$DOMAIN" OWNER_EMAIL="$OWNER_EMAIL" "$DIR/infra/server/deploy.sh"
