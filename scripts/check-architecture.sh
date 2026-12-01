#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

for role in frontend-dev financial-dev data-ai-dev; do
  skill="docs/agent-skills/$role/SKILL.md"
  if [[ ! -f "$skill" ]] || ! grep -qx "name: $role" "$skill" || ! grep -q '^description: .' "$skill"; then
    echo "Missing or invalid skill metadata: $skill" >&2
    exit 1
  fi
done
echo "Verified repository layout and skill metadata"
