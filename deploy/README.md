# Putting DriVIND online (Hostinger VPS)

One server runs everything: the backend, database, file storage, admin dashboard and website, with
free automatic HTTPS. Time needed: about one hour, most of it waiting for DNS.

```
https://drivind.com          website (home, privacy, terms, account deletion)
https://api.drivind.com      backend: the app talks to this; legal pages at /legal/...
https://admin.drivind.com    admin dashboard
```

---

## 1. Buy the server

1. hostinger.in → **VPS Hosting** → **KVM 2** (2 vCPU, 8 GB RAM). A 12 or 24 month term is cheapest.
2. Choose:
   - **Location:** India (Mumbai)
   - **Operating system:** plain **Ubuntu 24.04** (not a control panel or app template)
   - **Root password:** a long random one, saved in your password manager
3. Optional, recommended: add **daily backups** in the VPS panel.
4. When it is ready, copy the server's **IPv4 address** from the panel (looks like `82.112.x.x`).

## 2. Point the domain at the server

Where `drivind.com` is managed (Hostinger → Domains → DNS, or your registrar / Cloudflare),
add these **A records**, all with the server's IPv4 address:

| Type | Name | Points to |
|---|---|---|
| A | `@` | server IP |
| A | `www` | server IP |
| A | `api` | server IP |
| A | `admin` | server IP |

Delete any old `A` or `CNAME` records for those same names (for example a "parked domain" record).
With Cloudflare, set the records to **DNS only** (grey cloud) so the server can get its certificates.

Check from your PC (wait 5 to 30 minutes if it does not match yet):
```powershell
nslookup api.drivind.com
```

## 3. Prepare the server

On your PC, open PowerShell and log in (type `yes` the first time, then the root password):
```powershell
ssh root@SERVER_IP
```

Then, on the server, paste these lines:
```bash
# Updates, Docker and a firewall that only allows SSH and the website
apt update && apt -y upgrade
curl -fsSL https://get.docker.com | sh
ufw allow OpenSSH && ufw allow 80/tcp && ufw allow 443/tcp && ufw allow 443/udp && ufw --force enable
# 2 GB of swap as a safety net for the build
fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile \
  && echo '/swapfile none swap sw 0 0' >> /etc/fstab
timedatectl set-timezone Asia/Kolkata
```

## 4. Get the code onto the server

The GitHub repository is private, so give the server a read-only **deploy key**:
```bash
ssh-keygen -t ed25519 -N "" -f ~/.ssh/id_ed25519 -C "drivind-server"
cat ~/.ssh/id_ed25519.pub
```
Copy the line it prints. On GitHub: the repository → **Settings → Deploy keys → Add deploy key**,
paste it, leave "Allow write access" **off**, save. Then:
```bash
git clone -b main git@github.com:naveentechsavvy/carpool.git /opt/drivind
cd /opt/drivind/deploy
```
(Use `-b feature/play-store-prep` instead of `-b main` until that branch is merged.)

## 5. Settings and secrets

```bash
chmod +x init-env.sh && ./init-env.sh
nano .env
```
`init-env.sh` fills in all passwords with strong random values. In `nano`, fill in every line marked
**FILL IN**:

- `ACME_EMAIL`: your email (only for certificate warnings)
- `CARPOOL_ADMIN_PHONE`: your mobile number, e.g. `+919876543210`
- `CARPOOL_LEGAL_COMPANY_NAME`, `CARPOOL_LEGAL_ADDRESS`, `CARPOOL_GRIEVANCE_OFFICER`, `CARPOOL_LEGAL_CITY`

Save with **Ctrl+O, Enter**, exit with **Ctrl+X**. Then copy the whole file into your password manager:
```bash
cat .env
```
Your admin login is `CARPOOL_ADMIN_PHONE` with the password on the `CARPOOL_ADMIN_PASSWORD` line.

## 6. Start

```bash
docker compose up -d --build
```
The first build takes 5 to 10 minutes. Then check:
```bash
docker compose ps                 # every service "Up" (or "healthy")
docker compose logs -f backend    # wait for "Started CarpoolingApplication", then Ctrl+C
```
Open in a browser:
- https://api.drivind.com/actuator/health shows `{"status":"UP"}`
- https://api.drivind.com/legal/privacy shows the privacy policy with your company details
- https://admin.drivind.com: log in with the admin phone and password
- https://drivind.com shows the website

If a page shows a certificate error, DNS was not ready yet: wait a few minutes and run
`docker compose restart web`.

## 7. The app

The Play Store build already talks to `https://api.drivind.com`:
```powershell
cd mobile
flutter build appbundle --release --dart-define=API_BASE_URL=https://api.drivind.com
```
Upload `mobile/build/app/outputs/bundle/release/app-release.aab` in Play Console.

**Login codes:** with `CARPOOL_OTP_PROVIDER=dev` no SMS is sent; codes appear in
`docker compose logs backend | grep -i code`. That is fine for your own testing, but real users need
Firebase phone login before the public launch (`CARPOOL_OTP_PROVIDER=firebase` and
`FIREBASE_PROJECT_ID`, plus `google-services.json` in the app).

---

## Everyday tasks

| Task | Command (in `/opt/drivind/deploy`) |
|---|---|
| Update to the latest code | `git pull && docker compose up -d --build` |
| See what is running | `docker compose ps` |
| Backend logs | `docker compose logs -f --tail 200 backend` |
| Restart everything | `docker compose restart` |
| Change a setting | `nano .env` then `docker compose up -d` |
| List database backups | `ls -lh backups/` |

**Backups:** the database is saved every night at about 02:30 to `deploy/backups/` and kept for
14 days. Copy them off the server now and then (for example with WinSCP), together with
Hostinger's own VPS backups.

**Restore a backup** (replaces the current data):
```bash
docker compose stop backend
gunzip -c backups/drivind-YYYYMMDD-HHMM.sql.gz | docker compose exec -T postgres psql -U carpool_app -d carpooling_db
docker compose start backend
```
