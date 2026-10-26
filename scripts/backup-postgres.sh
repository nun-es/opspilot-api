#!/usr/bin/env bash

set -Eeuo pipefail
umask 077

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=postgres-common.sh
source "$SCRIPT_DIR/postgres-common.sh"

require_command pg_dump
require_command pg_restore
require_command find
require_connection_environment
validate_database_name "$PGDATABASE"

BACKUP_DIR="${BACKUP_DIR:-$SCRIPT_DIR/../backups}"
BACKUP_RETENTION_DAYS="${BACKUP_RETENTION_DAYS:-14}"
[[ "$BACKUP_RETENTION_DAYS" =~ ^[0-9]+$ ]] \
  || fail "BACKUP_RETENTION_DAYS must be a non-negative integer"

mkdir -p -- "$BACKUP_DIR"
chmod 700 -- "$BACKUP_DIR"

safe_database="${PGDATABASE//[^a-zA-Z0-9_-]/_}"
timestamp="$(date -u +'%Y%m%dT%H%M%SZ')"
final_path="$BACKUP_DIR/${safe_database}_${timestamp}.dump"
[[ ! -e "$final_path" ]] || fail "Backup already exists: $final_path"

partial_path="$(mktemp "$BACKUP_DIR/.${safe_database}_${timestamp}.XXXXXX.partial")"
cleanup() {
  if [[ -n "${partial_path:-}" && -f "$partial_path" ]]; then
    rm -f -- "$partial_path"
  fi
}
trap cleanup EXIT INT TERM

log "Creating PostgreSQL backup for database '$PGDATABASE'..."
pg_dump \
  --host="$PGHOST" \
  --port="$PGPORT" \
  --username="$PGUSER" \
  --no-password \
  --format=custom \
  --compress=6 \
  --no-owner \
  --no-privileges \
  --file="$partial_path" \
  "$PGDATABASE"

[[ -s "$partial_path" ]] || fail "pg_dump produced an empty file"
pg_restore --list "$partial_path" >/dev/null
chmod 600 -- "$partial_path"
mv -- "$partial_path" "$final_path"
partial_path=""

log "Backup completed: $final_path"

if (( BACKUP_RETENTION_DAYS >= 0 )); then
  while IFS= read -r expired_backup; do
    log "Removing expired backup: $expired_backup"
    rm -f -- "$expired_backup"
  done < <(find "$BACKUP_DIR" -maxdepth 1 -type f -name "${safe_database}_*.dump" -mtime "+$BACKUP_RETENTION_DAYS" -print)
fi
