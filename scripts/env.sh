#!/usr/bin/env bash
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

if [[ -f "$SCRIPT_DIR/env.local.sh" ]]; then
  # shellcheck source=/dev/null
  source "$SCRIPT_DIR/env.local.sh"
fi

if [[ -n "${ANDROID_ENV_DIR:-}" && -d "$ANDROID_ENV_DIR" ]]; then
  if [[ -d "$ANDROID_ENV_DIR/jdk" ]]; then
    export JAVA_HOME="${JAVA_HOME:-$ANDROID_ENV_DIR/jdk}"
    export PATH="$JAVA_HOME/bin:$PATH"
  fi
  if [[ -d "$ANDROID_ENV_DIR/sdk" ]]; then
    export ANDROID_HOME="${ANDROID_HOME:-$ANDROID_ENV_DIR/sdk}"
  fi
  export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
  if [[ -x "$ANDROID_ENV_DIR/arm64-tools/aapt2" ]]; then
    export AAPT2_OVERRIDE="${AAPT2_OVERRIDE:-$ANDROID_ENV_DIR/arm64-tools/aapt2}"
  fi
  if [[ -n "${ANDROID_HOME:-}" ]]; then
    if [[ -d "$ANDROID_HOME/platform-tools" ]]; then
      export PATH="$ANDROID_HOME/platform-tools:$PATH"
    fi
    if [[ -d "$ANDROID_HOME/cmdline-tools/latest/bin" ]]; then
      export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
    fi
  fi
  if [[ -d "$ANDROID_ENV_DIR/arm64-tools" ]]; then
    export PATH="$ANDROID_ENV_DIR/arm64-tools:$PATH"
  fi
  if [[ -d "$ANDROID_ENV_DIR/gradle/gradle-8.10.2/bin" ]]; then
    export PATH="$ANDROID_ENV_DIR/gradle/gradle-8.10.2/bin:$PATH"
  fi
else
  export ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
  export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$ANDROID_HOME}"
  export AAPT2_OVERRIDE="${AAPT2_OVERRIDE:-}"
  if [[ -d "$ANDROID_HOME/platform-tools" ]]; then
    export PATH="$ANDROID_HOME/platform-tools:$PATH"
  fi
fi

export GRADLE_USER_HOME="${GRADLE_USER_HOME:-$HOME/.gradle}"
