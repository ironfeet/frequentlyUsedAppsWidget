#!/usr/bin/env bash
set -euo pipefail
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=env.sh
source "$ROOT_DIR/scripts/env.sh"

cd "$ROOT_DIR"
GRADLE_ARGS=("$@")
if [[ ${#GRADLE_ARGS[@]} -eq 0 ]]; then
  GRADLE_ARGS=("assembleDebug")
fi

if [[ "$(uname -m)" == "aarch64" && -n "${AAPT2_OVERRIDE:-}" && -x "${AAPT2_OVERRIDE}" ]]; then
  GRADLE_ARGS+=("-Pandroid.aapt2FromMavenOverride=$AAPT2_OVERRIDE")
fi

./gradlew "${GRADLE_ARGS[@]}"
