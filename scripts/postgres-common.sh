#!/usr/bin/env bash

set -Eeuo pipefail

log() {
  printf '%s\n' "$*"
}

fail() {
  printf 'Error: %s\n' "$*" >&2
  exit 1
}

require_command() {
  command -v "$1" >/dev/null 2>&1 || fail "Required command not found: $1"
}

require_connection_environment() {
  : "${PGHOST:=localhost}"
  : "${PGPORT:=5432}"
  : "${PGUSER:?Set PGUSER or configure a PostgreSQL service file}"
  : "${PGDATABASE:?Set PGDATABASE to the target database}"
  export PGHOST PGPORT PGUSER PGDATABASE
}

validate_database_name() {
  [[ "$1" =~ ^[a-zA-Z_][a-zA-Z0-9_-]{0,62}$ ]] \
    || fail "Unsafe PostgreSQL database name: $1"
}

