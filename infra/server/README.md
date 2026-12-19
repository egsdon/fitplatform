# Your own server

FitPlatform for one person on a small cloud server: PostgreSQL, the backend, and Caddy in front of it for HTTPS. One server with Ubuntu 24.04 and 4 GB of memory is enough. The database and the backend aren't reachable from outside; only Caddy is, on ports 80 and 443.

CI starts this same stack on every change: it checks HTTPS, that only the owner can sign up, and a backup.

## What you do

1. **A domain.** Buy one from any registrar (about USD 10–15 a year), or use a subdomain of one you have, such as `fit.yourname.com`.
2. **A server.**
   - At a cloud provider, create a server with Ubuntu 24.04, 2 vCPUs, 4 GB of memory and an IPv4 address, in a region near you.
   - When it asks for an SSH key, paste the public key from `C:\Users\<you>\.ssh\fitplatform_server.pub`. It lets you (and Claude, from this computer) sign in as root without a password.
3. **Point the domain at the server.** At the registrar, add an `A` record from your domain (or subdomain) to the server's IPv4 address. Add an `AAAA` record too if the server has IPv6.
4. **Send these to Claude:** the server's IP address, the domain, and the email you'll sign up with. None of them is secret.

## What Claude does

From this computer, one command sets the server up:
- installs Docker;
- opens only SSH, HTTP and HTTPS in the firewall;
- adds swap;
- gets the code into `/opt/fitplatform`;
- writes the settings with new random secrets;
- starts everything;
- schedules a backup every night.

```bash
ssh -i ~/.ssh/fitplatform_server root@<server IP> \
  "curl -fsSL https://raw.githubusercontent.com/egsdon/fitplatform/main/infra/server/setup.sh | DOMAIN=<domain> OWNER_EMAIL=<email> bash"
```

The first start builds the backend on the server, which takes several minutes. Then `https://<domain>/` is the address the apps are built with.

## Afterwards

- **Updates:** `cd /opt/fitplatform && git pull && infra/server/deploy.sh`, on the server.
- **Settings:** in `/etc/fitplatform/server.env`, readable only by root. Never put it in the repository or a chat.
  - `ALLOWED_EMAILS`: the emails that may sign up, comma-separated; only yours by default. Anyone else gets "This server only takes accounts for its owner's email".
  - Add the Garmin key, the coach's key or the push keys there when you have them (names in [../.env.example](../.env.example)), then run `deploy.sh` again.
  - Don't change `JWT_SECRET` (it signs everyone out) or `TOKEN_ENCRYPTION_KEY` (it loses the Garmin connection).
- **Backups:**
  - `backup.sh` runs every night at 03:30 UTC. It writes the database and the original activity files to `/var/backups/fitplatform` and keeps the last 14.
  - These sit on the same server, so they don't survive losing it. Turn on your provider's backups (usually about 20% of the server's price), or copy that folder to your computer now and then:

    ```bash
    scp -i ~/.ssh/fitplatform_server -r root@<server IP>:/var/backups/fitplatform .
    ```
- **Restoring the database** from a backup:

  ```bash
  cd /opt/fitplatform/infra/server
  docker compose --env-file /etc/fitplatform/server.env exec -T postgres pg_restore -U fitplatform -d fitplatform --clean < /var/backups/fitplatform/db-<time>.dump
  ```
- **The SSH key** in `.ssh\fitplatform_server` has no passphrase, so whoever can use your Windows account can sign in to the server. Keep the account locked.
