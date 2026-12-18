#!/usr/bin/env bash
# Builds the signed F-Droid repository from a release APK and publishes it to the `fdroid` branch.
#
#   scripts/build-fdroid-repo.sh [apk]
#
# The branch is served by raw.githubusercontent.com, so the repository URL users add in
# F-Droid / Droid-ify / Neo Store is:
#   https://raw.githubusercontent.com/<owner>/<repo>/fdroid/repo
#
# The repository signing key (fdroid/keystore.p12 and the password in fdroid/config.yml) is
# deliberately not in version control: losing it means every installed client has to remove and
# re-add the repository. Back it up before the first publish.
set -euo pipefail

cd "$(dirname "$0")/.."
ROOT=$(pwd)
BRANCH=${FDROID_BRANCH:-fdroid}
APK=${1:-$(ls -t dist/UltraGit-Uploader-*-release.apk | head -1)}
FDROID=${FDROID_BIN:-fdroid}

[ -f "$APK" ] || { echo "no APK: $APK" >&2; exit 1; }
[ -f fdroid/config.yml ] || {
    echo "fdroid/config.yml is missing. Copy fdroid/config.yml.example and run 'fdroid init' in fdroid/." >&2
    exit 1
}

export ANDROID_HOME=${ANDROID_HOME:-/workspace/tools/android-sdk}
export JAVA_HOME=${JAVA_HOME:-/workspace/tools/jdk-17.0.21.1+2}
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/build-tools/35.0.0:$PATH"

cp "$APK" fdroid/repo/
(cd fdroid && "$FDROID" update)

# fdroidserver signs index-v1.jar and index.jar with SHA-1 for Android < 4.3. Strict verifiers
# (JDK 17, and clients that follow it) treat such a jar as unsigned, so re-sign both with SHA-256.
python3 - <<'PY'
import os, subprocess, yaml
os.chdir("fdroid")
cfg = yaml.safe_load(open("config.yml"))
for jar in ("repo/index-v1.jar", "repo/index.jar"):
    subprocess.run(
        [
            "apksigner", "sign", "--min-sdk-version", "23", "--max-sdk-version", "24",
            "--v1-signing-enabled", "true", "--v2-signing-enabled", "false",
            "--v3-signing-enabled", "false", "--v4-signing-enabled", "false",
            "--ks", cfg["keystore"], "--ks-pass", "pass:" + cfg["keystorepass"],
            "--ks-key-alias", cfg["repo_keyalias"], "--key-pass", "pass:" + cfg.get("keypass", ""),
            jar,
        ],
        check=True,
        stdout=subprocess.DEVNULL,
    )
PY

cp store/appteka/icon-512.png fdroid/repo/icons/ultragit.png

worktree=$(mktemp -d)
git worktree add --detach "$worktree" HEAD >/dev/null
trap 'git worktree remove --force "$worktree"' EXIT

(
    cd "$worktree"
    if git fetch -q origin "$BRANCH" 2>/dev/null; then
        git checkout -q -B "$BRANCH" "origin/$BRANCH"
    else
        git checkout -q --orphan "$BRANCH"
    fi
    git rm -rf . -q
    cp -r "$ROOT/fdroid/repo" repo
    cp "$ROOT/fdroid/README.published.md" README.md
    git add -A
    git -c user.name="${GIT_AUTHOR_NAME:-openhands}" \
        -c user.email="${GIT_AUTHOR_EMAIL:-openhands@all-hands.dev}" \
        commit -q -m "F-Droid repository: $(basename "$APK" .apk)"
    git push -q origin "$BRANCH"
)

echo "published to branch $BRANCH"
