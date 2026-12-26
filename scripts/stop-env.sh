#!/usr/bin/env bash
set -euo pipefail

ENGINE="${CONTAINER_ENGINE:-}"
if [ -z "$ENGINE" ]; then
  if command -v podman >/dev/null 2>&1; then ENGINE=podman; else ENGINE=docker; fi
fi
command -v "$ENGINE" >/dev/null 2>&1 || { echo "Не найден ни podman, ни docker" >&2; exit 1; }

for name in islab3-minio islab1-db; do
  if "$ENGINE" ps --format '{{.Names}}' | grep -qx "$name"; then
    echo "[..] останавливаю $name"
    "$ENGINE" stop "$name" >/dev/null
  else
    echo "[ok] $name уже остановлен"
  fi
done

echo "Окружение остановлено (данные в томах сохранены)."
