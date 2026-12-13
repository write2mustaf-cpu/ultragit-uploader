#!/usr/bin/env bash
# Creates the release keystore used by `app/build.gradle.kts`.
# The keystore and its password file are ignored by git; keep a backup somewhere safe.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
KEYSTORE="$ROOT/signing/ultragit-release.jks"
PROPS="$ROOT/signing/keystore.properties"

mkdir -p "$ROOT/signing"

if [[ -f "$KEYSTORE" && -f "$PROPS" ]]; then
  echo "Keystore already present: $KEYSTORE"
  exit 0
fi

KEYTOOL="${JAVA_HOME:+$JAVA_HOME/bin/}keytool"
if ! command -v "$KEYTOOL" >/dev/null 2>&1; then
  echo "keytool not found. Set JAVA_HOME to a JDK 17 installation." >&2
  exit 1
fi

PASSWORD="${ULTRAGIT_STORE_PASSWORD:-$(head -c 48 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 28)}"
ALIAS="${ULTRAGIT_KEY_ALIAS:-ultragit}"

"$KEYTOOL" -genkeypair \
  -keystore "$KEYSTORE" \
  -alias "$ALIAS" \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10950 \
  -storepass "$PASSWORD" \
  -keypass "$PASSWORD" \
  -dname "CN=UltraGit Uploader, OU=Open Source, O=UltraGit, C=US"

umask 077
cat > "$PROPS" <<EOF
storeFile=signing/ultragit-release.jks
storePassword=$PASSWORD
keyAlias=$ALIAS
keyPassword=$PASSWORD
EOF

echo "Created $KEYSTORE"
echo "Password written to $PROPS (git-ignored). Back it up: losing it means you cannot ship updates."
