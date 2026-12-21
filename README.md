<div align="center">

<img src="dist/icon-preview.png" width="132" alt="UltraGit Uploader icon" />

# UltraGit Uploader

**Move multi-gigabyte files from an Android phone to GitHub — chunked, resumable and verifiable.**

[![License: MIT](https://img.shields.io/badge/license-MIT-4c4df5.svg)](LICENSE)
[![Appteka](https://img.shields.io/badge/Appteka-3.1.2-2f6f4e.svg)](https://appteka.store/app/59er350831)
![minSdk 24](https://img.shields.io/badge/minSdk-24%20(Android%207)-3ddc84.svg)
![targetSdk 35](https://img.shields.io/badge/targetSdk-35-3ddc84.svg)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7f52ff.svg)
![Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285f4.svg)

</div>

---

UltraGit Uploader is an open-source Android client for pushing archives, APKs, ISO images and
project bundles to GitHub **without unpacking or modifying them**. Files that exceed GitHub's
per-asset limit are split into parts with a SHA-256 manifest, uploaded as release assets and can be
reassembled byte-for-byte later — on the phone itself, or with any script that reads the manifest.

The app is a queue manager, not a single "upload" button: strategies, part sizes, parallelism,
retries, bandwidth caps and verification are all explicit and visible.

## Table of contents

- [What is verified, and what is not](#what-is-verified-and-what-is-not)
- [Features](#features)
- [Upload strategies and GitHub limits](#upload-strategies-and-github-limits)
- [Chunking, manifest and restore](#chunking-manifest-and-restore)
- [Resume semantics](#resume-semantics)
- [Architecture](#architecture)
- [User interface](#user-interface)
- [Security and privacy](#security-and-privacy)
- [Performance notes](#performance-notes)
- [Download](#download)
- [Changelog](CHANGELOG.md)
- [Build and install](#build-and-install)
- [Signing and `dist/` artifacts](#signing-and-dist-artifacts)
- [Tests](#tests)
- [Known limits and non-goals](#known-limits-and-non-goals)
- [Roadmap](#roadmap)
- [العربية](#العربية)
- [License](#license)

## What is verified, and what is not

Being explicit here is more useful than a feature list:

| Verified in this repository | How |
| --- | --- |
| Chunk planning, part naming, size accounting | `ChunkPlannerTest`, `StrategySelectorTest` (JVM) |
| Per-part SHA-256, manifest round-trip, reassembly, corruption detection | `FileHasherAndManifestTest` (JVM) |
| Retry/backoff policy, rate-limit handling, speed limiter | `RetryTest`, `SpeedLimiterTest` (JVM) |
| A manual "Repository" choice for a file over 100 MiB becomes a release plan | `StrategySelectorTest` |
| The real engine pushes a file into a real branch of github.com | `EngineLiveTest` (opt-in, deletes the branch) |
| A repository with no commits accepts an upload | `RepoTreeUploadTest` (parentless first commit), `ReleaseUploadEngineTest` (README bootstrap before the release) |
| Token scopes are judged before an upload starts | `TokensTest` (classic, fine-grained, empty header) |
| **Telling a quota 403 from a permission 403, a 404 from a lost grant** | `ErrorReportTest` (JVM), `TextsTest` (EN/AR wording), `ReleaseUploadEngineTest` (stored task error) |
| **A file above GitHub's 100 MiB limit, against the real API** | `GitHubLiveTest` run with `ULTRAGIT_LIVE_BYTES=230686720 ULTRAGIT_LIVE_PART=104857600`: 220 MiB split into 3 parts, uploaded to a throw-away release, downloaded, reassembled, SHA-256 matched (22 s) |
| **The 5 GiB path, streaming under a 256 MB heap** | `LargeFileStreamingTest` run with `ULTRAGIT_LARGE_BYTES=5368709120`: split, hashed, reassembled byte for byte (167 s, no OOM) |
| GitHub API request shapes (release, asset, blob, LFS batch) | `GitHubApiTest` with MockWebServer |
| **App boots: container, Room schema, DataStore, resources** | `AppStartupTest` with Robolectric (SDK 34) |
| **Real upload → download → reassembly against github.com** | `GitHubLiveTest` (opt-in, see [Tests](#tests)) |
| **The real engine pushes a file into a real branch** | `EngineLiveTest` (opt-in): 3 MB through `UploadEngine` → `REPO_COMMIT`, task `COMPLETED`, GitHub reports the same blob, raw Contents API returns identical bytes, branch deleted afterwards |
| **The real engine unpacks an archive into a real branch** | `EngineLiveTest` (opt-in): ZIP with a text file and a 64 KiB binary → `REPO_TREE`, both files read back byte for byte from the new branch, branch deleted afterwards |
| A socket that times out mid-upload | `NetworkRetryTest`: first lookup hangs until the read timeout, the engine marks the task as waiting, the network comes back and the same task completes; `NetworkGateTest` keeps a 403/422 from being treated as a connection problem |
| **A repository file is listed and deleted for real** | `RepoFilesLiveTest` runs against github.com: a file is committed to a throw-away branch, found by the listing (size and blob sha checked), deleted through the same call the UI makes, and the listing is checked again to prove it is gone; the branch is removed afterwards. `RepoFilesApiTest` pins the two shapes the Contents API returns, the path/branch encoding, and that a 409 surfaces instead of being swallowed. A second live case proves the browser's branch argument decides what is visible: a file committed to a feature branch appears there and never in the default branch listing |
| **A folder and a file are deleted in one commit, the sibling survives** | `RepoFilesLiveTest`: a folder of two files plus a loose file are picked together, `DeletePlan` expands them to three blob paths, one commit drops all three, the unpicked sibling still reads back, and the new head has one parent. `DeletePlanTest` pins the expansion rules (a folder never swallows a name that merely shares its prefix) |
| **Three files move in one commit, each blob untouched** | `RepoFilesLiveTest`: three blobs are committed to one folder, moved to another with a single `movePaths` call, and all three report their original shas at the new paths while the source folder reads back empty — one parent on the new head. `FolderDeleteApiTest` pins the batch payload (two re-points, two `sha: null` deletions, the untouched file absent) and the two refusals: two moves onto one path, and a destination already taken |
| **A file and a folder are moved for real, and the blob is not re-uploaded** | `RepoFilesLiveTest` on github.com: a 2 KB blob is committed, moved to another folder, and the file at the new path reports **the same blob sha** — proof the bytes never left the machine; the old folder reads back empty and the new head has one parent. A folder with a nested file is moved the same way and both blobs keep their shas. `FolderDeleteApiTest` pins the tree body (`sha` re-pointed, old path `null`, `mode` carried) and the two refusals |
| **A folder is deleted in one commit, and its siblings survive** | `RepoFilesLiveTest` on github.com: three files are committed across a nested folder plus one sibling, the folder is removed through `deletePathsInOneCommit`, then the folder reads back empty, the sibling keeps its exact blob sha, and the new head has exactly one parent — the commit that was there before. `FolderDeleteApiTest` pins the five-call sequence, the `"sha":null` tree entries, the `base_tree`, and `"force":false`; a missing branch stops after one request |
| **A file shared from another app reaches the queue** | `ShareIntentUiTest`: a real `ACTION_SEND` into the real activity, the content resolver serving the bytes, the name appearing on the Files screen; `ShareAdoptTest` re-reads the adopted file after the grant is revoked; `InboxPurgeTest` pins what the sweeper keeps and deletes |
| A path with stray slashes lands where the user meant | `RemotePathTest`, plus an engine test committing `/dist//` as `dist/archive.zip` |
| **The assistant's only write path: load → rewrite → commit over real HTTP** | `AiEditorFlowTest`: a local server serves the file and the model's answer, GitHub answers `409` on the commit, and the state must end in `CONFLICT` with GitHub's message — not in a provider error |
| **Every failure names the thing that failed** | `AiFailuresTest`: a stale sha is a conflict, a rejected token is a GitHub failure, an HTML error page never reaches the card, a dropped socket stays a network failure |
| **No string ships in only one language** | `StringsParityTest`: a key missing from `ar`/`ru`, an orphan key, or a `%1$s` translated into `%1$d` fails the build |
| Release APK builds, is signed and installs (manifest/badging inspected) | `scripts/build-dist.sh`, `apksigner verify` |

Not verified here, because it needs hardware or a special repository:

- UI behaviour on a physical phone or emulator (the APK compiles and the manifest is valid, but no
  instrumented UI test was run in this environment).
- A real multi-gigabyte transfer over a mobile network. The code paths are the same as the 12 MiB
  live test, and nothing is buffered in RAM, but a 5–50 GB run has not been executed end-to-end.
  What *is* measured: a **4 GiB** file split, hashed part by part and reassembled under a **256 MB**
  heap with **18 MB** peak usage (`LargeFileStreamingTest`, 109 s), so memory cost does not grow with
  file size.
- Git LFS bandwidth limits: the object round trip is verified live (`LfsLiveTest`), but the quota
  itself is not exercised.

## Features

**Upload engine**

- Four transports: Git repository commit, release asset, chunked release, Git LFS — chosen
  automatically or forced by the user, always with a visible reason.
- Streaming everywhere: parts are read from a `RandomAccessSource` and written straight to the
  socket. No full-file buffers, no temporary copies of the original file.
- Part-level parallelism (1–4 concurrent parts), exponential backoff with jitter, `Retry-After`
  and `X-RateLimit-*` aware throttling.
- Bandwidth cap (KB/s) applied to both uploads and downloads.
- Pause/cancel abort the socket within one 64 KiB buffer instead of waiting for the current part.
- Verification after upload: GitHub's own asset digest when available, plus size checks and the
  manifest cross-check; repository uploads compare the committed blob SHA.
- Queue with pause / resume / cancel / retry / delete, persisted in Room so a process death or a
  reboot does not lose the plan.

**File handling**

- ZIP, 7Z, RAR, TAR, APK, XAPK, APKS, AAB, ISO and arbitrary binaries, uploaded as-is.
- Original files are never deleted, re-compressed or rewritten; only read.
- Storage Access Framework picker, multi-select and whole-folder selection, `DocumentFile`
  traversal, and streaming reads via `ContentResolver`.
- Optional Shizuku integration for paths the SAF picker cannot reach; every command requires an
  explicit Shizuku grant, nothing runs silently.
- **Share a file straight in**: `ACTION_SEND` and `ACTION_SEND_MULTIPLE` from any file manager or
  archive app. A share grant dies with the activity, so UltraGit persists it when the sender allows
  that and otherwise copies the bytes once into its own inbox, where the task keeps them across a
  restart, a reboot or a cache wipe. The copy is deleted when the upload ends; an orphan left by a
  killed process is swept at the next start.

**Restore**

- Lists releases and their assets, downloads the manifest, verifies every part, reassembles and
  writes the result to a destination you pick — the destination is only written after the final
  SHA-256 matches.

**GitHub management**

- Repository browser: walk any branch folder by folder, see each file's real size, and delete a
  file with one confirmation that names the file and the branch. The branch name in the header is
  the branch picker — switching starts at the root, because a path from one branch rarely exists on
  another — and the current path gets its own line so a deep folder stays readable at 320dp.
- **Rename or move a file or a folder — in one commit, without uploading a byte.** Git keeps the
  blobs; only the paths change, so moving a 2 GB asset costs the same five calls as moving a 2 KB
  one, and the executable bit survives. Refused when the target path is taken, when a folder would
  land inside itself, and when the source is not in the tree — all before the branch is touched.
- **Move many files at once.** Pick any number of rows and send them into one folder: still one
  commit, still no bytes over the wire, and the destination is a plain path you type (blank means
  the repository root). Each file keeps its own name; a name that would collide is refused before
  the branch is touched, not silently overwritten.
- **Delete a mixed selection in one commit.** Files and folders can be picked together; a folder
  counts as the files inside it, so the confirmation says how many blobs are really going. One tree
  write, one commit, siblings untouched.
- **Delete a whole folder in one commit.** The count is read first and the confirmation names it
  ("Delete all 12 files under “build/outputs/apk” in main?"), then the tree is rebuilt without those
  blobs, committed on top of the branch head and the ref is moved with `force: false` — five calls
  however many files there are, all of them or none, and a branch that moved meanwhile fails instead
  of losing the commits that landed. The delete is a normal commit
  (`DELETE /contents` with the blob sha), so a listing that went stale cannot remove the wrong
  bytes — GitHub rejects it instead.
- Releases: list, create, verify every part against the manifest, delete an asset or a whole
  release, each behind a confirmation.
- Repositories: list public and private, search, create, and pick branch and path per upload.

**AI assistant (bring your own key)**

- Nine providers out of the box — OpenAI, OpenRouter, Groq, DeepSeek, Together AI, Mistral,
  Anthropic, Google Gemini — plus any OpenAI-compatible endpoint, each with its own wire format.
- Keys are typed by hand, stored one per provider under a separate Android Keystore alias, masked in
  the UI and never logged.
- *Upload advice*: the model receives the file name, size, MIME type and the repository limits (never
  the file) and proposes a strategy, part size, release tag and commit message. Every proposal is
  re-checked against the real limits before it reaches the form, and the corrections are shown.
- *File editing*: load a repository text file, say what should change, review the diff, then commit —
  the model never commits on its own, and binary files are refused rather than mangled.

**Interface**

- Compose UI with a "liquid glass" surface language, light/dark themes, RTL-aware layout.
- English, Arabic and Russian, with `localeConfig` so per-app language selection works on
  Android 13+.
- Live speed chart, per-file and per-part progress, transferred/remaining bytes, ETA, queue view,
  repository/release browser, log screen with error history.

## Upload strategies and GitHub limits

| Strategy | When it is used | GitHub limit | Notes |
| --- | --- | --- | --- |
| `REPO_COMMIT` | Small/medium files, or LFS disabled | 100 MiB per file (Git Data API) | Creates blob → tree → commit → ref update; verified by blob SHA |
| `RELEASE_ASSET` | Files that do not fit a repo, or an explicit release tag | 2 GiB per asset | Single asset, no chunking |
| `CHUNKED_RELEASE` | Files above the safe asset size, or a manual part size | 2 GiB per asset, parts kept at ≤ 1.94 GiB | Parts + `*.ultragit-manifest.json` |
| `LFS` | User prefers LFS and the object fits | 2 GB per object (github.com) | Uploads the object, then commits the pointer file |

The selector is in `core/StrategySelector.kt`. Each decision carries a `StrategyReason`
(`FITS_REPO_LIMIT`, `EXCEEDS_REPO_LIMIT`, `EXCEEDS_LFS_LIMIT`, `RELEASE_REQUESTED`, `USER_CHOSEN`, …)
which the UI renders as an explanation, so the choice is never a black box. Manual part sizes are
clamped to `8 MiB … (2 GiB − 64 MiB)`.

## Chunking, manifest and restore

A 12 GiB file split with 1 GiB parts produces:

```
archive.zip.part001   archive.zip.part002   ...   archive.zip.part012
archive.zip.ultragit-manifest.json
```

The manifest is self-describing and deliberately boring:

```json
{
  "format_version": 1,
  "tool": "ultra-git-uploader",
  "toolVersion": "1.0.1",
  "original_name": "archive.zip",
  "size": 12884901888,
  "sha256": "0f1c…",
  "part_size": 1073741824,
  "part_count": 12,
  "parts": [
    { "index": 0, "name": "archive.zip.part001", "size": 1073741824, "sha256": "9a3b…" },
    { "index": 11, "name": "archive.zip.part012", "size": 536870912,  "sha256": "77cd…" }
  ],
  "created_at": 1765000000000,
  "repository": "owner/repo",
  "tag": "ultragit-20261212-120000"
}
```

Restore inside the app downloads each asset (resuming with HTTP `Range` when the server honours it),
checks the part digest, concatenates into a temporary file, verifies the whole-file SHA-256 and only
then copies the bytes into the user-selected destination. The manifest is enough to restore the file
without the app:

```bash
# verifies every part, the total size and the final SHA-256, then writes the file
scripts/restore-parts.sh archive.zip.ultragit-manifest.json ./parts ./archive.zip

# or by hand
sha256sum -c <<'EOF'
9a3b…  archive.zip.part001
77cd…  archive.zip.part012
EOF
cat archive.zip.part0* > archive.zip
sha256sum archive.zip   # must equal the manifest's top-level sha256
```

### Resuming a restore

A restore that dies — network drop, process kill, phone reboot — does not start over. After every
appended part the app writes `cache/restore/<release-id>/journal.json` with the parts it has already
appended and how many bytes they hold, then deletes the part file (so the peak disk cost stays at one
copy). The next attempt:

1. truncates the assembled file to the journalled byte count, in case the process died mid-append;
2. re-hashes that prefix from disk — no re-download, but no false claim either: the full SHA-256 is
   recomputed from real bytes before anything reaches the destination;
3. downloads only the parts the journal has not recorded, appending and journalling as it goes;
4. verifies the whole digest, copies to the destination and deletes the work directory.

A failure only keeps the leftovers when something was actually appended; a missing manifest, a bad
digest or a full disk would fail identically on retry, so those are discarded. Cancelling discards
too. The release dialog shows a **Resume** button while a journal exists, and resumes straight to the
destination the user already picked. Journalled work is kept for a week, then cleaned up.

The cost of a resume is one read of the existing prefix (minutes for 50 GB), not a re-download
(hours).

### Restoring in the background

A 50 GB restore takes hours, so it does not run in the screen's coroutine. Tapping *Restore* starts
`RestoreService`, a `dataSync` foreground service with its own notification:

- live progress (phase, bytes, percentage) and a **Cancel** action, both in the notification and in
  the release dialog;
- the transfer keeps going when the app is backgrounded, the screen locks or the activity is
  recreated — progress is read from a process-wide `StateFlow`, so the dialog reattaches to a restore
  already in flight;
- one restore at a time: starting another cancels the first, and a stale `cache/restore/<id>` from a
  killed process is deleted before the next run;
- the result is reported as a second notification (restored and verified / failed / cancelled) and in
  the app log. Cancelling is reported as cancelled even when a blocking read keeps running for a few
  more seconds.

### Restore within a phone's free space

Restoring a 50 GB release needs the parts *and* the file they become. The app checks free space
before the first byte is downloaded: `size + largest part + 64 MiB`, and refuses with a message that
names both numbers instead of dying with `ENOSPC` halfway through. During reassembly each part file is
deleted as soon as it has been appended and hashed, so the peak cost stays near one copy of the file
rather than two.

## Resume semantics

GitHub's release-asset endpoint accepts one request per asset and **does not support resumable
single-request uploads**. UltraGit therefore resumes at part granularity and is explicit about it:

- A finished part is recorded as `VERIFIED` with its asset id and never re-sent.
- On restart, existing assets are matched by name, size and digest; a match is adopted instead of
  re-uploaded, so an interrupted 50 GB job continues from the first unfinished part.
- A part that dies mid-transfer is restarted from byte 0 of that part — never silently stitched,
  because a partially written asset cannot be trusted.
- Downloads do use `Range` and fall back to a full re-download when the server ignores it.
- Tasks interrupted by a process kill are re-queued at startup (`recoverInterrupted`), and
  WorkManager keeps the queue alive outside the UI.

## Architecture

```
app/src/main/java/dev/ultragit/uploader/
├── MainActivity.kt              Compose host + navigation
├── UltraGitApp.kt               Manual DI container (DB, vault, HTTP, engine)
├── core/                        Pure Kotlin, JVM-testable
│   ├── ChunkPlanner.kt          Part sizing, naming, offsets
│   ├── FileHasher.kt            Streaming SHA-256 / git blob SHA-1
│   ├── Manifest.kt              Manifest model + Reassembler
│   ├── Retry.kt                 Backoff, jitter, Retry-After, ThrottleException
│   ├── SpeedLimiter.kt          Token-bucket throttle shared by all transfers
│   └── StrategySelector.kt      Strategy + reason selection
├── net/                         OkHttp + kotlinx.serialization, no Android APIs
│   ├── GitHubApi.kt             REST: repos, releases, assets, blobs, trees, LFS
│   ├── RequestBodies.kt         Streaming octet-stream and streaming base64 JSON
│   └── GitHubModels.kt          Wire models
├── data/                        Room entities/DAOs, DataStore settings, encrypted vault
├── upload/                      UploadEngine, WorkManager worker, notifications, restore
└── ui/                          ViewModel, screens, glass components, texts
```

The engine is the only writer of task state; the UI observes Room/StateFlow. `core` and `net` have
no Android dependencies, which is why they can be exercised by plain JVM tests — including the live
GitHub test.

## User interface

Six destinations: **Dashboard** (hero transfer card, totals, quick actions, failures with retry),
**Uploads** (queue and part detail), **Files** (picker + strategy preview), **Repositories** (repos,
branches, releases, assets, restore), **Log** (levelled, filterable history) and **Settings** (theme,
language, part size, parallelism, speed cap, retries, verification, LFS preference, Wi-Fi only,
OAuth client id, Shizuku status, rate limit).

The shell is a glass header plus a floating pill navigation; every screen shares one heading, one
card, one empty state, one banner and one spacing scale (`ui/components/Shell.kt`,
`ui/theme/Dimens.kt`). Theme follows Material 3 with custom translucent surfaces, light and dark are
both supported, and the layout mirrors under RTL — technical values such as `0 B/s` are bidi-isolated
so they keep their reading order in Arabic.

**Edge-to-edge is a single policy, not per-screen guesswork.** `MainActivity` calls
`enableEdgeToEdge()`, the `Scaffold` is told `contentWindowInsets = 0`, the header owns the status bar
inset and the navigation pill owns the navigation bar inset; the `NavHost` then
`consumeWindowInsets()` them and adds only the horizontal safe area (landscape cutouts). Nothing draws
under a system bar, the keyboard is handled with `imePadding()` on the lists and inside dialogs, and
the status/navigation icons follow the in-app theme rather than the system one.

The layout is adaptive rather than fixed: the header drops its tagline and shortens the account pill
below 360dp or at a 200% font, the dashboard grid falls back to one column, the hero card stacks, the
navigation becomes icon-only (keeping its descriptions for screen readers) when six labels cannot
fit, chip groups wrap instead of scrolling off the edge, and content is capped at 720dp and centred on
tablets and in landscape. The reasoning for every change is written down in
[docs/ui-audit.md](docs/ui-audit.md).

### Design: one cream Material 3 theme

The whole interface is native Compose Material 3 — no WebView, no HTML, no image-based chrome — and
every colour comes from a single file, `ui/theme/Theme.kt`. A screen that needs a colour reads
`MaterialTheme.colorScheme` or `LocalSurfaces`; it never writes a hex value of its own.

| Role | Light (default) | Dark |
| --- | --- | --- |
| Page background | `#FFF8F3` cream | `#1A120C` cocoa |
| Card | `#FFFFFF` | `#231A13` |
| Second card fill | `#F6EBE1` | `#2C211A` |
| Primary (buttons, selected) | `#8B5220` brown | `#E2B183` |
| Text / secondary text | `#2B1A10` / `#6B5748` | `#F4E8DC` / `#CBB8A7` |
| Borders and dividers | `#E8D9CB` | `#4A3A2D` |
| Success / warning / error | `#4F7A4A` / `#B7791F` / `#B4453A` | warm equivalents |

- **Components come from one place.** `ui/components/Controls.kt` owns `PrimaryButton` (56dp brown
  pill), `SecondaryButton` (brown outline), `AppTextField` (white fill, hairline border, brown focus),
  `AppChip` (white → brown when selected), `AppSwitch` and `AppAlertDialog`; `AppCard` in
  `AppComponents.kt` is the 20dp card with a 1dp border instead of a heavy shadow. Screens call these
  and pass no styling of their own.
- **Theme choice** lives in Settings → Appearance: System, Light, Dark. The default is the light cream
  theme; the dark theme is the same warm palette with the lights off, not a blue-black inversion.
- **Motion** is short and respects the system switch: `LocalMotion` reads
  `Settings.Global.ANIMATOR_DURATION_SCALE`, and every animation — screen crossfades, the progress
  ring, the navigation pill — is built from `motionMillis()`, which returns `0` when animations are
  turned off.
- **System bars** are painted with the theme background (icons dark on cream, light on cocoa), so the
  status and navigation bars belong to the app rather than to the phone's theme.
- `CreamThemeTest` pins the palette hex values, the 20dp card radius, the warmth of the dark theme and
  the reduced-motion behaviour, so the theme cannot drift back one screen at a time.

### Screenshots

These are not mock-ups: `ScreenshotTest` renders the real Compose tree under Robolectric and writes
the PNGs. Regenerate them with `./gradlew :app:testDebugUnitTest -Pscreenshots=1 --tests
'*ScreenshotTest*'` (`ShareScreenshotTest` captures the share result the same way); the files land in `app/build/screenshots/`.

| Dashboard | Files | Uploads |
| --- | --- | --- |
| ![Dashboard](docs/screenshots/1-dashboard.png) | ![Files](docs/screenshots/2-files.png) | ![Uploads](docs/screenshots/3-uploads.png) |

| Repositories | Settings |
| --- | --- |
| ![Repositories](docs/screenshots/4-repositories.png) | ![Settings](docs/screenshots/5-settings.png) |

| Dashboard, Arabic (RTL) | 320dp phone |
| --- | --- |
| ![Arabic dashboard](docs/screenshots/6-arabic-dashboard.png) | ![Small screen](docs/screenshots/7-small-screen.png) |

| Landscape (720dp cap) | 200% font |
| --- | --- |
| ![Landscape](docs/screenshots/8-landscape.png) | ![Large font](docs/screenshots/gallery-font-200.png) |

| Assistant | Assistant, Arabic (RTL) |
| --- | --- |
| ![Assistant](docs/screenshots/14-ai.png) | ![Assistant in Arabic](docs/screenshots/15-ai-arabic.png) |

| Assistant at 320dp | Assistant at 200% text |
| --- | --- |
| ![Assistant on a small screen](docs/screenshots/17-ai-small.png) | ![Assistant at double text size](docs/screenshots/18-ai-large-text.png) |

| A commit GitHub refused, at 320dp | The kept rewrite after the reload | The same card, Arabic, 200% text |
| --- | --- | --- |
| ![Conflict under the commit button](docs/screenshots/19-editor-conflict-320.png) | ![The rewrite survives the reload](docs/screenshots/20-editor-pending-320.png) | ![Pending rewrite in Arabic at 200%](docs/screenshots/21-editor-pending-ar-200.png) |

| A file shared in from another app |
| --- |
| ![A shared zip already selected on the Files screen](docs/screenshots/22-shared-file.png) |

| Repository files | At 320dp | Arabic (RTL) |
| --- | --- | --- |
| ![The repository browser](docs/screenshots/23-repo-files.png) | ![The browser at 320dp](docs/screenshots/24-repo-files-320.png) | ![The browser in Arabic](docs/screenshots/25-repo-files-arabic.png) |

| Branch picker and a deep path, 320dp |
| --- |
| ![A long branch name with the dropdown, and the path on its own line](docs/screenshots/26-repo-files-branch-chip.png) |

| Deleting a folder: the count is in the question | Moving a file: the current path is the starting point |
| --- | --- |
| ![The folder deletion confirmation naming the folder and the number of files](docs/screenshots/27-delete-folder-confirm.png) | ![The move dialog, prefilled with the file's current path](docs/screenshots/28-move-dialog.png) |

| Picking several rows | Sending them to one folder |
| --- | --- |
| ![Two rows ticked, with one move action for both](docs/screenshots/29-repo-files-selected.png) | ![The move-to-folder dialog naming the number of items](docs/screenshots/30-move-batch-dialog.png) |

| Deleting a batch: the count is checked first | The same bar on a 320dp phone |
| --- | --- |
| ![The batch delete confirmation naming the number of files and the branch](docs/screenshots/31-delete-selection-confirm.png) | ![The selection bar at the 320dp floor, both actions fully visible](docs/screenshots/32-repo-files-selected-320.png) |

| Dark theme, chosen in Settings → Appearance |
| --- |
| ![Dark dashboard](docs/screenshots/9-dark-dashboard.png) |

| Signing in: one tap, and the permissions are named first | A token GitHub reports as read-only |
| --- | --- |
| ![The sign-in sheet listing the repo and workflow scopes, with the one-time client id field](docs/screenshots/33-sign-in.png) | ![The same sheet with repo marked Not granted](docs/screenshots/34-sign-in-missing-repo.png) |

| The same sheet in the dark theme | In Arabic, right to left |
| --- | --- |
| ![Dark sign-in sheet](docs/screenshots/35-sign-in-dark.png) | ![The sign-in sheet in Arabic](docs/screenshots/36-sign-in-arabic.png) |

| The code sheet while GitHub waits for the approval | The same sheet in Arabic |
| --- | --- |
| ![The device code sheet: the code, the link, Copy code and Open browser, and a waiting spinner](docs/screenshots/39-device-code.png) | ![The device code sheet in Arabic](docs/screenshots/40-device-code-arabic.png) |

| Account card: fingerprint and granted permissions | An App token, whose scopes GitHub does not report |
| --- | --- |
| ![The account card showing ghp_…aaaa · classic with both scopes Granted](docs/screenshots/37-account-card.png) | ![The account card for a ghu_ token, scopes unknown rather than denied](docs/screenshots/38-account-card-app-token.png) |

## Security and privacy

- The token is stored as an AES-256/GCM blob in a private preferences file, under a key generated
  inside the Android Keystore (hardware-backed where available) and never exported; a failed
  encryption stores nothing and says so. Tokens never reach logs, the database or crash messages, and
  the account card shows a fingerprint (`ghp_…a1b2`), never the value.
- The OAuth device flow uses a public client id only: no client secret is embedded, stored or sent.
- The app talks **only** to `api.github.com` / `uploads.github.com` (or the GitHub Enterprise host
  you configure). There is no proxy, analytics or telemetry endpoint.
- Files are opened read-only; the original is never modified or deleted. Chunk files created during
  planning are deleted after success only if you enable that option.
- Downloads of private-repo assets use the authenticated asset API; the token is not attached to
  presigned CDN URLs.
- Destructive actions (delete task, delete release asset) require confirmation.
- Shizuku commands run only after the user grants the Shizuku permission; no root shell is used.
- AI keys are encrypted with a Keystore alias of their own (`ultragit_ai_key_v1`), separate from the
  GitHub token, and live in a separate preferences file. If the Keystore refuses to encrypt, the key
  is rejected instead of being stored in the clear. Advice sends metadata only; editing sends the one
  file you load. The assistant talks straight to the provider you choose — there is no proxy.

## Performance notes

- Constant memory: 64 KiB transfer buffers, streaming base64 for blob uploads, no `readBytes()` on
  user files anywhere in the upload path.
- Hashing is single-pass (SHA-256 + git SHA-1 in one read) and reports progress.
- The throttle is a shared token bucket, so the cap applies to the sum of parallel parts.
- Progress is emitted at most every 250 ms, persisted at most once per second and pushed to the
  notification at most every 1.5 s, so a long transfer does not hammer the database or the UI.
- Restores run in a `dataSync` foreground service, so the transfer survives the app leaving the screen,
  and resume from a journal if the process dies anyway.
- WorkManager constraints (`NetworkType.CONNECTED`, optional unmetered-only) avoid waking the radio
  for nothing.

## Download

Latest signed build: **[v3.1.2](https://github.com/write2mustaf-cpu/ultragit-uploader/releases/latest)** ·
also on **[Appteka](https://appteka.store/app/59er350831)** (same bytes, 13,487,014 of them, same SHA-256).

### Install and update through an F-Droid client

The project publishes its own signed repository, so F-Droid, Droid-ify and Neo Store can install and
update the app like any other:

```
https://raw.githubusercontent.com/write2mustaf-cpu/ultragit-uploader/fdroid/repo
```

Add it under **Settings → Repositories → +**. The index is signed with the repository key
`F2:FA:46:51:B3:5B:91:87:AF:43:CC:42:38:59:C4:C8:60:62:5C:B3:74:4B:89:34:FB:01:47:BC:FC:CB:DA:D3`;
the APKs inside are the same signed builds as the GitHub release. How the repository is built and
signed is in [`fdroid/README.md`](fdroid/README.md), and the ready-to-send kits for the remaining
stores are in [`store/SUBMISSION-KIT.md`](store/SUBMISSION-KIT.md).

| File | Purpose |
| --- | --- |
| `UltraGit-Uploader-3.1.2-release.apk` | signed, installable on Android 7+ |
| `UltraGit-Uploader-3.1.2-debug.apk` | debug-signed, for logcat |
| `ultragit-uploader-3.1.2-source.tar.gz` | source snapshot |
| `SHA256SUMS-3.1.2` | checksums for all of the above |

Verify before installing:

```bash
sha256sum -c SHA256SUMS-3.1.2 --ignore-missing
apksigner verify --print-certs UltraGit-Uploader-3.1.2-release.apk
```

## Build and install

Requirements:

- JDK 17
- Android SDK with platform 35 and build-tools 34+
- Gradle 8.11.1 (the wrapper is included; `./gradlew` downloads it)

```bash
git clone https://github.com/<you>/ultragit-uploader.git
cd ultragit-uploader

export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
echo "sdk.dir=$ANDROID_HOME" > local.properties

./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Release build (needs a keystore, see below):

```bash
./gradlew :app:assembleRelease
```

The debug build uses `applicationIdSuffix .debug`, so it can live next to the release build.

## Signing and `dist/` artifacts

```bash
bash scripts/generate-keystore.sh     # creates signing/ultragit-release.jks + keystore.properties
bash scripts/build-dist.sh            # tests, builds release+debug, verifies signatures, fills dist/
```

`scripts/build-dist.sh` produces:

```
dist/UltraGit-Uploader-1.0.14-release.apk   signed, installable
dist/UltraGit-Uploader-1.0.14-debug.apk     debug-signed
dist/SHA256SUMS                            checksums
```

The keystore and its password are git-ignored. Back them up — losing them means you cannot ship
updates for an already-installed app. For CI, provide `ULTRAGIT_STORE_PASSWORD` /
`ULTRAGIT_KEY_PASSWORD` and a base64-decoded keystore at `signing/ultragit-release.jks`.

## Signing in

The account pill and every "Connect GitHub" button run the same flow.

1. **One tap.** With an OAuth App client id in place, tapping the button asks GitHub for a device code,
   opens `https://github.com/login/device?user_code=…` with the code already filled in, and polls in
   the background. Approve once in the browser and the app closes the code sheet itself, stores the
   token under the Android Keystore and refreshes the repository list.
2. **One-time setup.** The device flow needs a *public* client id from a GitHub OAuth App with
   **Device Flow** enabled (`Settings → Developer settings → OAuth Apps`). There is no client secret:
   nothing secret ships in the APK or travels with the request. Put the id in
   `Settings → OAuth App client ID`, pass `-Pultragit.oauthClientId=Iv1.…` (or
   `ULTRAGIT_OAUTH_CLIENT_ID`) at build time, or paste it in the field the sign-in sheet shows when no
   id is configured yet.
3. **Personal access token** remains available from the same sheet for anyone who prefers it, with a
   link that opens GitHub's token page pre-filled with `repo,workflow`.

What the app asks for, and why:

| Scope | Required | Used for |
| --- | --- | --- |
| `repo` | yes | read and write files, releases and release assets in the repositories you pick |
| `workflow` | no | only if an uploaded file lands under `.github/workflows` |

The sign-in sheet lists both before you approve, and the account card afterwards shows the stored
credential's fingerprint (`ghp_…a1b2 · classic`) with each scope marked *Granted*, *Not granted* or
*unknown*. **unknown** is not a guess: GitHub sends an empty `x-oauth-scopes` header for fine-grained
PATs (`github_pat_`) and GitHub App tokens (`ghu_`, `ghs_`), whose permissions live inside the token,
so the app neither claims nor denies them and never blocks an upload on it. When GitHub *does* report
a token without `repo`, the account card offers **Grant the missing permission** and the upload
button refuses to start with an explanation instead of failing deep inside a transfer.

## Tests

```bash
# The claim this app exists for, measured: 5.5 GiB split into 88 parts, hashed, rebuilt, SHA-256
# verified, 18 MB peak heap against a 2 GB ceiling. 3m 19s on a laptop, needs ~17 GB of /tmp.
./gradlew :app:testDebugUnitTest -PULTRAGIT_LARGE_TESTS=1 -PULTRAGIT_LARGE_BYTES=5905580032 \
  --tests '*LargeFileStreamingTest*'
./gradlew :app:testDebugUnitTest          # 315 JVM tests; the live, large-file and screenshot
                                          # suites skip unless their switch is passed

# The switches are project properties, not environment variables: the test JVM is given exactly
# what the command line asked for, so a long-lived Gradle daemon cannot turn the live suite on by
# accident. GITHUB_TOKEN is the one exception — it stays in the environment so it never lands in a
# shell history or a process list.

# The live test is parameterised, so the same code path proves a file above GitHub's 100 MiB limit:
GITHUB_TOKEN=... ./gradlew :app:testDebugUnitTest -Plive=1 -Prepo=owner/repo \
  -PULTRAGIT_LIVE_BYTES=230686720 -PULTRAGIT_LIVE_PART=104857600 \
  --tests '*GitHubLiveTest*'
```

What was actually run against github.com, with timings and the list of things still unproven, is in
[`docs/live-verification.md`](docs/live-verification.md).

The AI tests run against a local `MockWebServer` and assert the three wire formats byte for byte —
the OpenAI-shaped body, the Anthropic headers and `system` field, and the Gemini path — plus the
advisor's constraint checks, which exist because a model's confident plan is not a valid plan. The
Keystore itself cannot run under Robolectric, so `AiVaultTest` injects a reversible stand-in cipher
and tests the storage rules (one key per provider, no plaintext on disk, no silent blank key); the
real cipher is exercised by the app on a device.

The first run downloads Robolectric's Android runtime jars, so it needs network access once.
`AppStartupTest` boots the real `Application` on the JVM and checks the Room schema, DataStore and
string resources. `MainActivityLaunchTest` launches the real activity, and `MainActivityUiTest`
renders the Compose tree and walks every tab — these catch entry-point regressions such as a
non-AppCompat theme, which crashes an `AppCompatActivity` in `onCreate`.

The live test is opt-in and creates (then deletes) a temporary release in a repository you control:

```bash
GITHUB_TOKEN=ghp_… ./gradlew :app:testDebugUnitTest \
  -Plive=1 -Prepo=owner/repo --tests '*GitHubLiveTest*'
```

It uploads a 12 MiB random payload as two assets (8 MiB + 4 MiB) plus a manifest, re-reads the
digests GitHub reports, downloads both parts through the API, reassembles them and asserts the
original SHA-256 and a byte-for-byte match. It works on private repositories, which is where the
authenticated download path matters.

`EngineLiveTest` drives the whole engine instead of the API client, so it covers queue, hashing,
commit and verification together:

```bash
GITHUB_TOKEN=... ./gradlew :app:testDebugUnitTest \
  -Plive=1 -Prepo=owner/repo --tests '*EngineLiveTest*'
```

It commits a 3 MiB file to a branch named `ultragit-live-<timestamp>`, asserts the task reached
`COMPLETED`, reads the bytes back through the raw Contents API and compares them with the file on
disk, then deletes the branch. A second case unpacks a ZIP into `ultragit-tree-<timestamp>` and reads
every entry back the same way. The default branch is never touched.

Manual large-file check (recommended before shipping a build):

```bash
adb push big.iso /sdcard/Download/big.iso
# upload through the app, then verify the release manifest:
sha256sum big.iso   # must equal the manifest's top-level sha256
```

## When an upload fails

GitHub uses one status code for several problems, so the app reads GitHub's own sentence and keeps
it next to the translated one. A failed task in the queue shows a code you can act on:

| What you see | What it means | What to do |
| --- | --- | --- |
| *Token is valid but has no access* + `Resource not accessible by personal access token` | The token may read the repository but not write to it (403) | Classic token: enable `repo`. Fine-grained: **Contents → Read and write**. The repository picker marks such repos as *read-only* before you start. |
| *Not found* + `Not Found` | 404 — the repository/tag is gone **or** the token may not write (GitHub hides that as 404 on asset uploads) | Check the name, then the permission above. |
| *GitHub rate limit reached* | A quota really was exhausted (403/429 with `x-ratelimit-remaining: 0`, or `Retry-After`) | The task retries by itself when the window resets. |
| *GitHub rejected the request* + `Validation Failed` | 422 — for example a tag that already points elsewhere, or a branch that does not exist | Read the sentence after the code; it names the field. |
| *Payload too large* | 413 — the part exceeded GitHub's limit for that destination | Lower the part size in Settings and retry. |
| *Lost access to this file* | The Storage Access Framework grant expired (reboot, reinstall, file moved) | Pick the file again; nothing was uploaded. |
| *Organization requires SSO* | The token is not authorized for the organization (403 + SAML) | Authorize the token for that organization on GitHub. |

Two tools make this concrete on a phone:

- **Settings → self-check** runs token → scopes → repository permission → release creation → a real
  64 KiB asset upload with digest verification → cleanup, and names the first step that fails.
- **Log → share errors** exports the failing calls (never the token) so a report can be reproduced.

## Known limits and non-goals

- GitHub itself is the limit: 100 MiB per file in a normal repository, 2 GiB per release asset,
  2 GB per LFS object on github.com. UltraGit respects these instead of inventing smaller ones.
- No server-side resumable upload exists for release assets; resume is part-level (see above).
- GitHub Enterprise Server limits and LFS quota differ per installation — configure the API host in
  Settings if you use GHES.
- The app does not unpack archives, rewrite them, or delete the original.
- R8/minification is disabled in the release build for now (keeps serialization and Room reflection
  safe); enabling it is tracked in the roadmap.

## Roadmap

- Instrumented UI tests (Compose) and a device farm run.
- Optional R8 configuration with serialization keep rules.
- Repository file browser actions (rename/delete) using the Git Data API.
- Resumable single-asset upload if GitHub ever exposes one.

## العربية

**UltraGit Uploader** تطبيق أندرويد مفتوح المصدر لرفع الملفات الكبيرة إلى GitHub من الهاتف دون فك
ضغطها أو تعديلها.

- رفع ZIP و7Z وRAR وTAR وAPK وXAPK وAPKS وAAB وISO والملفات الثنائية كما هي.
- تقسيم تلقائي أو يدوي إلى أجزاء، مع ملف `manifest` يحوي ترتيب الأجزاء وأحجامها وبصمات SHA-256،
  وإمكانية إعادة تجميع الملف الأصلي بايتًا ببايت داخل التطبيق.
- أربع طرق رفع: مستودع Git، أصول الإصدارات (Releases)، التقسيم إلى أجزاء، وGit LFS — مع عرض سبب
  الاختيار وإمكانية تغييره.
- استكمال حقيقي على مستوى الأجزاء بعد انقطاع الشبكة، وإعادة المحاولة التلقائية، وطوابير، وإيقاف
  واستئناف، وتحديد سرعة الرفع، وتحقق SHA-256 قبل وبعد الرفع.
- واجهة عربية كاملة (RTL) مع الإنجليزية والروسية، ووضع فاتح/داكن، وسجل أخطاء ولوحة إحصاءات.
- رسائل فشل دقيقة: يميّز التطبيق بين تجاوز الحصة (403 حصة) ونقص صلاحية الرمز (403 صلاحية)، ويعرض
  نص GitHub الأصلي بجانب الترجمة، ويوسم المستودعات التي لا يملك الرمز فيها صلاحية كتابة قبل بدء
  الرفع. وأداة «فحص ذاتي» في الإعدادات تسمّي أول خطوة فاشلة.
- مساعد ذكي متعدد المزوّدين بمفتاح تدخله بنفسك: OpenAI، OpenRouter، Groq، DeepSeek، Together AI،
  Mistral، Anthropic، Gemini، وأي خدمة متوافقة مع OpenAI. يقترح خطة الرفع (الطريقة، حجم الجزء،
  الوسم، رسالة الـ commit) من اسم الملف وحجمه وحدود GitHub فقط، ويعيد كتابة ملف نصي في المستودع
  بعد أن تراجع الفرق بنفسك. كل اقتراح يُفحص مقابل حدود GitHub الحقيقية قبل أن يصل إلى النموذج.
- الأمان: تخزين الرمز ومفاتيح الذكاء الاصطناعي مشفّرًا عبر Android Keystore (مفتاح مستقل لكل نوع)،
  عدم كتابة أي منها في السجلات، وعدم إرسال الملفات إلى أي خادم وسيط.
- APK موقّع جاهز في `dist/`، مع سكربتات بناء وتوقيع وتوثيق كامل.

## License

[MIT](LICENSE) © 2026 UltraGit Uploader contributors.

---

## حقوق الملكية / Copyright

© 2026 **مصطفى أبو محمد** — جميع الحقوق محفوظة. / All rights reserved.

المطور والمالك الأصلي: **مصطفى أبو محمد**. يُمنع انتحال هوية المطور الأصلي أو إزالة إشعارات
حقوق الملكية أو الادعاء بأن هذا المشروع من تطوير شخص آخر.
الاستخدام يخضع لشروط ملف الترخيص في هذا المستودع. التفاصيل الكاملة في
[COPYRIGHT.md](COPYRIGHT.md).
