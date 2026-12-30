#!/bin/sh
# Runs backup.sh once a day at BACKUP_AT (UTC, HH:MM).
set -u
at=${BACKUP_AT:-04:00}

echo "parchment-backup: nightly at $at UTC"
while :; do
  now=$(date -u +%s)
  next=$(date -u -d "$(date -u +%F) $at" +%s)
  [ "$next" -le "$now" ] && next=$((next + 86400))
  sleep $((next - now))
  backup.sh || true
done
