# Live verification — real GitHub, real bytes

Everything below ran against `github.com` with a real token, not against a mock. The suites are
opt-in, clean up after themselves (branch and release deleted in `finally`), and compare bytes
instead of trusting the app's own bookkeeping.

```bash
export ULTRAGIT_LIVE_TESTS=1
export ULTRAGIT_TEST_REPO=<owner>/<repo>     # needs push access
export GITHUB_TOKEN=<token>
```

## 2026-12-17 — run against `write2mustaf-cpu/ultragit-uploader`

| Suite | What it proves | Result | Time |
| --- | --- | --- | --- |
| `GitHubLiveTest` | 220 MiB file split into 100 / 100 / 20 MiB parts, uploaded as release assets, downloaded again, each part SHA-256 checked, reassembled, whole-file SHA-256 checked, compared byte for byte; the manifest is then fetched back from GitHub and must decode, validate and carry the same part hashes | pass | 22.7 s / 37 s |
| `EngineLiveTest` (1) | 3 MiB + 17 B file through the real `UploadEngine` into a new branch; GitHub's own blob sha1 equals the local one; raw bytes read back identical | pass | 6.7 s |
| `EngineLiveTest` (2) | zip unpacked into a branch with every file intact | pass | 11.2 s |
| `RepoTreeLiveTest` | zip → tree → commit; binary and Arabic-text files byte-identical on the branch | pass | 6.0 s |

```bash
ULTRAGIT_LIVE_BYTES=230686720 ULTRAGIT_LIVE_PART=104857600 \
  gradle :app:testDebugUnitTest --tests '*net.GitHubLiveTest*'
```

After the runs the repository had one branch (`main`) and no `ultragit-live-*` release left, which
is what the cleanup paths are supposed to guarantee.

## Restart, not just retry

`ReleaseUploadEngineTest > a restart between attempts finishes the upload from the database alone`
uses a file-backed Room database, kills the engine and the scope, then opens a **new** engine over
the same file. The second attempt must adopt the parts that already landed (sent once, not twice),
re-send only the rejected one, and still reassemble byte for byte. Nothing in memory survives, so
the database is the only thing that can make it pass.

```bash
gradle :app:testDebugUnitTest --tests '*ReleaseUploadEngineTest*'
```

## Offline, but not smaller

`LargeFileStreamingTest` at **5.5 GiB**: 88 parts of 64 MiB, hashed, reassembled, SHA-256 verified,
18 MB peak heap against a 2 GB ceiling.

```bash
ULTRAGIT_LARGE_TESTS=1 ULTRAGIT_LARGE_BYTES=5905580032 \
  gradle :app:testDebugUnitTest --tests '*LargeFileStreamingTest*'
```

## What is still not proven

Being explicit is cheaper than a bug report later.

- **A physical Android device.** Every run here is the JVM/Robolectric harness with the real network
  stack. Storage Access Framework streaming, the foreground service, the notification, and Shizuku
  need a phone. `AppStartupTest` / `MainActivityUiTest` cover the entry points, not the device.
- **Resume across a process death on hardware.** The restart is now simulated properly (new engine,
  new database handle, file-backed store) and passes, but an actual `adb shell am force-stop`
  mid-upload on a phone has not been watched.
- **50 GB in one operation.** 5.5 GiB was measured offline and 220 MiB online. Beyond that the
  arithmetic is identical (the same `ChunkPlanner` and `Reassembler`), but the wall-clock and the
  API rate budget have not been watched end to end.
- **LFS.** `LfsLiveTest` is deliberately not in the table: an LFS object stays in repository storage
  after the branch is deleted, so running it spends the account's quota permanently. It compiles and
  is wired, but treat it as unverified until run against a throw-away repo with LFS enabled.
- **GitHub App tokens.** The token used here cannot create repositories (`Resource not accessible by
  integration`), so the live runs reused the project repository. A user token with `repo` scope can
  create repositories from the app itself; that path is covered by unit tests only.
