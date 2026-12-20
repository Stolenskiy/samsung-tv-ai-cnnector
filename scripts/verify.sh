#!/usr/bin/env bash
# Full automated check: compile, all tests (fake TV, stdio integration), repo checks, jar.
set -euo pipefail
cd "$(dirname "$0")/.."
exec ./gradlew build --console=plain "$@"
