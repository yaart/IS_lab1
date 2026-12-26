#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT_DIR"

ENGINE="${CONTAINER_ENGINE:-}"
if [ -z "$ENGINE" ]; then
  if command -v podman >/dev/null 2>&1; then ENGINE=podman; else ENGINE=docker; fi
fi
command -v "$ENGINE" >/dev/null 2>&1 || { echo "Не найден ни podman, ни docker" >&2; exit 1; }

ensure_container() {
  local name="$1"; shift
  if "$ENGINE" ps --format '{{.Names}}' | grep -qx "$name"; then
    echo "[ok] $name уже запущен"
  elif "$ENGINE" ps -a --format '{{.Names}}' | grep -qx "$name"; then
    echo "[..] запускаю существующий $name"
    "$ENGINE" start "$name" >/dev/null
  else
    echo "[..] создаю $name"
    "$ENGINE" run -d --name "$name" "$@" >/dev/null
  fi
}

ensure_container islab1-db \
  -e POSTGRES_DB=studs \
  -e POSTGRES_USER=myuser \
  -e POSTGRES_PASSWORD=mypassword \
  -p 5433:5432 \
  -v islab1-pgdata:/var/lib/postgresql/data \
  docker.io/library/postgres:16-alpine

echo "[..] жду готовности PostgreSQL..."
for _ in $(seq 1 60); do
  if "$ENGINE" exec islab1-db pg_isready -U myuser -d studs >/dev/null 2>&1; then
    break
  fi
  sleep 1
done

for db in studs_test lab3 lab3_test; do
  if ! "$ENGINE" exec islab1-db psql -U myuser -d studs -tAc \
        "SELECT 1 FROM pg_database WHERE datname='$db'" | grep -q 1; then
    "$ENGINE" exec islab1-db createdb -U myuser "$db"
    echo "[ok] создана БД $db"
  fi
done

ensure_container islab3-minio \
  -e MINIO_ROOT_USER=minioadmin \
  -e MINIO_ROOT_PASSWORD=minioadmin \
  -p 9000:9000 \
  -p 9001:9001 \
  -v islab3-miniodata:/data \
  docker.io/minio/minio:latest server /data --console-address ":9001"

echo
echo "Окружение готово:"
"$ENGINE" ps --filter name=islab1-db --filter name=islab3-minio \
  --format '  {{.Names}}\t{{.Status}}\t{{.Ports}}'
echo
echo "PostgreSQL : localhost:5433 (myuser/mypassword, БД studs, studs_test, lab3, lab3_test)"
echo "MinIO API  : http://localhost:9000 (minioadmin/minioadmin)"
echo "MinIO UI   : http://localhost:9001"
