#!/usr/bin/env bash
# Pushes the current branch and publishes dist/*.apk as a GitHub release.
# Usage: GITHUB_TOKEN=... scripts/publish-release.sh [owner/repo] [tag]
set -euo pipefail

REPO="${1:-write2mustaf-cpu/ultragit-uploader}"
TAG="${2:-v1.0.1}"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

: "${GITHUB_TOKEN:?set GITHUB_TOKEN}"
export GITHUB_TOKEN

VERSION="$(grep -oP 'versionName = "\K[^"]+' app/build.gradle.kts)"
APK="dist/UltraGit-Uploader-${VERSION}-release.apk"
[[ -f "$APK" ]] || { echo "!! $APK missing — run scripts/build-dist.sh first" >&2; exit 1; }

if ! git remote get-url origin >/dev/null 2>&1; then
  git remote add origin "https://github.com/${REPO}.git"
fi

echo "==> Pushing $(git branch --show-current) to ${REPO}"
git push -u origin "HEAD:main"

echo "==> Creating release ${TAG}"
if gh release view "$TAG" --repo "$REPO" >/dev/null 2>&1; then
  gh release upload "$TAG" "$APK" dist/SHA256SUMS --repo "$REPO" --clobber
else
  gh release create "$TAG" "$APK" dist/SHA256SUMS \
    --repo "$REPO" \
    --title "UltraGit Uploader ${VERSION}" \
    --notes "Signed APK (minSdk 24) plus checksums. Source is the tagged commit."
fi

gh release view "$TAG" --repo "$REPO" --json url,assets \
  --template '{{.url}}{{"\n"}}{{range .assets}}{{.name}} {{.size}} bytes{{"\n"}}{{end}}'
