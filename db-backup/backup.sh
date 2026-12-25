#!/bin/sh
# Streams pg_dump -> age -> object storage. Nothing is written to local disk.
#
# Required: DATABASE_URL, BACKUP_AGE_RECIPIENT, BACKUP_BUCKET, and the credentials `store` reads.
# Optional: BACKUP_ALERT_URL, an ntfy-style topic POSTed to on failure.
set -eu -o pipefail

log() { echo "[$(date -u +%FT%TZ)] parchment-backup: $*"; }

started=$(date -u +%s)
month=$(date -u +%Y%m)
name="parchment-$(date -u +%Y%m%dT%H%M%SZ).dump.age"
daily="store:${BACKUP_BUCKET:-}/daily/$name"
partial=""

on_exit() {
  rc=$?
  set +e
  [ "$rc" -eq 0 ] && return
  log "BACKUP FAILED (exit $rc)"
  [ -n "$partial" ] && store deletefile "$partial" 2>/dev/null
  if [ -n "${BACKUP_ALERT_URL:-}" ]; then
    curl -sS --max-time 10 -H "Title: Parchment: nightly DB backup failed" -H "Priority: high" -H "Tags: warning" \
      -d "Exited $rc; see docker logs parchment-backup" "$BACKUP_ALERT_URL" >/dev/null || true
  fi
}
trap on_exit EXIT

: "${DATABASE_URL:?}" "${BACKUP_AGE_RECIPIENT:?}" "${BACKUP_BUCKET:?}"

# Keep the password out of argv, where ps would show it.
PGPASSWORD=$(printf '%b' "$(printf %s "$DATABASE_URL" | sed -nE 's|^[a-z]+://[^:/@]+:([^@]*)@.*|\1|p' | sed 's/%/\\x/g')")
export PGPASSWORD
db_url=$(printf %s "$DATABASE_URL" | sed -E 's|^([a-z]+://[^:/@]+):[^@]*@|\1@|')

log "dumping to $daily"
partial=$daily
pg_dump --format=custom --compress=6 --dbname="$db_url" |
  age --recipient "$BACKUP_AGE_RECIPIENT" |
  store rcat --s3-chunk-size 16M "$daily"

size=$(store lsjson --stat "$daily" | jq -r '.Size')
[ "$size" -gt 1024 ] || { log "uploaded object is only $size bytes"; exit 1; }
partial=""

# The first good backup of each month is also kept as that month's copy.
if [ -z "$(store lsf "store:$BACKUP_BUCKET/monthly/" --include "parchment-$month*")" ]; then
  store copyto "$daily" "store:$BACKUP_BUCKET/monthly/$name"
  log "kept as the monthly copy for $month"
fi

log "OK $name, $size bytes in $(($(date -u +%s) - started)) s"
