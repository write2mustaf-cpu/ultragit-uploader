# Privacy policy — UltraGit Uploader

_Last updated: 2026-12-18 · applies to `dev.ultragit.uploader` version 3.1.2 and later._

UltraGit Uploader has no backend. There is no account on our side, no analytics, no advertising, no
crash reporting service and no tracking of any kind.

## What the app stores on your device

| Data | Where it lives | Why |
| --- | --- | --- |
| GitHub token (personal access token or OAuth token) | encrypted with a key held by the Android Keystore (AES-256/GCM) | to call the GitHub API as you |
| GitHub account login and avatar URL | app-private storage | to show who is signed in |
| Upload queue, job history, part manifests | app-private storage (SQLite / files) | to resume work after a restart |
| Settings (theme, language, part size, speed cap, retries) | app-private storage | to remember your choices |

Nothing in that list leaves the device except the requests described below.

## What leaves your device

The app talks to exactly one service: **GitHub**, over HTTPS, using the host `api.github.com` and the
hosts GitHub itself redirects uploads to (`uploads.github.com`, `objects.githubusercontent.com`).

Those requests contain your token (in the `Authorization` header) and the file data you asked to
upload, split into parts when necessary. GitHub's own privacy statement governs what GitHub does with
it: <https://docs.github.com/en/site-policy/privacy-policies/github-privacy-statement>.

Optional GitHub sign-in through the OAuth device flow sends the device code to
`github.com/login/device` — again, GitHub only.

If you use the optional Shizuku integration, the app talks to the Shizuku service running on your own
device; no data leaves the phone through it.

## What the app does not do

- It does not upload files anywhere except the GitHub repository, release or branch you select.
- It does not modify, delete or recompress your original files.
- It does not read files you did not pick.
- It does not send your token to any server other than GitHub, and it never writes the token to a log
  file, a crash report or an exported archive.
- It does not contain advertising or analytics SDKs, and it does not request the advertising ID.

## Permissions

- **Internet / network state** — talking to GitHub.
- **Notifications** — showing upload progress, including from the foreground service.
- **Foreground service** — keeping a large upload alive while the screen is off.
- **Storage access** — only through the Android Storage Access Framework, which grants access to the
  files and folders you explicitly pick.

## Removing your data

Signing out deletes the stored token and the cached account details. Clearing the app's storage, or
uninstalling the app, removes the queue, the history and the manifests. Files you uploaded to GitHub
remain in your repository until you delete them there.

## Contact

Open an issue at <https://github.com/write2mustaf-cpu/ultragit-uploader/issues>.
