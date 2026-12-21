#!/usr/bin/env bash
set -euo pipefail
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=env.sh
source "$ROOT_DIR/scripts/env.sh"

APK_PATH="$ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk"
if [[ ! -f "$APK_PATH" ]]; then
  echo "APK not found at $APK_PATH. Run ./scripts/build.sh assembleDebug first." >&2
  exit 1
fi

if ! command -v adb >/dev/null 2>&1; then
  echo "adb not found in PATH." >&2
  exit 1
fi

echo "Connected devices:"
adb devices -l
echo "Installing $APK_PATH..."
adb install -r "$APK_PATH"
echo "Done! Grant Usage Access if needed:"
echo "  adb shell appops set com.frequentapps.widget GET_USAGE_STATS allow"
