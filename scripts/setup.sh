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

if [[ $# -eq 1 ]]; then
  echo "Project skills and agents are already included in this checkout."
fi
scripts/verify.sh
(cd frontend && npm ci)
(cd backend && ./gradlew spotlessCheck)
