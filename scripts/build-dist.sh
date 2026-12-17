#!/usr/bin/env bash
# Builds the release and debug APKs, verifies their signatures and copies them to dist/.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

: "${ANDROID_HOME:=${ANDROID_SDK_ROOT:-}}"
export ANDROID_HOME

if [[ -n "${GRADLE_BIN:-}" ]]; then
  GRADLE="$GRADLE_BIN"
elif command -v gradle >/dev/null 2>&1; then
  GRADLE="gradle"
else
  GRADLE="./gradlew"
fi

VERSION="$(grep -oP 'versionName = "\K[^"]+' app/build.gradle.kts)"
echo "==> UltraGit Uploader $VERSION"

bash scripts/generate-keystore.sh

echo "==> Running unit tests"
"$GRADLE" --console=plain :app:testDebugUnitTest

echo "==> Building release + debug APKs"
"$GRADLE" --console=plain :app:assembleRelease :app:assembleDebug

APKSIGNER="$(ls -d "${ANDROID_HOME}"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1 || true)"

mkdir -p dist
RELEASE_SRC="app/build/outputs/apk/release/app-release.apk"
DEBUG_SRC="app/build/outputs/apk/debug/app-debug.apk"
RELEASE_OUT="dist/UltraGit-Uploader-${VERSION}-release.apk"
DEBUG_OUT="dist/UltraGit-Uploader-${VERSION}-debug.apk"

cp "$RELEASE_SRC" "$RELEASE_OUT"
cp "$DEBUG_SRC" "$DEBUG_OUT"

if [[ -n "$APKSIGNER" ]]; then
  echo "==> Verifying signatures"
  "$APKSIGNER" verify --verbose "$RELEASE_OUT" | sed 's/^/    /'
  "$APKSIGNER" verify --verbose "$DEBUG_OUT" | sed 's/^/    /'
  "$APKSIGNER" verify --print-certs "$RELEASE_OUT" | sed 's/^/    /'
else
  echo "!! apksigner not found under \$ANDROID_HOME/build-tools; skipping signature verification" >&2
fi

echo "==> Packing the source"
tar --exclude=./.git --exclude=./app/build --exclude=./build --exclude=./dist \
  --exclude=./.gradle --exclude=./.openhands \
  -czf "dist/ultragit-uploader-${VERSION}-source.tar.gz" .

( cd dist && sha256sum ./*.apk ./*-source.tar.gz > SHA256SUMS )

echo "==> dist/"
ls -lh dist
