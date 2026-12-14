#!/usr/bin/env bash
# Restore a Parchment backup into a fresh PostGIS container. See docs/infra/backups.md.
#
#   scripts/db-restore.sh --list
#   scripts/db-restore.sh [--key FILE] [--port N] [--keep] <daily/….dump.age | monthly/… | ./file.dump.age>
#
# Objects come straight from the bucket when R2_API_TOKEN or BACKUP_S3_* is set,
# otherwise through the parchment-backup container on BACKUP_HOST. Needs only Docker.
set -euo pipefail

host=${BACKUP_HOST:-root@178.105.229.131}
bucket=${BACKUP_BUCKET:-parchment-backups}
key=${BACKUP_AGE_KEY:-$HOME/Documents/parchment-secrets/backup-age-key.txt}
port=5499
target=parchment-restore
tools=local/parchment-backup:1
pg_image=postgis/postgis:18-3.6
keep=false
list=false
source=""

while [ $# -gt 0 ]; do
  case $1 in
    --list) list=true ;;
    --key) key=$2; shift ;;
    --port) port=$2; shift ;;
    --keep) keep=true ;;
    -h | --help) sed -n 2,8p "$0"; exit 0 ;;
    *) source=$1 ;;
  esac
  shift
done

docker image inspect "$tools" >/dev/null 2>&1 ||
  docker build -q -t "$tools" "$(dirname "$0")/../db-backup" >/dev/null

store() {
  if [ -n "${R2_API_TOKEN:-}${BACKUP_S3_ACCESS_KEY_ID:-}" ]; then
    docker run --rm -e R2_API_TOKEN -e R2_ACCOUNT_ID -e BACKUP_S3_ENDPOINT -e BACKUP_S3_REGION \
      -e BACKUP_S3_PROVIDER -e BACKUP_S3_ACCESS_KEY_ID -e BACKUP_S3_SECRET_ACCESS_KEY \
      --entrypoint store "$tools" "$@"
  else
    # shellcheck disable=SC2029
    ssh "$host" docker exec parchment-backup store "$@"
  fi
}

if $list; then
  store lsl "store:$bucket" | sort -k2,3
  exit 0
fi

[ -n "$source" ] || { sed -n 4,5p "$0" >&2; exit 2; }
[ -r "$key" ] || { echo "Cannot read the age identity at $key" >&2; exit 1; }
if docker inspect "$target" >/dev/null 2>&1; then
  echo "$target already exists; remove it first: docker rm -f $target" >&2
  exit 1
fi

echo "Starting $pg_image as $target"
docker run -d --platform linux/amd64 --name "$target" -e POSTGRES_PASSWORD=restore -e POSTGRES_DB=parchment \
  -p "127.0.0.1:$port:5432" "$pg_image" >/dev/null
$keep || trap 'echo "Removing $target"; docker rm -f "$target" >/dev/null' EXIT
# The image restarts postgres once after its init scripts; wait for the final one.
until grep -q "PostgreSQL init process complete" < <(docker logs "$target" 2>&1) &&
  docker exec "$target" pg_isready -U postgres -d parchment -q 2>/dev/null; do sleep 1; done

ip=$(docker inspect -f '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}' "$target")

if [ -f "$source" ]; then
  read_backup() { cat "$source"; }
else
  read_backup() { store cat "store:$bucket/$source"; }
fi

echo "Restoring $source"
# Plaintext exists only in the tools container's tmpfs. Neon's pg_session_jwt has
# no PostGIS counterpart, so its entries are skipped.
read_backup | docker run --rm -i --tmpfs /tmp -v "$key:/key:ro" --entrypoint sh "$tools" -c "
  set -eu -o pipefail
  age --decrypt --identity /key > /tmp/db.dump
  pg_restore --list /tmp/db.dump | grep -v pg_session_jwt > /tmp/db.list
  pg_restore --no-owner --no-acl --exit-on-error --use-list=/tmp/db.list \
    --dbname=postgresql://postgres:restore@$ip:5432/parchment /tmp/db.dump
"

echo "Restored. Row counts:"
docker exec "$target" psql -U postgres -d parchment -tA -c "
  select 'users', count(*) from users union all
  select 'collections', count(*) from collections union all
  select 'bookmarks', count(*) from bookmarks union all
  select 'bookmarks_collections', count(*) from bookmarks_collections union all
  select 'user_preferences', count(*) from user_preferences union all
  select 'tables', count(*) from information_schema.tables where table_schema = 'public'"

$keep && echo "Kept at postgresql://postgres:restore@127.0.0.1:$port/parchment (docker rm -f $target when done)"
exit 0
