#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

for guide in AGENTS.md frontend/AGENTS.md backend/AGENTS.md; do
  [[ -s "$guide" ]] || { echo "Missing agent guide: $guide" >&2; exit 1; }
done

for role in frontend backend; do
  config=".codex/agents/$role.toml"
  [[ -s "$config" ]] || { echo "Missing agent configuration: $config" >&2; exit 1; }
done

for role in financial-dev data-ai-dev; do
  skill=".agents/skills/$role/SKILL.md"
  if [[ ! -f "$skill" ]] || ! grep -qx "name: $role" "$skill" || ! grep -q '^description: .' "$skill"; then
    echo "Missing or invalid skill metadata: $skill" >&2
    exit 1
  fi
done
echo "Verified repository layout and skill metadata"
