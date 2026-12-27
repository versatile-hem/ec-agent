# Deploying Tamqor on AWS Lightsail

One small server runs three containers: **Postgres**, the **API** (Spring Boot) and **web** (Caddy, which serves the
web app and gets the https certificate). The shop-floor label agent is not part of this. It stays on your Windows machine.

```
Internet --443--> Caddy --/api--> Spring Boot app --> Postgres
                    |
                    +--> the built web app (static files)
```

Only ports 80 and 443 are open. The app and the database have no public ports.

## 0. Before you start
- AWS account upgraded to a paid plan (a suspended or free-plan-expired account cannot create servers).
- A domain you control (for example `app.yourdomain.com`). Google sign-in needs a real https address, not an IP.
- This repository on GitHub, branch `feature/pnl-phase1` (or whichever branch you merged it into).

## 1. Create the server
1. AWS Console, Lightsail, **Create instance**.
2. Region **Mumbai (ap-south-1)**. Platform **Linux/Unix**. Blueprint **OS only, Ubuntu 24.04 LTS**.
3. Plan **$12 (2 GB memory, 2 vCPUs, 60 GB)**. Name it `tamqor`.
4. After it starts: **Networking, Create static IP**, attach it to `tamqor`.
5. Networking, **IPv4 Firewall**: keep **22** (SSH), **80** and **443**. Remove anything else. For SSH, set the rule to your own IP if it does not change.
6. At your domain's DNS, add an **A record**: `app` pointing at the static IP. Wait until `ping app.yourdomain.com` shows that IP.

## 2. Prepare the server (once)
Connect with the Lightsail browser SSH or `ssh ubuntu@<static-ip>`, then:

```bash
# Docker
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker ubuntu
# log out and back in so the docker group applies

# 2 GB of swap, so building the app on a 2 GB server does not run out of memory
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile
sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab

# automatic security updates
sudo apt-get install -y unattended-upgrades
```

## 3. Get the code and configure it
```bash
git clone https://github.com/versatile-hem/ec-agent.git tamqor
cd tamqor && git checkout feature/pnl-phase1
cd deploy
cp .env.example .env
nano .env        # fill in every value, see below
chmod 600 .env
```

In `.env`:
| Setting | What to put |
|---|---|
| `DOMAIN` | `app.yourdomain.com` (no https://) |
| `DB_PASSWORD` | `openssl rand -base64 24` (12+ characters; the app refuses a weak one) |
| `JWT_SECRET` | `openssl rand -base64 48` |
| `STAFF_ADMIN_EMAIL` | your email |
| `STAFF_ADMIN_PASSWORD` | 12+ characters, not reused anywhere |
| `GOOGLE_CLIENT_ID` | leave empty for now, fill in at step 5 |
| `SIGNUP_ALLOWED_EMAILS` | **leave empty for open sign-up** (any Google account can join). To go back to invite-only, list the invited emails, comma-separated |
| `AUTH_RATE_LIMIT_MAX` | optional. Sign-in attempts allowed per visitor address in 10 minutes. Default 30, `0` switches it off |

The app **refuses to start** if a secret is missing, too short, or a common password. That is on purpose.

## 4. Start it
```bash
docker compose up -d --build        # first build takes several minutes
docker compose ps                   # db, app, web should be "running"
docker compose logs -f app          # wait for "Started FlipkartLabelAgentApplication", Ctrl+C to leave
```
Open `https://app.yourdomain.com`. The first visit may take a few seconds while Caddy gets the certificate.
Log in with **Staff login** (the form under the Google button) using `STAFF_ADMIN_EMAIL` and `STAFF_ADMIN_PASSWORD`.

## 5. Switch on Google sign-in
1. Google Cloud Console, **APIs & Services, Credentials, Create credentials, OAuth client ID**.
2. Application type **Web application**. Under **Authorised JavaScript origins** add `https://app.yourdomain.com`.
3. Copy the **Client ID** (not the secret) into `GOOGLE_CLIENT_ID` in `.env`.
4. `docker compose up -d` (restarts the app with the new value). The Google button on the login page becomes live.
5. **For open sign-up, publish the app.** In **OAuth consent screen**, press **Publish app** so it is "In production". While it stays in "Testing", only the emails listed under **Test users** can sign in, whatever `SIGNUP_ALLOWED_EMAILS` says. Signing in only asks for name, email and picture, so Google does not need to review it.

## 6. Backups
The script `backup.sh` dumps the database. It only adds files and never deletes any.
```bash
chmod +x backup.sh && ./backup.sh              # run once by hand and check it prints a file name
crontab -e                                     # then add this line, with your real path:
15 2 * * * /home/ubuntu/tamqor/deploy/backup.sh >> /home/ubuntu/tamqor/backup.log 2>&1
```
- Dumps go to `~/tamqor-backups`. Clear out old ones yourself now and then.
- For off-server copies: create an S3 bucket, add a lifecycle rule to expire objects after 30 days, install the AWS CLI
  with an IAM user that may only `s3:PutObject` to that bucket, and set `BACKUP_S3_BUCKET` in `.env`.
- Also take a **Lightsail snapshot** before any big change (Instances, Snapshots).
- **Test a restore once** on a spare copy before you rely on it:
  `docker compose exec -T db pg_restore -U tamqor -d tamqor_copy --no-owner < file.dump` (create `tamqor_copy` first).

## 7. Bring your current P&L data (optional)
Do this **before anyone logs in**, right after the first start, when the tables exist but are empty.
```bash
# on your Mac (your local database)
pg_dump -h localhost -U hem -d nexo --data-only -t accounts -t 'pnl_*' -Fc -f pnl-data.dump
scp pnl-data.dump ubuntu@<static-ip>:~/tamqor/deploy/

# on the server
docker compose exec -T db pg_restore -U tamqor -d tamqor --data-only < pnl-data.dump
docker compose exec -T db psql -U tamqor -d tamqor -c "UPDATE accounts SET email='YOUR-ADMIN-EMAIL' WHERE email='admin@nexo.com';"
for t in accounts pnl_upload pnl_channel_line pnl_channel_sku_map pnl_item_cost pnl_expense; do
  docker compose exec -T db psql -U tamqor -d tamqor -c "select setval(pg_get_serial_sequence('$t','id'), coalesce((select max(id) from $t),1));"
done
```
`YOUR-ADMIN-EMAIL` must equal `STAFF_ADMIN_EMAIL`, so the data shows up under your admin login.
The data lines in `pnl_channel_line` are reports, so check one month's totals against your local report afterwards.

## 8. Updating later
```bash
cd ~/tamqor && git pull && cd deploy && ./backup.sh && docker compose up -d --build
```
To go back: `git checkout <older-commit>`, then the same `docker compose up -d --build`. Table changes are
additive (Hibernate adds columns), so rolling back code is safe. Restoring data is what the backups are for.

## 9. Keep an eye on it
- Uptime check (free, for example UptimeRobot): `https://app.yourdomain.com/api/auth/google/config` should return 200.
- `docker compose logs --tail 100 app` for errors. `free -h` and `df -h` for memory and disk.
- AWS **Budgets**: create a monthly cost budget with an email alert (for example at $15) so a surprise cannot grow.
- If memory stays near full, snapshot the server and create a $24 (4 GB) one from the snapshot, then move the static IP across.

## Security notes
- `.env` holds every secret. It is not in git (`deploy/.env` is ignored). Back it up somewhere private.
- The hard-coded staff logins (`admin123`, `gm`, `arif`) are switched off in this deployment.
- `/mcp`, Swagger and GraphiQL are not reachable from the internet. Caddy only forwards `/api/*`.
- Rotate `JWT_SECRET` to log everyone out. Rotate it if you ever suspect a leak.
- Sign-in is rate limited per visitor address (30 attempts in 10 minutes by default, `AUTH_RATE_LIMIT_MAX`), which also slows password guessing on the staff login. Counts are in memory and reset when the app restarts.
- Open sign-up is on whenever `SIGNUP_ALLOWED_EMAILS` is empty. The profit calculator is free for every account; only order and label automation is on a 15 day trial, then Pro.
- Add a privacy note and terms page before inviting sellers other than people you know.
