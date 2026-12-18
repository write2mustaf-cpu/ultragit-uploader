# The UltraGit F-Droid repository

`scripts/build-fdroid-repo.sh` turns a release APK into a signed F-Droid repository and pushes it to
the `fdroid` branch, which `raw.githubusercontent.com` serves:

```
https://raw.githubusercontent.com/write2mustaf-cpu/ultragit-uploader/fdroid/repo
```

That URL is what users paste into F-Droid, Droid-ify or Neo Store. It is a real repository — index
signed, APK hash and signing certificate recorded — not a download link.

## First-time setup (once per machine)

```bash
pip install fdroidserver
cd fdroid
cp config.yml.example config.yml
fdroid init                 # generates keystore.p12 and fills in the passwords
```

`fdroid init` writes the keystore password into `config.yml`. **Neither `config.yml` nor
`keystore.p12` is committed** — both are in `.gitignore`. Back them up somewhere safe: if the key is
lost, every installed client has to remove the repository and add it again.

## Publishing a release

```bash
scripts/build-fdroid-repo.sh dist/UltraGit-Uploader-3.1.2-release.apk
```

The script copies the APK into `repo/`, runs `fdroid update`, restores the 512 px repository icon and
commits the result to the `fdroid` branch.

Then check the published result the way a client reads it — index hash chain, APK size and SHA-256,
and the signing certificate the index pins:

```bash
scripts/verify-fdroid-repo.py
```

## What is in the index

`metadata/dev.ultragit.uploader.yml` in this directory is the *repository* metadata (description,
categories, screenshot list, allowed signing key). The store-facing text lives in
`fastlane/metadata/android/`, which is what F-Droid.org and IzzyOnDroid read; the file
`store/fdroid/dev.ultragit.uploader.yml` is the draft for an upstream `fdroiddata` merge request.

## When a client refuses the repository

- **A browser shows 404 at the bare URL.** That is expected: `raw.githubusercontent.com` has no
  directory listing. A client appends `/entry.jar` and `/index-v2.json` itself. To see that the
  repository is alive in a browser, open
  <https://raw.githubusercontent.com/write2mustaf-cpu/ultragit-uploader/fdroid/repo/entry.json>,
  or browse the files at
  <https://github.com/write2mustaf-cpu/ultragit-uploader/tree/fdroid/repo>.
- **Paste the URL without a trailing slash** — `.../fdroid/repo`, not `.../fdroid/repo/`.
- **Right after a republish, raw.githubusercontent.com keeps serving the previous index for about
  five minutes**, which a client reports as a hash mismatch or "no apps". Wait, then refresh the
  repository in the client.
- **Weak signatures.** `fdroid update` signs `index-v1.jar` and `index.jar` with SHA-1 so that
  Android 4.3 can read them; strict verifiers treat such a jar as unsigned. The publish script
  re-signs both with SHA-256 after every build, and `scripts/verify-fdroid-repo.py` fails the run if
  `entry.jar` does not verify.
