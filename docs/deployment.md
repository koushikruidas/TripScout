# Deployment (tripscout.co.in)

TripScout shares BunnyCal's Hetzner VM (`46.62.136.120`) but nothing else except the front door.

```
Internet → BunnyCal's Caddy (80/443)
             ├─ api.bunnycal.io  → bunnycal-api → PostgreSQL 17 on the host     (BunnyCal)
             └─ tripscout.co.in  ─edge network→ web → api → postgres 16         (TripScout, all in Docker)
```

| | TripScout |
|---|---|
| Folder / Linux user | `/opt/tripscout` / `tripscout` |
| Compose project | `tripscout` (`deploy/docker-compose.prod.yml`) |
| Images | Docker Hub, public: `<user>/tripscout-api`, `<user>/tripscout-web`, tag `sha-<7>` |
| Published ports | none |
| Limits | postgres 512 MB, api 1 GB, web 512 MB |
| Pipeline | `.github/workflows/ci-cd.yml`: test → build → push → deploy |

A `tripscout` user keeps files apart but is **not** a security boundary: anyone in the `docker` group effectively has root. A VM outage or a full disk affects both applications.

## 0. BunnyCal reboot fix (once, before anything else)
PostgreSQL on the host listens on `172.30.0.1`, which exists only after Docker creates BunnyCal's network. Nothing guarantees that order at boot.
```bash
echo 'net.ipv4.ip_nonlocal_bind=1' | sudo tee /etc/sysctl.d/60-postgres-bind.conf
sudo sysctl -p /etc/sysctl.d/60-postgres-bind.conf
sudo reboot                                       # quiet time; BunnyCal is briefly down
# after logging in again:
ss -ltn | grep 5432                               # 127.0.0.1 AND 172.30.0.1
curl https://api.bunnycal.io/actuator/health      # UP
# if 172.30.0.1 is missing: sudo systemctl restart postgresql@17-main
```
Add the setting to BunnyCal's `docs/runbooks/vm-provisioning.md` so a rebuilt server gets it.

## 1. Accounts and keys (once)
- **Docker Hub:** create `tripscout-api` and `tripscout-web` as **public** repositories (the server pulls without logging in). Create an access token with read, write and delete.
- **Deploy key:** `ssh-keygen -t ed25519 -f ~/.ssh/tripscout_deploy -N "" -C tripscout-deploy`
- **Google Maps:** a production key restricted to `https://tripscout.co.in/*`.
- **GitHub:** a private repository, with an environment named `TripScout_Production`.

Environment `TripScout_Production` secrets (the pipeline's `images` job also needs the two Docker Hub ones, so add those as **repository** secrets):

| Secret | Value |
|---|---|
| `DOCKERHUB_USERNAME`, `DOCKERHUB_TOKEN` | repository secrets |
| `HETZNER_HOST` | `46.62.136.120` |
| `HETZNER_USER` | `tripscout` |
| `HETZNER_SSH_KEY` | contents of `~/.ssh/tripscout_deploy` (the private key) |
| `HETZNER_DEPLOY_PATH` | `/opt/tripscout` |
| `PRODUCTION_ENV_FILE` | the whole production `.env`, below |

```
POSTGRES_PASSWORD=<openssl rand -hex 24>
GOOGLE_DRIVE_API_KEY=...
GOOGLE_MAPS_BROWSER_KEY=...
GA_MEASUREMENT_ID=G-XXXXXXXXXX      # optional: Google Analytics 4
CLARITY_PROJECT_ID=xxxxxxxxxx       # optional: Microsoft Clarity
TRIPSCOUT_CHECK_ENABLED=false
```
Keep a copy in your password manager: GitHub secrets cannot be read back. Every deploy overwrites the server's `.env` with this secret, so change settings here, not on the server. `POSTGRES_PASSWORD` takes effect only when the database is first created.

## 2. Server (once)
On your Mac: `cat ~/.ssh/tripscout_deploy.pub`. On the VM, as `bunnycal`:
```bash
sudo adduser --disabled-password --gecos "" tripscout
sudo usermod -aG docker tripscout
sudo install -d -o tripscout -g tripscout /opt/tripscout
sudo install -d -m 700 -o tripscout -g tripscout /home/tripscout/.ssh
echo '<the public key line>' | sudo tee /home/tripscout/.ssh/authorized_keys
sudo chown tripscout:tripscout /home/tripscout/.ssh/authorized_keys && sudo chmod 600 /home/tripscout/.ssh/authorized_keys
docker network create edge
```
Check from your Mac: `ssh -i ~/.ssh/tripscout_deploy tripscout@46.62.136.120 docker ps`.

## 3. First deploy
```bash
git branch main && git remote add origin git@github.com:<user>/TripScout.git && git push -u origin main
```
The pipeline starts TripScout; it is not reachable from the internet yet. It succeeds only if the API answers and a page renders.

## 4. First data load (once)
The first deploy creates an empty schema (Flyway). Copy the reviewed local data over it:
```bash
# on your Mac, local database running
docker compose -f deploy/docker-compose.yml exec -T postgres pg_dump -U tripscout -Fc tripscout > tripscout.dump
scp -i ~/.ssh/tripscout_deploy tripscout.dump tripscout@46.62.136.120:/opt/tripscout/
rm tripscout.dump
# on the VM, as tripscout, in /opt/tripscout
dc="docker compose --env-file .env --env-file .image.env -f docker-compose.prod.yml"
$dc stop api web
$dc exec -T postgres psql -U tripscout -d postgres -c "DROP DATABASE tripscout WITH (FORCE)" -c "CREATE DATABASE tripscout"
$dc exec -T postgres pg_restore -U tripscout -d tripscout --no-owner < tripscout.dump
$dc up -d --wait && rm tripscout.dump
```
From then on the production database is the master: don't restore over it without a fresh backup.

## 5. Go live
**5.1 DNS first** (GoDaddy → tripscout.co.in → DNS): remove the parking A records and any forwarding; add A `@` → `46.62.136.120` and A `www` → `46.62.136.120`, TTL 600. Wait until `dig +short tripscout.co.in` shows only that address.

**5.2 BunnyCal's Caddy.** The change is in the BunnyCal-api repository (`Caddyfile`: a `tripscout.co.in` block; `docker-compose.yaml`: Caddy joins `edge`). `/opt/bunnycal` is not a git checkout, so copy the two files by hand. First confirm the VM's copies still equal what the change was based on.
```bash
# on your Mac, in BunnyCal-api
ssh bunnycal@api.bunnycal.io mkdir -p tripscout-edge
scp Caddyfile docker-compose.yaml bunnycal@api.bunnycal.io:tripscout-edge/
# on the VM
cd /opt/bunnycal
diff Caddyfile ~/tripscout-edge/Caddyfile; diff docker-compose.yaml ~/tripscout-edge/docker-compose.yaml   # only the TripScout additions
docker run --rm -e APP_DOMAIN=api.bunnycal.io -v ~/tripscout-edge/Caddyfile:/etc/caddy/Caddyfile:ro \
  caddy:2.8-alpine caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile                        # Valid configuration
cp Caddyfile Caddyfile.before-tripscout && cp docker-compose.yaml docker-compose.yaml.before-tripscout
cp ~/tripscout-edge/Caddyfile ~/tripscout-edge/docker-compose.yaml .
docker compose config -q && docker compose up -d --no-deps --force-recreate caddy                           # few seconds' interruption
```
**5.3 Check:** `curl https://api.bunnycal.io/actuator/health` (UP), then open https://tripscout.co.in. The site is public from this moment. Search engines may list it (`INDEXABLE` in `web/src/lib/seo.ts`).

**Undo:** copy the two `.before-tripscout` files back and run the last command again.

Commit the BunnyCal change too, or a later copy from that repository would remove the TripScout route. Note that a merge to BunnyCal's `main` also builds and redeploys its API.

## 6. Everyday use
- **Deploy:** push to `main`.
- **Roll back:** Actions → ci-cd → Run workflow → `image_tag` = an earlier `sha-…`. Flyway has no down-migrations: an image older than the database's latest migration will not start.
- **Commands** (on the VM, `/opt/tripscout`, `dc` as above):
  ```bash
  $dc run --rm --no-deps -e SERVER_PORT=0 api --command=reviews
  $dc run --rm --no-deps -e SERVER_PORT=0 api --command=approve --slug=...
  ```

## 7. Not solved yet
- **Backups:** BunnyCal's backups do **not** include TripScout's database. Add a nightly `pg_dump` to off-server storage.
- **Monitoring:** add an uptime check and an 80% disk alert (a full disk can stop BunnyCal's database writes).
- **Nightly source check is OFF.** Extraction and translation need the local `claude` CLI. For now, import and translate on your Mac; moving that data to production needs a procedure that does not overwrite it.
- **The site is public without** legal and privacy pages or consent for Google scripts, and its footer says "participating operators" although none has agreed (see `status.md`).
