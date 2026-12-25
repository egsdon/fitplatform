# Your own server

FitPlatform for one person on a small cloud server: PostgreSQL, the backend, and Caddy in front of it for HTTPS. The smallest Ubuntu server, with 1 GB of memory, is enough. The database and the backend aren't reachable from outside; only Caddy is, on ports 80 and 443.

CI starts this same stack on every change, with the memory limits of a 1 GB server and of a 4 GB one: it checks HTTPS, that nobody signs up without a code, and a backup.

## What you do

1. **A server.**
   - At a cloud provider, create an Ubuntu server with at least 1 GB of memory and an IPv4 address, in a region near you.
   - When it asks for an SSH key, paste the public key from `C:\Users\<you>\.ssh\fitplatform_server.pub`. It lets you (and Claude, from this computer) sign in as root without a password.
2. **Send these to Claude:** the server's IP address and the email you'll sign up with. Neither is secret.

A domain is optional. Without one, the server uses a free address from [sslip.io](https://sslip.io) made from its IP, such as `203-0-113-10.sslip.io`. It relies on that service, and it changes if the IP does, which means installing the app again. To use your own, add an `A` record from it to the server's IPv4 address.

## What Claude does

From this computer, one command builds the backend, copies it to the server and sets the server up:
- installs Docker;
- opens only SSH, HTTP and HTTPS in the firewall;
- adds swap;
- gets the code into `/opt/fitplatform`;
- writes the settings with new random secrets;
- starts everything;
- schedules a backup every night.

```bash
infra/server/push.sh <server IP> <email> [domain]
```

At the end it prints the address the apps are built with.

**Small servers.** With less than 3 GB of memory, `deploy.sh` sets smaller limits: 512 MB for the backend, 160 MB for PostgreSQL, 64 MB for Caddy. Uploads are then at most 25 MB instead of 100 MB, so a big Garmin export has to be split. A server that size can't build the backend itself, which is why `push.sh` builds it here.

## Afterwards

- **Updates:** the same `push.sh` command again, from an up-to-date `main`. It keeps the settings and the data.
- **Settings:** in `/etc/fitplatform/server.env`, readable only by root. Never put it in the repository or a chat.
  - `ALLOWED_EMAILS`: the emails that may sign up, comma-separated; only yours by default. Anyone else needs an invite code, made in the app under Friends by one of those emails. With `OPEN_SIGN_UP=true` and an email account, anyone may.
  - The email account that codes come from: [mail.sh](mail.sh) puts it in ([docs/06-your-part.md](../../docs/06-your-part.md), item 9).
  - The Garmin key has its own command, below.
  - Add the push keys there when you have them (names in [../.env.example](../.env.example)), then run `/opt/fitplatform/infra/server/deploy.sh` on the server.
  - `DB_PASSWORD` is the database administrator's. The app itself signs in with `DB_APP_PASSWORD`, as a user that owns its tables and can do nothing else ([db-user.sql](db-user.sql)); `deploy.sh` makes both.
  - Don't change `JWT_SECRET` (it signs everyone out) or `TOKEN_ENCRYPTION_KEY` (it loses the Garmin connection).
- **The Garmin key:** easiest in the app (Me → Settings → Garmin Connect); a key given there is used before this one. Or save it on your computer in `.fitplatform\garmin.env`, in your user folder, as `GARMIN_PERSONAL_API_KEY=<the key>`. This command in PowerShell then puts it on the server, without showing it, and says whether Garmin accepts it. Run it again with a new key when the old one expires.

  ```powershell
  Get-Content "$HOME\.fitplatform\garmin.env" | ssh -i "$HOME\.ssh\fitplatform_server" root@<server IP> /opt/fitplatform/infra/server/garmin-key.sh
  ```
- **The map:** the server can have the map of one part of the world itself; the phone gets the rest from VersaTiles. Without this step everything comes from there. The part is a box in degrees: west, south, east, north. It needs Python, and is worth doing again once or twice a year:

  ```powershell
  python infra/map/build.py build/map 7.40,43.72,7.45,43.76
  scp -i "$HOME\.ssh\fitplatform_server" build/map/map.tar root@<server IP>:/var/lib/fitplatform/map.tar
  ssh -i "$HOME\.ssh\fitplatform_server" root@<server IP> "mkdir -p /var/lib/fitplatform/map && tar -xf /var/lib/fitplatform/map.tar -C /var/lib/fitplatform/map --no-same-owner && rm /var/lib/fitplatform/map.tar"
  ```
  It isn't in the backups: it can be made again.
- **The weather:** nothing to do. The server fetches the forecast by itself every six hours, some 700 MB each time, and keeps about 1.5 GB of it.
- **Backups:**
  - `backup.sh` runs every night at 03:30 UTC. It writes the database and the original activity files to `/var/backups/fitplatform` and keeps the last 14.
  - **Lock them,** once, in Git Bash. It makes a key on your computer and gives the server the half that only locks, so from the next night on nobody can read a backup there. Older ones stay readable until they are 14 nights old.

    ```bash
    infra/server/backups.sh key <server IP>
    ```
    Keep a copy of `.fitplatform\backup.key` in your password manager. Without it no backup opens.
  - **Bring them home** now and then: on the server they don't survive losing it. This also checks that the newest ones open.

    ```bash
    infra/server/backups.sh fetch <server IP>
    ```
- **Restoring** from a backup, in Git Bash on your computer. It replaces what the server has now:

  ```bash
  cd ~/.fitplatform/backups
  on_server() { ssh -i ~/.ssh/fitplatform_server root@<server IP> "cd /opt/fitplatform/infra/server && docker compose --env-file /etc/fitplatform/server.env exec -T $1"; }
  <repository>/infra/server/backups.sh open db-<time>.dump.locked | on_server "postgres pg_restore -U fitplatform --role=fitplatform_app --no-owner -d fitplatform --clean --if-exists"
  <repository>/infra/server/backups.sh open files-<time>.tar.gz.locked | on_server "backend tar -C /app/data -xzf -"
  ```
  One from before they were locked needs no `open`: `cat` it instead.
- **The SSH key** in `.ssh\fitplatform_server` has no passphrase, so whoever can use your Windows account can sign in to the server. Keep the account locked.
