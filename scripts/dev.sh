#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

if [[ ! -f infra/compose.yaml ]]; then
  echo "Create infra/compose.yaml with the service definitions to start the stack." >&2
  exit 1
fi
exec docker compose -f infra/compose.yaml up --build "$@"
