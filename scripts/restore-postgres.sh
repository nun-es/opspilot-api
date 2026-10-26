#!/usr/bin/env bash

set -Eeuo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=postgres-common.sh
source "$SCRIPT_DIR/postgres-common.sh"

usage() {
  printf 'Usage: %s /path/to/backup.dump\n' "$(basename "$0")" >&2
  exit 2
}

[[ $# -eq 1 ]] || usage
archive="$1"
[[ -f "$archive" && -r "$archive" ]] || fail "Backup is not a readable file: $archive"

require_command pg_restore
require_command psql
require_connection_environment
validate_database_name "$PGDATABASE"
pg_restore --list "$archive" >/dev/null || fail "The file is not a valid PostgreSQL custom archive"

table_count="$(psql --host="$PGHOST" --port="$PGPORT" --username="$PGUSER" --no-password \
  --dbname="$PGDATABASE" --tuples-only --no-align --set=ON_ERROR_STOP=1 \
  --command="SELECT count(*) FROM information_schema.tables WHERE table_schema NOT IN ('pg_catalog', 'information_schema');")" \
  || fail "Could not connect to target database '$PGDATABASE'"
[[ "$table_count" == "0" ]] \
  || fail "Target database '$PGDATABASE' is not empty; restore will not overwrite existing objects"

vector_available="$(psql --host="$PGHOST" --port="$PGPORT" --username="$PGUSER" --no-password \
  --dbname="$PGDATABASE" --tuples-only --no-align --set=ON_ERROR_STOP=1 \
  --command="SELECT count(*) FROM pg_available_extensions WHERE name = 'vector';")"
[[ "$vector_available" == "1" ]] \
  || fail "The target PostgreSQL server does not provide the pgvector extension"

expected_confirmation="RESTORE $PGDATABASE"
if [[ "${RESTORE_CONFIRMATION:-}" != "$expected_confirmation" ]]; then
  [[ -t 0 ]] || fail "Interactive confirmation required; set RESTORE_CONFIRMATION='$expected_confirmation' for automation"
  printf "Type '%s' to restore into the empty database: " "$expected_confirmation" >&2
  read -r confirmation
  [[ "$confirmation" == "$expected_confirmation" ]] || fail "Restore cancelled"
fi

log "Restoring archive into empty database '$PGDATABASE'..."
pg_restore \
  --host="$PGHOST" \
  --port="$PGPORT" \
  --username="$PGUSER" \
  --no-password \
  --dbname="$PGDATABASE" \
  --exit-on-error \
  --single-transaction \
  --no-owner \
  --no-privileges \
  "$archive"

log "Restore completed successfully in database '$PGDATABASE'."
