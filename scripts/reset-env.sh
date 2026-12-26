#!/usr/bin/env bash
set -euo pipefail

ENGINE="${CONTAINER_ENGINE:-}"
if [ -z "$ENGINE" ]; then
  if command -v podman >/dev/null 2>&1; then ENGINE=podman; else ENGINE=docker; fi
fi
command -v "$ENGINE" >/dev/null 2>&1 || { echo "Не найден ни podman, ни docker" >&2; exit 1; }

for name in islab3-minio islab1-db; do
  if "$ENGINE" ps -a --format '{{.Names}}' | grep -qx "$name"; then
    echo "[..] удаляю контейнер $name"
    "$ENGINE" rm -f "$name" >/dev/null
  fi
done

for volume in islab3-miniodata islab1-pgdata; do
  if "$ENGINE" volume inspect "$volume" >/dev/null 2>&1; then
    echo "[..] удаляю том $volume"
    "$ENGINE" volume rm -f "$volume" >/dev/null
  fi
done

echo "Окружение сброшено. Запустите scripts/start-env.sh для создания заново."
