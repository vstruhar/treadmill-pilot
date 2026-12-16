#!/usr/bin/env bash
# Build a signed release APK. This does not build the debug APK.
# Gradle 8.11 needs JDK 17–23. The signing key is created once in .signing/
# and reused, so a later build can install over the same app.

set -euo pipefail

root="$(cd "$(dirname "$0")" && pwd)"
cd "$root"

java_major() {
  local home="$1"
  [[ -x "$home/bin/java" ]] || return 1
  "$home/bin/java" -version 2>&1 | sed -n 's/.* version "\([0-9][0-9]*\).*/\1/p' | head -1
}

java_in_range() {
  local major="${1:-}"
  [[ -n "$major" && "$major" -ge 17 && "$major" -le 23 ]]
}

choose_java() {
  local candidate major
  local homes=()

  if [[ -n "${JAVA_HOME:-}" ]]; then
    homes+=("$JAVA_HOME")
  fi

  if [[ -x /usr/libexec/java_home ]]; then
    local version home
    for version in 21 17 22 23; do
      if home="$(/usr/libexec/java_home -v "$version" 2>/dev/null)"; then
        homes+=("$home")
      fi
    done
  fi

  homes+=(
    /opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
    /usr/local/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
    /opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
    /usr/local/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
  )

  shopt -s nullglob
  homes+=(/usr/lib/jvm/java-2{1,2,3}-openjdk* /usr/lib/jvm/java-17-openjdk*)
  shopt -u nullglob

  for candidate in "${homes[@]}"; do
    major="$(java_major "$candidate" || true)"
    if java_in_range "$major"; then
      export JAVA_HOME="$candidate"
      export PATH="$JAVA_HOME/bin:$PATH"
      return
    fi
  done

  echo "JDK 17–23 is required. Gradle 8.11 cannot run on JDK 24 or newer." >&2
  exit 1
}

choose_sdk() {
  local dir candidate

  if [[ -n "${ANDROID_HOME:-}" && -d "$ANDROID_HOME" ]]; then
    export ANDROID_SDK_ROOT="$ANDROID_HOME"
    return
  fi
  if [[ -n "${ANDROID_SDK_ROOT:-}" && -d "$ANDROID_SDK_ROOT" ]]; then
    export ANDROID_HOME="$ANDROID_SDK_ROOT"
    return
  fi

  if [[ -f local.properties ]]; then
    dir="$(sed -n 's/^sdk.dir=//p' local.properties | head -1)"
    dir="${dir//\\:/:}"
    if [[ -n "$dir" && -d "$dir" ]]; then
      export ANDROID_HOME="$dir"
      export ANDROID_SDK_ROOT="$dir"
      return
    fi
  fi

  for candidate in "$HOME/Library/Android/sdk" "$HOME/Android/Sdk" "$HOME/Android/sdk"; do
    if [[ -d "$candidate" ]]; then
      export ANDROID_HOME="$candidate"
      export ANDROID_SDK_ROOT="$candidate"
      if [[ ! -f local.properties ]]; then
        printf 'sdk.dir=%s\n' "$candidate" > local.properties
      fi
      return
    fi
  done

  echo "Android SDK not found. Set ANDROID_HOME, or add sdk.dir to local.properties." >&2
  exit 1
}

prop() {
  local key="$1"
  local file="$2"
  local line
  line="$(grep -E "^${key}=" "$file" | head -1 || true)"
  printf '%s' "${line#*=}"
}

ensure_signing() {
  local dir="$root/.signing"
  local ks="$dir/release.keystore"
  local props="$dir/keystore.properties"

  if [[ -f "$ks" && -f "$props" ]]; then
    return
  fi
  if [[ -f "$ks" || -f "$props" ]]; then
    echo ".signing/ is incomplete. It needs both release.keystore and keystore.properties." >&2
    exit 1
  fi

  mkdir -p "$dir"
  local pass
  pass="$(openssl rand -hex 16)"
  (
    umask 077
    "$JAVA_HOME/bin/keytool" -genkeypair \
      -keystore "$ks" \
      -alias treadmill \
      -keyalg RSA \
      -keysize 2048 \
      -validity 10000 \
      -storepass "$pass" \
      -keypass "$pass" \
      -dname "CN=TreadmillPilot, O=TreadmillPilot, C=US" \
      >/dev/null
    cat > "$props" <<EOF
storePassword=${pass}
keyPassword=${pass}
keyAlias=treadmill
EOF
    chmod 600 "$ks" "$props"
  )
  echo "Created .signing/release.keystore. Keep that folder. Later updates must use the same key."
}

find_apksigner() {
  local tools=()
  shopt -s nullglob
  tools=("$ANDROID_HOME"/build-tools/*/apksigner)
  shopt -u nullglob
  if [[ ${#tools[@]} -eq 0 ]]; then
    echo "apksigner not found under $ANDROID_HOME/build-tools." >&2
    exit 1
  fi
  printf '%s\n' "${tools[@]}" | sort | tail -1
}

store_file=""
key_file=""
cleanup() {
  rm -f "$store_file" "$key_file"
}
trap cleanup EXIT

choose_java
choose_sdk
ensure_signing

./gradlew :app:assembleRelease

unsigned="app/build/outputs/apk/release/app-release-unsigned.apk"
if [[ ! -f "$unsigned" ]]; then
  echo "Expected the unsigned release APK at $unsigned" >&2
  exit 1
fi

props="$root/.signing/keystore.properties"
ks="$root/.signing/release.keystore"
store_pass="$(prop storePassword "$props")"
key_pass="$(prop keyPassword "$props")"
alias="$(prop keyAlias "$props")"
if [[ -z "$store_pass" || -z "$key_pass" || -z "$alias" ]]; then
  echo ".signing/keystore.properties must set storePassword, keyPassword, and keyAlias." >&2
  exit 1
fi

version="$(sed -n 's/^[[:space:]]*versionName = "\([^"]*\)".*/\1/p' app/build.gradle.kts | head -1)"
[[ -n "$version" ]] || version="release"
mkdir -p dist
out="$root/dist/TreadmillPilot-${version}.apk"
rm -f "$out"

signer="$(find_apksigner)"
store_file="$(mktemp)"
key_file="$(mktemp)"
chmod 600 "$store_file" "$key_file"
printf '%s' "$store_pass" > "$store_file"
printf '%s' "$key_pass" > "$key_file"

"$signer" sign \
  --ks "$ks" \
  --ks-key-alias "$alias" \
  --ks-pass "file:$store_file" \
  --key-pass "file:$key_file" \
  --out "$out" \
  "$unsigned"
"$signer" verify "$out" >/dev/null

ls -lh "$out"
