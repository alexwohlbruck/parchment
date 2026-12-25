# Database backups

The production database (Neon, `eu-central-1`) is dumped every night by the `parchment-backup`
container on the API host (`root@178.105.229.131`, `/opt/parchment`).

| | |
|---|---|
| Schedule | 04:00 UTC daily (`BACKUP_AT`), between Barrelman's 03:00 OSM update and 05:45 gtfs-watch |
| Pipeline | `pg_dump -Fc` → `age` → `rclone rcat`, streamed; nothing is written to the host's disk |
| Encryption | age, post-quantum hybrid recipient (`age1pq1…`). Only the public key is on the server |
| Bucket | R2 `parchment-backups` (WEUR), separate from `parchment-uploads` |
| Retention | R2 lifecycle: `daily/` deleted after 30 days, `monthly/` after 365 days. The first good backup of each month is copied to `monthly/` |
| Credentials | `R2_API_TOKEN` from Infisical; the S3 keys are derived from it at run time |
| Alerts | On failure: `BACKUP FAILED` in `docker logs parchment-backup` and a high-priority ntfy push to `BACKUP_ALERT_URL` (the Barrelman alerts topic) |
| Size and time | ~4 MB and ~9 s (December 2026) |

The code is in `db-backup/` (image `local/parchment-backup:1`, built on the host) and the service is
`parchment-backup` in `docker-compose.prod.yml` (behind the `backup` profile for self-hosters).

## The private key

The age identity is offline: `~/Documents/parchment-secrets/backup-age-key.txt` on Alex's Mac, to be moved into
the password manager. It is never on the server or in the repo. Without it the backups can't be read, so keep two
copies.

## Operating it

On the host, in `/opt/parchment`:

```bash
docker logs parchment-backup                      # schedule and results
docker exec parchment-backup backup.sh            # back up now
docker exec parchment-backup store lsl store:parchment-backups

# After changing db-backup/ or the service. The token must be passed: it's not in .env.
docker compose build parchment-backup
R2_API_TOKEN=$(infisical-secret R2_API_TOKEN) docker compose up -d --no-deps parchment-backup
```

`--no-deps` matters: never let it recreate `parchment-server`.

## Restoring

`scripts/db-restore.sh` restores into a **fresh, throwaway PostGIS 18 container** (`parchment-restore`), never
into an existing database, and prints row counts of the key tables.

```bash
scripts/db-restore.sh --list
scripts/db-restore.sh daily/parchment-20261214T181913Z.dump.age          # restore, count rows, remove
scripts/db-restore.sh --keep daily/parchment-20261214T181913Z.dump.age   # keep it on 127.0.0.1:5499
```

It reads the key from `~/Documents/parchment-secrets/backup-age-key.txt` (or `--key FILE`). It fetches objects
through the container on the host over SSH. If the host is gone, set `R2_API_TOKEN` (or `BACKUP_S3_*`) to read
the bucket directly. The plaintext dump exists only in a tmpfs inside a throwaway container. Neon's
`pg_session_jwt` extension is skipped because PostGIS has no equivalent.

To recover production from a restored copy, `pg_dump` it from `127.0.0.1:5499` and load it into a new Neon branch
or project, then point `POSTGRES_HOST` at it. Don't restore over the live database.

## Verified

2026-12-14: backed up prod, restored the file into a local PostGIS 18 container. users 27, collections 35,
bookmarks 113, bookmarks_collections 105, user_preferences 20 and 51 tables matched production exactly. A forced
failure logged `BACKUP FAILED` and delivered the ntfy alert.
