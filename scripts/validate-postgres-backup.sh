#!/usr/bin/env bash

set -Eeuo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=postgres-common.sh
source "$SCRIPT_DIR/postgres-common.sh"

usage() {
  printf 'Usage: %s /path/to/backup.dump --yes\n' "$(basename "$0")" >&2
  exit 2
}

[[ $# -eq 2 && "$2" == "--yes" ]] || usage
archive="$1"
[[ -f "$archive" && -r "$archive" ]] || fail "Backup is not a readable file: $archive"

require_command createdb
require_command dropdb
require_command pg_restore
require_command psql
require_connection_environment
pg_restore --list "$archive" >/dev/null || fail "The file is not a valid PostgreSQL custom archive"

PGADMIN_DATABASE="${PGADMIN_DATABASE:-postgres}"
validate_database_name "$PGADMIN_DATABASE"
validation_database="opspilot_restore_validation_$(date -u +'%Y%m%d_%H%M%S')_${RANDOM}"
validate_database_name "$validation_database"
created=false

cleanup() {
  if [[ "$created" == true && "$validation_database" == opspilot_restore_validation_* ]]; then
    dropdb \
      --host="$PGHOST" \
      --port="$PGPORT" \
      --username="$PGUSER" \
      --no-password \
      --force \
      --if-exists \
      "$validation_database" >/dev/null
    log "Removed isolated validation database '$validation_database'."
  fi
}
trap cleanup EXIT INT TERM

database_exists="$(psql --host="$PGHOST" --port="$PGPORT" --username="$PGUSER" --no-password \
  --dbname="$PGADMIN_DATABASE" --tuples-only --no-align --set=ON_ERROR_STOP=1 \
  --command="SELECT count(*) FROM pg_database WHERE datname = '$validation_database';")"
[[ "$database_exists" == "0" ]] || fail "Generated validation database already exists"

vector_available="$(psql --host="$PGHOST" --port="$PGPORT" --username="$PGUSER" --no-password \
  --dbname="$PGADMIN_DATABASE" --tuples-only --no-align --set=ON_ERROR_STOP=1 \
  --command="SELECT count(*) FROM pg_available_extensions WHERE name = 'vector';")"
[[ "$vector_available" == "1" ]] || fail "The PostgreSQL server does not provide pgvector"

log "Creating isolated validation database '$validation_database'..."
createdb \
  --host="$PGHOST" \
  --port="$PGPORT" \
  --username="$PGUSER" \
  --no-password \
  --template=template0 \
  "$validation_database"
created=true

pg_restore \
  --host="$PGHOST" \
  --port="$PGPORT" \
  --username="$PGUSER" \
  --no-password \
  --dbname="$validation_database" \
  --exit-on-error \
  --single-transaction \
  --no-owner \
  --no-privileges \
  "$archive"

restored_tables="$(psql --host="$PGHOST" --port="$PGPORT" --username="$PGUSER" --no-password \
  --dbname="$validation_database" --tuples-only --no-align --set=ON_ERROR_STOP=1 \
  --command="SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public';")"
[[ "$restored_tables" =~ ^[1-9][0-9]*$ ]] || fail "Validation restore did not create application tables"

vector_installed="$(psql --host="$PGHOST" --port="$PGPORT" --username="$PGUSER" --no-password \
  --dbname="$validation_database" --tuples-only --no-align --set=ON_ERROR_STOP=1 \
  --command="SELECT count(*) FROM pg_extension WHERE extname = 'vector';")"
[[ "$vector_installed" == "1" ]] || fail "Validation restore did not install the pgvector extension"

log "Backup validated successfully: $restored_tables public tables and pgvector present."
