#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

if [[ $# -gt 1 || ( $# -eq 1 && $1 != --install-project-skills ) ]]; then
  echo "Usage: scripts/setup.sh [--install-project-skills]" >&2
  exit 2
fi

command -v python3 >/dev/null || { echo "Python 3 is required." >&2; exit 1; }
command -v npm >/dev/null || { echo "Install Node.js 22 with npm." >&2; exit 1; }
command -v java >/dev/null || [[ -x "${JAVA_HOME:-}/bin/java" ]] || {
  echo "Install JDK 17." >&2
  exit 1
}

scripts/verify.sh
(cd frontend && npm ci)
(cd backend && ./gradlew spotlessCheck)

if [[ $# -eq 1 ]]; then
  for source in docs/agent-skills/*; do
    target=".agents/skills/${source##*/}"
    mkdir -p "$target"
    if [[ -e "$target/SKILL.md" || -L "$target/SKILL.md" ]]; then
      cmp -s "$source/SKILL.md" "$target/SKILL.md" || {
        echo "Existing skill differs: $target/SKILL.md" >&2
        exit 1
      }
    else
      cp -n "$source/SKILL.md" "$target/SKILL.md"
    fi
  done
fi
