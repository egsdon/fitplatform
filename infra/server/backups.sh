#!/usr/bin/env bash
# The server's backups on your own computer (in Git Bash on Windows):
#   infra/server/backups.sh key <server IP>    once: makes the key here, and gives the server the half that only locks
#   infra/server/backups.sh fetch <server IP>  brings the backups you don't have yet, checks that the newest open, keeps the last 14
#   infra/server/backups.sh open <file>        writes a backup, unlocked, to standard output
# KEY_DIR holds the key (default .fitplatform in your user folder), COPIES the backups. Without the key nobody can open
# them, you neither: keep a copy of backup.key in your password manager. SSH_KEY: the key to sign in with.
set -euo pipefail

KEY_DIR="${KEY_DIR:-$HOME/.fitplatform}"
COPIES="${COPIES:-$KEY_DIR/backups}"
SSH_KEY="${SSH_KEY:-$HOME/.ssh/fitplatform_server}"
SSH_OPTIONS=(-i "$SSH_KEY" -o IdentitiesOnly=yes -o BatchMode=yes -o ConnectTimeout=15)
THERE=/var/backups/fitplatform
usage() { sed -n '2,5s/^#  *//p' "$0" >&2; exit 1; }
COMMAND="${1:-}"
WHAT="${2:-}"
[ -n "$WHAT" ] || usage

open_backup() { openssl cms -decrypt -binary -inform DER -inkey "$KEY_DIR/backup.key"; }

# whole <file>: it opens, and holds what its name says.
whole() {
  case "$1" in
    db-*) open_backup < "$1" | { [ "$(head -c 5)" = PGDMP ] && cat > /dev/null; } ;;
    *) open_backup < "$1" | gzip -t ;;
  esac
}

case "$COMMAND" in
  key)
    mkdir -p "$KEY_DIR"
    cd "$KEY_DIR"
    if [ ! -f backup.key ]; then
      (umask 077; MSYS2_ARG_CONV_EXCL="/CN=" openssl req -x509 -newkey rsa:3072 -nodes -keyout backup.key.part -out backup.pem -days 36500 -subj "/CN=backup" 2>/dev/null)
      mv backup.key.part backup.key
      echo "Made $KEY_DIR/backup.key. Keep a copy in your password manager: without it no backup opens."
    fi
    ssh "${SSH_OPTIONS[@]}" "root@$WHAT" "umask 077; cat > /etc/fitplatform/backup.pem.part && mv /etc/fitplatform/backup.pem.part /etc/fitplatform/backup.pem" < backup.pem
    echo "The server locks its backups from the next one on."
    ;;
  fetch)
    [ -f "$KEY_DIR/backup.key" ] || { echo "There is no key yet: backups.sh key $WHAT" >&2; exit 1; }
    mkdir -p "$COPIES"
    cd "$COPIES"
    new=0
    for name in $(ssh "${SSH_OPTIONS[@]}" "root@$WHAT" "ls -1 $THERE" | grep '\.locked$' || true); do
      [ -f "$name" ] && continue
      scp -q "${SSH_OPTIONS[@]}" "root@$WHAT:$THERE/$name" "$name.part"
      there="$(ssh "${SSH_OPTIONS[@]}" "root@$WHAT" "sha256sum < $THERE/$name" | cut -c1-64)"
      [ "$(sha256sum < "$name.part" | cut -c1-64)" = "$there" ] || { echo "$name didn't arrive whole. Start this again." >&2; exit 1; }
      mv "$name.part" "$name"
      new=$((new + 1))
    done
    for kind in db files; do
      newest="$(ls -1 | grep "^$kind-.*\.locked$" | tail -n 1 || true)"
      [ -n "$newest" ] || { echo "The server has no locked backup yet: they are made at 03:30 UTC." >&2; exit 1; }
      whole "$newest" || { echo "$newest does not open." >&2; exit 1; }
    done
    # The last 14 of each, as on the server: the privacy policy says how long a deleted account may still be in one.
    for kind in db files; do
      ls -1 | grep "^$kind-.*\.locked$" | sort -r | tail -n +15 | while read -r old; do rm -f "$old"; done
    done
    echo "$new new in $COPIES. The newest open: $(ls -1 db-*.locked | tail -n 1)"
    ;;
  open) open_backup < "$WHAT" ;;
  *) usage ;;
esac
