# Changelog

All notable changes to UltraGit Uploader. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[semantic versioning](https://semver.org/spec/v2.0.0.html).

## [3.1.2] — 2026-12-19

Two things the store screenshots made obvious, plus a brand mark that finally matches the app.

### Fixed
- **The transfer card drew the sparkline on top of its own text.** `HeroTransfer` put the ring, the
  speed and the sparkline in the same `BoxWithConstraints` as siblings, so the "no traffic yet" label
  landed across "0 B/s". They now share one `Column`.
- **The sign-in confirmation printed a format placeholder.** The `SIGNED_IN` event carried no login, so
  the snackbar rendered the raw `Connected as %1$s`. The event now carries the login and the text
  resolves the format argument, falling back to the connect prompt when it is empty.

### Changed
- **Launcher icon on brand.** The adaptive background gradient was still `#4C4DF5 → #A855F7` from 2.x
  while the app itself is cream and brown; it is now `#8B5220 → #C08A4E` and the mipmaps were
  regenerated from the same foreground.

## [3.1.1] — 2026-12-18

A hardening pass on the sign-in flow: the token store can no longer claim something it did not save,
and the whole one-tap flow is now proven end to end.

### Added
- **`SignInEndToEndUiTest`**: one tap on the account pill, a real `MockWebServer` playing GitHub, the
  real Compose tree and view model. It asserts the device code is requested once with
  `scope=repo,workflow`, the code appears on screen, a first `authorization_pending` is survived, the
  sheet closes itself, the chip shows the login and the report says `repo` and `workflow` are granted.
- **`CredentialVaultTest`** (5) over a real `SharedPreferences` file with AES-256/GCM, including a
  cipher that refuses and a corrupt payload.
- `TokenCrypto` / `KeystoreCrypto` (`data/TokenCrypto.kt`): the vault's encryption is now an interface
  with the Keystore implementation behind it, so the storage format is tested on a JVM and a
  hardware-backed implementation can replace it later.
- `DeviceCodeSheet`, the code sheet without its dialog window, plus screenshots `39-device-code` and
  `40-device-code-arabic`.
- `err_vault_unavailable` in English, Arabic and Russian.

### Fixed
- **A failed encryption no longer looks like a stored token.** `saveToken` used to set the in-memory
  token *before* encrypting, so a device whose KeyStore refuses (a corrupted keystore after a restore
  is the common case) reported `hasToken() = true` with nothing on disk: the app looked signed in and
  forgot the login on the next launch. It now encrypts first, throws `VaultUnavailableException`, and
  the UI says so in the user's language instead of failing silently.
- An explicit `http://` GitHub Enterprise address is honoured. It was silently upgraded to `https://`,
  which broke every call to a GHES behind a local proxy.
- The device-code sheet's body copy is start-aligned instead of centred, and the verification URL is
  now tappable.

### Tests
- **397 JVM tests, 0 failures** (49 skipped: live, large-file and screenshot suites are opt-in).

## [3.1.0] — 2026-12-18

Signing in is now one tap, and the app says exactly what it is asking GitHub for.

### Added
- **One-tap sign-in.** Tapping the account pill (or any "Connect GitHub" button) starts the OAuth
  device flow immediately when the one-time client ID is configured, opens GitHub with the code
  already filled in (`verification_uri_complete`), polls in the background and closes the code sheet
  by itself once the approval lands. Without a client ID the same button opens the sheet, which now
  contains the setup field and a link to create the OAuth App — no trip to Settings.
- **Permissions, before and after.** The sign-in sheet lists `repo` (required) and `workflow`
  (optional) with a plain-language explanation of each, and the account card shows the stored
  credential's fingerprint (`ghp_…a1b2 · classic`) plus the granted/missing state of every scope.
- **`Grant the missing permission`** on the account card: re-runs the flow with both scopes when
  GitHub reported a token that cannot write.
- **Scope preflight on upload.** A token GitHub described as read-only now fails at the start with a
  clear message instead of failing after a multi-gigabyte file has been hashed and the first part
  refused.
- `TokenInspector` / `TokenReport` (`core/TokenReport.kt`): token kind (classic, fine-grained, OAuth,
  App), a masked fingerprint, and per-scope state, all derived from the real `x-oauth-scopes` header.

### Changed
- The device flow asks for `repo,workflow` in a single approval instead of `repo` alone.
- Polling survives a dropped connection: up to four consecutive transport failures are retried with a
  growing interval instead of throwing the approval away.
- The sign-in sheet is capped at 620dp and scrolls, so the content never runs off a small screen.

### Fixed
- **An empty `x-oauth-scopes` header on a fine-grained or GitHub App token no longer reads as "no
  permissions".** GitHub sends an empty header for `github_pat_`, `ghu_` and `ghs_` tokens, whose
  permissions live in the token itself; the app now reports "unknown" and never blocks an upload on
  it. Verified live against the real API with a `ghu_` token: scopes unknown, repository
  `permissions.push` true.
- The account card printed `Connected as %1$s` instead of the login.

### Tests
- `TokenReportTest` (11), `DeviceFlowAuthTest` (7, MockWebServer: pending, slow_down, dropped
  connection, denied, expired, empty client id), `SignInDialogTest` (5, Compose), three new
  `AuthRepositoryTest` cases and `AuthLiveTest` against the live API. Suite: **384 tests, 0
  failures**.
- Screenshots: `33-sign-in`, `34-sign-in-missing-repo`, `35-sign-in-dark`, `36-sign-in-arabic`,
  `37-account-card`, `38-account-card-app-token`.

## [3.0.0] — 2026-12-18

The app is now a cream Material 3 interface. No behaviour, network call, limit or storage path changed:
this release is the whole UI, re-skinned from one theme file.

### Changed
- **Palette.** Cream background `#FFF8F3`, white cards, brown `#8B5220` primary, ink `#2B1A10`,
  secondary text `#6B5748`, beige `#E8D9CB` borders, and calm warm success/warning/error colours.
  Every value lives in `ui/theme/Theme.kt`; screens hold no hex colours (a stray `#94A3B8` in the
  status colours was the last one and is gone).
- **Native Material 3 only.** The translucent "glass" gradient surfaces, the aurora background and the
  floating pill navigation are gone. Cards are flat 20dp surfaces with a 1dp border (2dp shadow only
  where a surface floats), the bottom bar is a real `NavigationBar` with a brown pill indicator, and
  dialogs are white 24dp sheets.
- **Components centralised.** `PrimaryButton` (56dp brown pill), `SecondaryButton` (brown outline),
  `AppTextField` (white, hairline border, brown focus), `AppChip`, `AppSwitch`, `AppAlertDialog` and
  `AppCard` replace per-screen `Button`, `OutlinedTextField`, `FilterChip`, `Switch` and `AlertDialog`
  styling; 13 buttons, 14 text fields and 8 chip call sites now pass no colours at all.
- **Theme choice.** System / Light / Dark in Settings → Appearance, defaulting to the light cream
  theme. The dark theme is a warm cocoa palette, not a blue-black one.
- **Reduced motion.** `LocalMotion` reads the system animator scale; screen crossfades, the progress
  ring and the navigation indicator collapse to a single frame when animations are off.
- **System bars** take the theme background, and the app window background is the theme colour, so
  there is no white flash before the first frame.
- The home tab label is "Home" instead of "Dashboard": six labels have to fit on a 411dp phone.

### Verified
- `CreamThemeTest` (5) pins the palette hex values, the 20dp card radius, the warm dark theme and the
  reduced-motion path; `ContrastTest` still holds every accent pill and icon bubble at WCAG AA in both
  themes (the dark accent lift moved from 0.30 to 0.40 to clear 4.5:1).
- Full suite: 355 tests, 0 failures.
- Screenshots regenerated from the real Compose tree: dashboard, files, uploads, repositories,
  settings, Arabic RTL, 320dp, landscape, dark, the assistant, and every repository-file dialog.

## [2.7.0] — 2026-12-18

Selection mode could only move. Cleaning a repository still meant one commit per file.

### Added
- **Delete a mixed selection in one commit.** Files and folders are picked together, a folder stands
  for the blobs under it, and the confirmation names the real count — so "delete 2" can honestly say
  seven files. One tree write, one commit, the rows you did not pick are untouched.
- `DeletePlan` — the expansion rules (folder = its blobs, a row that is gone contributes nothing, a
  folder named `docs` never swallows `docs2/…`) — is a pure function with its own tests.

### Fixed
- The selection bar clipped "Move" into a single letter on a 320dp phone. The cancel label now steps
  aside below 360dp — the header's ✕ already cancels — so both actions stay whole.

### Verified
- `DeletePlanTest` (5), `RepoFilesDialogTest` (20, incl. the delete callback and the confirmation),
  `RepoFilesLiveTest` (6, ran against github.com: folder + loose file deleted in one commit, sibling
  survives, one parent).
- Screenshots: `31-delete-selection-confirm.png`, `32-repo-files-selected-320.png`.
- Full suite: 350 tests, 0 failures.

## [2.6.0] — 2026-12-18

Moving forty files used to mean forty commits — or forty taps in a file browser that could only
move one row at a time.

### Added
- **Pick several rows and move them into one folder in a single commit.** The tree write carries
  every re-pointed blob and every dropped path at once, so a batch costs the same five calls as a
  single move. Each entry keeps its own name, the destination is typed once (blank means the
  repository root), and the header of the dialog says how many items are going.
- Selection mode: a checkmark in the header turns rows into tick boxes; the folder chevron and the
  row menu step aside so a tap is unambiguous. Cancelling, or confirming a move, clears the picks.
- `MovePlan` — the rules behind the batch (name kept, blank folder = root, slashes trimmed, an entry
  already in the folder dropped, one destination never claimed twice) — is a pure function with its
  own tests.

### Fixed
- A deletion in a tree write now carries the mode it actually had. It used to be hard-coded to
  `100644`, which was invisible for plain files and wrong for an executable one.

### Verified
- `FolderDeleteApiTest` (12): the batch body re-points two blobs and nulls two paths in one write,
  leaves an unrelated file alone, and stops after two requests when a destination is taken.
- `MovePlanTest` (5): the five rules above.
- `RepoFilesLiveTest` (5, ran against github.com): three files moved in one commit, all three shas
  preserved, source folder empty, one parent.
- `RepoFilesDialogTest` (17): picking two rows offers one action for both, unpicking removes it,
  leaving selection mode clears it, and picking a folder does not navigate into it.
- Screenshots: `29-repo-files-selected.png`, `30-move-batch-dialog.png`.
- Full suite: 339 tests, 0 failures.

## [2.5.0] — 2026-12-18

A file in the wrong folder could only be fixed by deleting it and uploading it again — the whole
file, over mobile data, a second time.

### Added
- **Rename or move a file or a folder in one commit, uploading nothing.** The tree is rebuilt with
  the same blob shas at new paths, committed on the branch head and the ref moved with
  `force: false`. A 2 GB asset and a 2 KB one cost the same five calls; the executable bit is
  carried over; a folder takes its nested files with it. Refused before the branch is touched when
  the target is taken, when a folder would be moved inside itself, or when the source is gone.
- The move dialog starts at the path the entry already has, so renaming a file means editing one
  segment instead of retyping the whole path.

### Changed
- **One menu per row** (⋮) instead of a bare trash icon: it now holds "Rename or move…" and
  "Delete", and it leaves the file name more width at the 320dp floor.

### Fixed
- The folder-delete confirmation banner showed the raw code `FOLDER_DELETED:12` instead of a
  sentence — shipped in 2.4.2 and caught by rendering the string, not by reading the code. Both it
  and the new move banner are now worded in all three languages, and `TextsTest` fails if a code
  ever leaks into the banner again.

### Verified
- `FolderDeleteApiTest` (9): the move body re-points the blob, nulls the old path and carries the
  mode; a taken target stops after two requests; a move inside itself never reaches the network.
- `RepoFilesLiveTest` (4, ran against github.com): the moved file keeps its blob sha, the folder
  move keeps both nested shas, each move is exactly one commit.
- `RepoFilesDialogTest` (14): every row exposes both actions, and the file question names the file
  and the branch.
- `RepoRenameScreenshotTest`: the move dialog, captured. A Compose text field never lets
  Robolectric's idling settle, so the capture freezes the clock and advances it by hand.
- Full suite: 324 tests, 0 failures.

## [2.4.2] — 2026-12-18

A folder uploaded to the wrong branch could only be removed one file at a time, one commit each.

### Added
- **Delete a folder in a single commit.** The browser reads the folder's file count first and asks
  with it — "Delete all 12 files under “build/outputs/apk” in main? This is one commit and it cannot
  be undone." Then it rebuilds the tree without those blobs, commits on top of the branch head and
  moves the ref with `force: false`. Five API calls whether the folder holds 3 files or 3,000, all
  of them or none. A branch that moved while the confirmation was open fails loudly instead of
  overwriting the commits that landed.
- **A tree GitHub truncated is refused.** Above GitHub's recursive-tree limit the folder delete says
  so in the user's language instead of deleting a subset and calling it done.

### Fixed
- **The opt-in test switches are project properties now** (`-Plive=1 -Prepo=owner/repo
  -Pscreenshots=1`). They used to be read from the environment the Gradle daemon happened to start
  with, which once ran the whole live suite — against a real repository — during an ordinary test
  run. `GITHUB_TOKEN` stays in the environment on purpose so it never appears in a command line.
- Screenshot capture can now photograph a dialog: `captureDialog` draws the dialog's own window,
  which the activity's decor view never contains.

### Verified
- `FolderDeleteApiTest` (5): the recursive tree, the exact deletion body (`"sha":null`,
  `base_tree`, nothing else touched), the parent of the new commit, `force:false`, a missing branch
  stopping after one request, and an empty list never reaching the network.
- `RepoFilesDialogTest` (11): a folder row carries its own delete action, the question names the
  count, confirming reports exactly once.
- `RepoFilesLiveTest` (3, ran against github.com): a nested folder of three files disappears in one
  commit, the sibling keeps its blob sha, and the new head has a single parent.
- Full suite: 315 tests, 0 failures; 33 opt-in tests skip unless their switch is passed.

## [2.4.1] — 2026-12-17

2.4.0 could only open the repository's default branch. A file that lives on a feature branch was
invisible, which is exactly where a big upload lands when it is not ready for `main`.

### Added
- **Branch picker.** The branch name in the browser header is now the picker: it lists the
  repository's branches (up to GitHub's 100-per-page listing) and switches on tap. Switching always
  starts at the root — a path from one branch rarely exists on another — and the entries are cleared
  first so no row from the old branch can be deleted by mistake.
- **The path moved to its own line.** At 320dp the header could only show `feature/chunked-resume …`
  and the folder was cut off entirely; the path now sits under "Files", ellipsized, with "up one
  level" beside it.
- **One branch, no menu.** A repository with a single branch keeps the label as a label instead of
  opening a menu with one item.

### Verified
- `RepoFilesDialogTest` (8): the new cases drive the picker for real — the menu reports the branch
  that was picked, a single-branch repository opens nothing, and a deep path is visible in the header.
- `RepoFilesLiveTest` (2, opt-in, ran against github.com): the file committed to a throw-away feature
  branch is visible when listing that branch and absent from the default branch listing.
- New capture `26-repo-files-branch-chip.png`: a long branch name with the dropdown at 320dp, with a
  four-level path, rendered from the real composable.
- Full suite: 305 tests, 0 failures.

## [2.4.0] — 2026-12-17

The app could create and delete releases, but it could not see what was in a repository. A user who
uploaded a 900 MB file to the wrong branch had no way to remove it without a desktop browser.

### Added
- **A repository browser.** From the repository card, a folder icon opens the branch: folders first,
  then files with their real sizes, a breadcrumb of the path, and "up one level". Every directory is
  one Contents API call, so a folder with 5000 entries costs one request, not one per row.
- **Delete a file from the phone.** The row's delete button asks first and the confirmation names the
  exact file and branch ("Delete `build/app-release.apk` from `main`? This creates a commit on the
  branch."). The delete is a `DELETE /contents` commit carrying the blob sha from the listing, so a
  stale browser cannot remove different bytes — GitHub answers 409 and the error is shown instead.
  The row disappears only after GitHub accepted the commit.
- **Messages that were written and never shown.** `detailMessage` was set by release create/delete,
  asset delete and restore, and no screen read it — the confirmations existed only in memory. The
  repository card now renders them, and the four codes that borrowed button labels ("Create
  release" as a confirmation) have their own strings in English, Arabic and Russian.
- **The browser is drawn, not described**: three captures (411dp, 320dp, Arabic RTL) in the README,
  produced by rendering the real composable.

### Verified
- `RepoFilesApiTest` (6): a directory array and a single-file object on the same URL, path and branch
  encoding, a 404 as an empty folder, the exact DELETE body, and a 409 surfacing.
- `RepoFilesDialogTest` (5): the delete button asks before it acts, hands back the row *with its blob
  sha*, cancelling leaves the file alone, folders navigate, and an empty folder says so.
- `RepoFilesLiveTest` (opt-in): ran against github.com — commit a UTF-8 file to a throw-away branch,
  find it in the listing (size and sha checked), delete it, confirm it is gone, delete the branch.

## [2.3.0] — 2026-12-17

The app can now be reached from the share sheet. Until now the only way in was the file picker, which
meant a 20 GB archive had to be found again inside UltraGit after the user had already found it in
their file manager.

### Added
- **Share a file straight into the queue.** `ACTION_SEND` and `ACTION_SEND_MULTIPLE` are declared for
  `*/*`, so any file manager, archive app or browser download can hand a file over. Both
  `EXTRA_STREAM` and `ClipData` are read (senders are inconsistent, and a multi-share may carry only
  clip items), de-duplicated, and the app lands on the Files screen with the file already selected
  and planned.
- **The share grant cannot outlive the upload, so it is not trusted to.** When the sender allowed a
  persistable grant it is taken and the URI is used directly — no copy. Otherwise the bytes are
  streamed once into `files/shared/` (a buffer, never the whole file in RAM) and the task points at
  that copy, which survives a restart, a reboot and a cache wipe. A staged copy is deleted when its
  upload ends; a copy no unfinished task references and older than a day is swept at startup, which
  covers a process killed mid-copy.
- **The inbox sweeper is tested for what it keeps, not only what it deletes**: an orphan is removed,
  a copy an unfinished task still needs is kept, and a copy made seconds ago is kept so the sweeper
  cannot race the task row that is about to be written.
- **The share result is photographed**: `ShareScreenshotTest` launches the real activity with a real
  `ACTION_SEND` intent and captures the Files screen with the shared zip selected and the snackbar
  reporting it.

### Fixed
- **Navigating from an intent could crash on a cold start.** The route request was applied before
  the `NavHost` had attached its graph, and `NavController.navigate` throws in that state. The effect
  now waits for the observed back stack instead of guessing, which is also what makes a share
  arriving through `onNewIntent` land on the right screen.
- **"Could not stage the file in the app cache" was the wrong sentence** for a copy made into the
  app's own storage; the message now says storage, in all three languages.

## [2.2.4] — 2026-12-17

A refused commit no longer costs the user their rewrite, and two rows that only break on a small
screen are fixed — found by rendering the card, not by reading it.

### Fixed
- **The rewrite was thrown away by the fix.** v2.2.3 told the user "load it again, then rewrite",
  and loading again silently dropped the AI's edit: the work had to be paid for twice. The rewrite
  is now kept aside on a 409 and offered back after the reload as **Use my rewrite** / **Discard
  it**, so the retry commits the same bytes against the fresh sha.
- **The branch field was unusable on a 320dp screen.** The repository chip took its intrinsic width
  (a long `owner/name`), squeezing the branch field to a few pixels that rendered one letter per
  line. The chip now shares the row and ellipsizes.
- **"Discard" was squeezed into a one-character column** next to "Commit to the repository" at
  320dp. The pair wraps onto two lines when it does not fit.
- **A cancelled log write could hang the whole test suite.** `SelfTestTest` closed its in-memory
  database after `scope.cancel()`, which only marks a child cancelled; an insert already inside
  Room's lock keeps it, and `close()` then waits on that lock forever. Teardown now joins the
  cancelled scope first, so a run either passes or fails in seconds instead of stalling.
- **The conflict sentence promised the wrong thing.** It said "then rewrite"; it now says "then
  apply your rewrite", which is what the card actually offers.

### Added
- **The conflict card is now photographed, not described.** `EditorCardScreenshotTest` renders the
  real composable with a conflict state and a kept-rewrite state at 320dp, and in Arabic at 200%
  text; the three PNGs are in the README.
- **The recovery loop is tested end to end over HTTP**: load → rewrite → 409 → reload (new sha) →
  re-apply → commit accepted, with the test decoding the PUT body to prove it carries the exact
  rewrite and the *new* sha.

## [2.2.3] — 2026-12-17

Every failure in the assistant now names the thing that actually failed. Before, a stale file, a
missing path and a rejected token were all reported in the provider's vocabulary.

### Fixed
- **A refused commit blamed the model.** GitHub answers `409 Conflict` when the file changed since
  you loaded it, and the assistant said "the model name was not found". A 409 now reads "This file
  changed on GitHub since you loaded it. Load it again, then ask for the rewrite.", and GitHub's own
  message is shown underneath.
- **A file that is not on the branch blamed the model.** A 404 on load produced the same
  model-not-found text. It now says the file is not on that branch and names the two things to
  check: the path and the branch.
- **An empty path blamed the provider.** It now asks for a path, with an example.
- **A rejected token, a protected branch and a 500 all looked alike.** GitHub failures are their own
  category now, with the HTTP message attached, so "Bad credentials" no longer looks like a network
  drop.
- **The reason appeared where the user was not looking.** GitHub failures are rendered next to the
  Load and Commit buttons that caused them, not in the provider card at the top of a long screen.

### Added
- **The editor says how big the file is before you pay for the call.** The loaded line reads
  `1.42 MiB · ~3,120 tokens`, and past 32k tokens it warns that a small-context model will refuse —
  the app's own 200k-character limit is already 50k tokens, well past an 8k model.
- **A parity guard for the three locales.** A string that exists only in English now fails the build
  instead of silently appearing in English inside an Arabic screen, and a translation that changes
  `%1$s` into `%1$d` fails too.
- **An end-to-end test of the only path that writes to GitHub**: load a file over HTTP, rewrite it
  through a local model, commit it, and read the sentence the user gets when GitHub refuses.

### Changed
- Assistant UI tests wait for the answer to arrive instead of asserting the instant a button is
  tapped, which is what made them flake on a loaded machine.

## [2.2.2] — 2026-12-17

The assistant now proves itself through the real UI, and two layout faults that only a 200% font
scale would reveal are gone.

### Fixed
- **The assistant forgot everything when you left the tab.** Its view model was owned by the `ai`
  back stack entry, so walking to Files to copy a path — and coming back — dropped the loaded file,
  the diff and the advice. It is hoisted above the `NavHost` now and outlives the route.
- **Subtitles were cut to a fragment at 200% text.** A two-line cap turned the assistant's "your key
  stays encrypted on this phone" into "…repository file…". Subtitles are body copy and now wrap.
- **The custom-provider chip read "Custom" at 200% text.** The one-line label was clipped, hiding
  that the option is an OpenAI-compatible gateway. It wraps to two lines now.

### Added
- End-to-end UI tests against a real HTTP server: the Compose tree is tapped, the real client and
  parser run, and the test asserts what a user would see — the connection pill, the model menu
  (opened, picked, reflected in the field), a plan arriving from the endpoint, applying it, and the
  upload form carrying the commit message. A third test walks to another tab and back to pin the
  view-model scope.
- Screenshots at 320dp and at a 200% font scale, both generated from the real tree.

## [2.2.1] — 2026-12-17

Three ways the assistant could have hurt the user, found by writing the tests that were missing.

### Fixed
- **A malformed provider answer crashed the app.** A proxy that returns HTML, a truncated stream or a
  half-written JSON body made the parser throw a `JsonDecodingException` out of a coroutine — past
  the `AiException` handler, so nothing caught it and the process died. Parsing is now wrapped: any
  unreadable answer becomes `BAD_RESPONSE` with the underlying reason, for completions and for model
  lists alike.
- **A key that can no longer be decrypted looked present.** `hasKey` only checked that a blob
  existed, so a key encrypted under a Keystore entry lost to a restored backup showed "key saved" and
  then failed every call. It now decrypts to answer, and drops a blob that cannot be read.
- **A refusal could be committed as an edit.** Models sometimes answer an edit request with an
  apology or a truncated file; the diff card showed a huge deletion but nothing said so. A rewrite
  that removes most of a file now carries an explicit warning above the commit button.

### Added
- Choosing which selected file to advise on, instead of always the first one.
- An "AI advice" shortcut next to *Upload strategy* on the Files tab, so the assistant is reachable
  from where the file is chosen.
- Eight tests: unreachable host, blank base URL, truncated JSON, unreadable model list, a refusal
  diff, an ordinary diff, a short full rewrite, and a vault blob the cipher cannot read.

## [2.2.0] — 2026-12-17

An assistant, using a model and a key the user brings. It has exactly two jobs: decide how a file
should be uploaded, and rewrite a repository file from a plain-language instruction. It never runs on
its own — an advice fills the form only when applied, an edit is committed only when saved.

### Added
- **Multi-provider AI** (`ai/AiProvider.kt`): OpenAI, OpenRouter, Groq, DeepSeek, Together AI,
  Mistral, Anthropic, Google Gemini, and any OpenAI-compatible endpoint. Three wire formats are
  implemented separately — bearer + `choices[0].message`, `x-api-key` + `anthropic-version` +
  `system`, and `x-goog-api-key` + `models/{model}:generateContent` — so each provider gets its own
  body, headers and parser instead of one shape bent three ways.
- **Manual key entry** (`ai/AiVault.kt`): one key per provider, AES/GCM under an Android Keystore
  alias separate from the GitHub token, masked in the UI, never logged, and refused rather than
  stored in plaintext if the Keystore fails.
- **Upload advisor** (`ai/UploadAdvisor.kt`): the model sees the file name, size, MIME type and the
  repository limits — not the file — and proposes a strategy, part size, release tag and commit
  message. Every proposal is checked against the real limits: a commit for a 3 GiB file becomes a
  chunked release, an LFS suggestion beyond 2 GiB is refused, a 5 GiB part size is clamped, an
  invalid tag is cleaned, a 300-character message is cut to 200. Each correction is reported on the
  card, and the user can still override any field.
- **File editor** (`ai/EditAssistant.kt`): load a text file from a repository, describe the change,
  and the model returns the whole file. A trimmed prefix/suffix diff shows how many lines were
  touched before anything is committed; binary and oversized files are refused with their real size.
- **Assistant tab** with provider chips, key field, model list from the provider's own `/models`
  endpoint, connection test, advice card, and editor — in English, Arabic and Russian.
- A commit-message field on the upload form; applying an advice fills it.
- 51 tests: three wire formats, error mapping (401/404/429-quota/5xx/empty body), probing, the
  advisor's constraint checks, fence stripping, diff counts, and vault storage rules.

### Notes
- Advice sends only metadata; editing sends only the file the user loads. There is no proxy server.
- The key is used by the app process alone; nothing is written to the log or the upload queue.

## [2.1.2] — 2026-12-17

A task the system killed while uploading could stay stuck for good. `recoverInterrupted()` rewrote
the rows that were mid-flight, but nothing started the queue afterwards, and the worker only ever
looked for tasks that were already queued.

### Fixed
- The queue is kicked on every launch, right after recovery. A task left `QUEUED` by a process death
  (queued, paused on a metered network, or resumed a moment before the kill) now continues by itself.
- `UploadWorker` runs recovery before waiting. WorkManager can be the first thing to start in a fresh
  process, long before the UI is opened; without this the worker waited on a queue that would never
  move and the upload sat at `UPLOADING` until the app was opened by hand.
- Recovery now skips rows that a live job in this process owns, and rows touched in the last ten
  seconds. Without that guard, the worker calling recovery while an upload was running would have
  started a second copy of the same task.

### Added
- Tests for the three shapes a killed process leaves behind: a task re-queued from `UPLOADING`, a
  task left `QUEUED` that only the launch kick can start, and a live task that must be left alone.
- `GitHubLiveTest` fetches the manifest back from the release it just wrote and validates it.

## [2.1.1] — 2026-12-17

The Arabic screenshot showed the numbers facing the wrong way. In an RTL paragraph the bidi
algorithm reordered every technical string that was not isolated.

### Fixed

- **`1.05 GiB / 10.00 GiB` read as `GiB / 10.00 1.05`**, and `3.05 MiB/s` as `MiB/s 3.05`, on the
  upload card. The hero and the nav pill were already isolated through `ltrValue`; the card, the
  queue details, the releases list and the file list were not. All of them are now.
- **File and repository names starting with a digit jumped to the far end of the line**
  (`2026-summer-trip-raw-footage.zip` rendered as `summer-trip-raw-footage.zip -2026`). Names, tags,
  asset names, remote paths and hashes are isolated too.
- **The progress line was cut to `1.05 GiB / 10.00`** because the status pill and the size fought
  over half the row each. `Formatting.range` prints the shared unit once — `1.05 / 10.00 GiB` — and
  the pill, not the measurement, is the part that shrinks.

### Added

- `FormattingTest` — the module that formats every size, speed, ETA and percentage in the app had no
  tests. Ten of them now, including the isolate marks and the unit-collapsing rule.
- Measured, not asserted: `LargeFileStreamingTest` was run with a **5.5 GiB** payload — 88 parts of
  64 MiB, each hashed, reassembled, SHA-256 verified, **18 MB peak heap** against a 2 GB ceiling.
- Live runs against github.com, recorded in `docs/live-verification.md`: a 220 MiB file split into
  100/100/20 MiB release assets, downloaded back, verified part by part and byte for byte; a 3 MiB
  commit whose blob sha1 matches GitHub's; a zip unpacked into a branch with every file intact.
- The manifest is now fetched back from the real release and must decode, validate and carry the
  same part hashes — restoring starts from that file, so it is no longer taken on trust.
- `ReleaseUploadEngineTest` gained a restart test: a file-backed database, the engine and its scope
  killed, a new engine opened over the same file, and the upload still completes by adopting the
  parts that already landed.

## [2.1.0] — 2026-12-17

Three defects that only a rendered card could show: a 34dp pause button next to a 34dp cancel
button, a cancel that asked nothing, and a status pill that ate the file name.

### Fixed

- **Every action on an upload card was a 34dp target** (pause, cancel, resume, retry, delete), and the
  release-asset delete was 30dp. They are 48dp now; the icons stay small. Pause and cancel sit side by
  side, so a mis-tap on cancel used to discard the manifest of a 50 GB upload.
- **Cancelling an upload asked nothing.** With bytes already on GitHub, cancel and remove now open a
  confirmation naming the file, the part count and what is lost. A task with nothing uploaded, or
  without a manifest, still acts immediately — no dialog for a no-op.
- **`StatusPill` wrapped into a vertical column of letters** when its label was long, squeezing the
  file name out of the row entirely. Pills are single-line with ellipsis, and the row gives width to
  the name: `Split into parts + release ass…` next to `2026-summer-trip-raw-footage…`.

### Added

- `TouchTargetTest` — renders the upload card in three states and fails if any clickable node
  measures under 48dp. Verified to fail on the 34dp code.
- The gallery now renders a live upload card (12/114 parts, part grid, ETA) and the worst-case plan
  row, in light, dark, Arabic and 200% font.

## [2.0.9] — 2026-12-16

Contrast is now computed instead of eyeballed. The status pills painted an accent colour as text on a
14% wash of itself, which is 1.5–2.5:1 on a light card — far under the 4.5:1 AA floor for 10.5sp text.

### Fixed

- **Every status pill and icon bubble was unreadable in the light theme**: `AUTO`, `WARN`, `ERROR`,
  `LFS`, `CHUNKED` and the dashboard icons sat at 1.51–2.55:1. `tintOnSurface()` mixes the accent 55%
  toward the ink colour on light, and lifts it 12% toward white on dark (indigo was 4.47:1 there).
- `IconBubble` applies the same tint, so the stat icons match.

### Added

- `ContrastTest` — composites the real glass tokens over the real backgrounds and applies WCAG 2.1 to
  body text, `onSurfaceVariant`, `error`, button labels, every accent pill and every icon bubble, in
  both themes. The test calls `tintFor()`, the same function the UI uses, so it cannot drift.
- `Accents`, `schemeFor()`, `glassTokensFor()` exposed internally for that test.

## [2.0.8] — 2026-12-16

A second pass over the rendered screens, not the source: dark theme, landscape, and the empty states
of three screens. Rendering them exposed five defects that reading the code did not.

### Fixed

- **Dark theme was unreadable.** Every number on the dashboard ("0 B/s", "0%", the stat values) and the
  account chip rendered near-black on a dark card. The app draws glass with a modifier instead of a
  Material `Surface`, so `LocalContentColor` kept Compose's default black; `UltraGitTheme` now provides
  `colorScheme.onSurface`, and a dark-theme screenshot is part of the capture set.
- **The 720dp content cap never applied.** `Modifier.fillMaxSize().widthIn(max = 720.dp)` sets an exact
  width and then cannot shrink it, so tablets and landscape still stretched edge to edge. The cap now
  comes first, and `ShellInsetsTest` asserts the header and the pill stay ≤ 720dp at 1000dp wide.
- **The last item of every list could not clear the floating pill** (`Layout.screenBottom` was 24dp,
  now 96dp).
- **An empty queue explained itself with the marketing tagline** and offered no way to start one: it
  now says what will appear there and has a "Pick files" button.
- **Repositories' search and refresh did nothing while signed out**; both are disabled until the account
  is connected, and the empty title says "GitHub is not connected" instead of "No repositories found".

### Added

- `9-dark-dashboard.png` in the screenshot set, and a width-cap regression test.
- `queue_empty_hint` and `not_connected_title` in EN/AR/RU.

## [2.0.7] — 2026-12-16

The interface was patched screen by screen, so it drifted: text sat under the status bar, the
navigation sat under the gesture bar, the keyboard covered the destination fields, and the dashboard
repeated its own header three times. This release rebuilds the shell instead of adjusting it, and the
reason for every change is recorded in `docs/ui-audit.md`.

### Fixed

- **Nothing draws under a system bar.** `enableEdgeToEdge()` is now the only window policy; the header
  pays the status bar inset, the navigation pill pays the navigation bar inset, `Scaffold` adds
  nothing (`contentWindowInsets = 0`) and the `NavHost` consumes those insets and adds the horizontal
  safe area for landscape cutouts.
- **The keyboard no longer hides what you are typing into.** `imePadding()` on the Files, Repos and
  Settings lists, and inside every custom dialog, which also scrolls when it is taller than the space
  left above the keyboard.
- **The dashboard stops repeating itself.** One header (logo, name, tagline, account) instead of the
  app bar plus a screen heading plus a hero subtitle; four stat tiles with a fixed height so the
  numbers line up; the GitHub API budget is a titled meter with a bar and its refill time instead of a
  bare `4962 / 5000`; the 64dp of dead space at the end of the list is gone.
- **Chips wrap instead of running off the edge** (settings part size, speed limit, retries, wait,
  theme, language, upload strategy, queue filters) — the last option used to be unreachable, which is
  worst in RTL.
- **Repositories offers a real sign-in button** when signed out; "Connect GitHub" used to be dead text.
- Files no longer says "No files selected" twice, and the account pill is a 48dp target.
- Arrows and file icons are `AutoMirrored`, so they flip with the language.

### Added

- `ui/theme/Dimens.kt`: one spacing, radius and size scale, plus a 720dp content cap for tablets and
  landscape (content is centred instead of stretched).
- Adaptive rules: header tagline and pill label shrink below 360dp or at a 200% font, the dashboard
  grid becomes one column, the hero card stacks, and the navigation drops its labels (but keeps its
  content descriptions) when five labels cannot fit or the screen is short.
- `ShellInsetsTest`, `ShellTest` cases for the header/account/labels/meter/tile heights,
  `UiGalleryTest` (411dp, 320dp, 320dp at a 200% font, Arabic) and two extra `ScreenshotTest`
  destinations (320dp, landscape). 166 JVM tests, 0 failures.
- `docs/ui-audit.md`: the per-screen audit — symptom, cause, and the acceptance measurements.

### Removed

- `ui/AppBottomBar.kt`, which no screen had used since the floating navigation replaced it.

## [2.0.6] — 2026-12-15

A phone that lost Wi-Fi for thirty seconds failed the upload. Five retries with a short backoff cover
about twenty seconds, which is not what "resume after a disconnection" means.

### Fixed

- **A dropped connection is waited for, not failed.** When the failure is a socket error, a timeout
  or a DNS failure, the engine marks the task as waiting, holds the queue and runs the same task again
  once the network is back — parts that already arrived are skipped, so nothing is re-uploaded. The
  wait is bounded by a new setting (5, 10, 30 or 60 minutes; 0 keeps the old fail-fast behaviour).
- Answers from GitHub (403, 404, 422, checksum mismatch) are never treated as a connection problem, so
  a real rejection still surfaces immediately instead of hiding behind a ten-minute wait.

### Added

- `NetworkGate` (classification) and `NetworkRetryTest` (a timed-out socket, then a completed upload).
- The queue shows "Connection lost — waiting for the network" on the task instead of looking stuck.

## [2.0.5] — 2026-12-15

A path typed as `/dist//` or `dist/` used to reach the tree API verbatim, which rejects it, and
`dist` alone turned the archive into a file named `dist` with no extension.

### Fixed

- **Repository paths are normalised** (`RemotePath`): whitespace, leading and duplicate slashes and
  `.`/`..` segments are removed, and a trailing slash means "put the file in this folder". The same
  rules pick the folder that receives an unpacked archive.

### Added

- `EngineLiveTest` now also unpacks a ZIP through the real engine against github.com and reads every
  entry back byte for byte.

## [2.0.4] — 2026-12-15

Picking "Repository" by hand for a 3 GB file used to stream all 3 GB into an endpoint that rejects
anything above 100 MiB, then fail. A manual choice now still has to fit the transport.

### Fixed

- **A manual repository choice is checked against the transport.** Above 100 MiB the plan becomes a
  release plan and says why (`EXCEEDS_REPO_LIMIT`), so the data is never spent on a guaranteed
  rejection. The unpacked-tree strategy gets the same guard.

### Added

- `EngineLiveTest` — the real `UploadEngine` against github.com: 3 MB through `REPO_COMMIT` into a
  throw-away branch, task `COMPLETED`, same blob sha, raw Contents API returns identical bytes, the
  branch is deleted afterwards.

## [2.0.3] — 2026-12-15

A repository created a minute ago has no commits, and GitHub answers `409 Git Repository is empty`
to every ref read and refuses tags. Uploading there used to fail with "Branch main does not exist",
which the app reported as a network error. It now works.

### Fixed

- **Uploading into an empty repository.** `getRef` treats `409` as "no ref yet", and both the single
  file and the unpacked-tree strategies create a parentless first commit and the branch from it.
- **Releases and LFS in an empty repository** create a one-line `README.md` commit on the default
  branch first, because GitHub cannot tag a repository without commits.
- The branch-tip and blob verification failures are localised and name the likely cause (a branch
  protection rule rejecting direct pushes) instead of surfacing as a network error.

## [2.0.2] — 2026-12-15

The app now says the token cannot write before a single byte is hashed, instead of after a failed upload.

### Added

- **Dashboard warning for a token without a write scope.** `x-oauth-scopes` is captured at sign-in and
  on every refresh, and `core/Tokens.canWrite` decides: `repo`, `public_repo` or any `write:*` scope
  means write access, an empty header means a classic token with no scopes (warning), and a missing
  header means a fine-grained token, where only the API can answer (no warning).
- `AuthState.scopes` carries that value; `TokensTest` covers classic, fine-grained and empty headers.

### Changed

- **The read-only messages name the fix**, in all three languages: enable `repo` on a classic token,
  or `Contents: Read and write` on a fine-grained one.

## [2.0.1] — 2026-12-15

A failed upload now says what GitHub actually refused, in the user's language, instead of a guess.

### Fixed

- **403 was always reported as a rate limit.** GitHub answers 403 both for an exhausted quota and
  for a token that may not touch the repository, so a read-only token produced "rate limit reached"
  and the real fix was never shown. `net/ErrorReport.kt` now separates the two by reading GitHub's
  message: quota → rate limit, permission → token scope, SAML → SSO, with the API's own sentence
  kept next to the translated one.
- **404 during an asset upload was a dead end.** GitHub returns 404, not 403, when the token cannot
  write, so "not found" now names both possibilities and the permission to enable.
- **Localized engine failures were re-labelled as network errors.** `LocalizedException` marks text
  that is already worded for the user, so "your token cannot push" no longer appears as
  "Network error: your token cannot push".
- **Exhausted retries hid their cause.** The last error of a retry run is now diagnosed instead of
  showing the wrapper message.
- **Revoked document grants** (after a reboot or a reinstall) are reported as a lost file grant with
  the instruction to pick the file again, not as a network failure.

### Added

- **Read-only repositories are visible before you start.** The repository picker marks them, the
  files screen shows a banner explaining the two token fixes, and `Start upload` refuses immediately
  instead of hashing a multi-gigabyte file first.
- **Self-check reports the token's scopes** and words each failed step through the same translator.
- 18 new tests: `ErrorReportTest` (status/message/scope matrix, retry causes, encode round trip) and
  `TextsTest` (English and Arabic wording, unknown codes, `CODE|detail` splitting).

## [2.0.0] — 2026-12-15

The interface was rebuilt around the questions a transfer tool has to answer: what is running, how
fast, how much is left, and what can I start next. The engine, the storage layer and the security
model are unchanged; every pixel and every string in the shell is new.

### Added

- **New shell.** A glass wordmark bar (connection chip + settings), and a floating pill navigation
  with an animated selection, active-upload badge, and RTL mirroring. The old full-width bar is gone.
- **`ui/components/Shell.kt`.** `AppTopBar`, `FloatingNav`, `ScreenHeading`, `ProgressRing`,
  `HeroTransfer`, `ActionTile`, `Banner` and `EmptyBlock` — the vocabulary the screens now share, so
  headings, empty states and warnings look the same everywhere.
- **Dashboard.** A single hero card (ring, live speed, transferred/total, ETA, speed chart), four
  stat tiles, four quick actions, a rate-limit banner, recent failures with one-tap retry, and the
  active queue inline.
- **Arabic screenshot test.** `ScreenshotTest` now renders the dashboard in `ar-rSA-ldrtl` so RTL is
  verified, not assumed.
- **`ShellTest`.** Asserts navigation reachability, the hero's numbers, and that an idle card does
  not reserve space for a chart.

### Changed

- All five destinations use `ScreenHeading`; duplicated titles between the top bar and the page are
  gone, and list bottom padding now comes from the scaffold instead of a hard-coded 110 dp.
- `SpeedSparkline` says "No traffic yet" instead of drawing a flat line that reads like a stalled
  progress bar.
- Empty states are shorter (18 dp vertical padding) so an empty queue fits without scrolling.

### Fixed

- **Numbers were reordered in Arabic.** "0 B/s" rendered as "B/s 0" and "0 B / 0 B" as "B / 0 B 0"
  because the bidi algorithm treated the Latin unit as part of the sentence. `Formatting.ltr`
  isolates technical values (U+2066…U+2069) in the hero, stat tiles and progress ring.

## [1.0.21] — 2026-12-15

A partial restore could be wiped by the system's cache cleaner, and a full disk produced a message
without numbers.

### Fixed

- **Restore work moved from `cacheDir` to `filesDir`.** The journal, the assembled output and the
  downloaded parts are exactly what Android is allowed to delete under storage pressure, so a 40 GB
  restore at 90% could vanish and force a full re-download. `core/RestorePaths.kt` owns the location;
  work left in the cache by earlier versions is renamed into place on first launch
  (`migrateLegacy`), so an upgrade keeps whatever was resumable.
- **A full disk now says how full.** Staging a provider file that only streams (a browser download,
  a chat attachment) failed with "not enough space" and nothing else. The message now carries the
  size needed and the size free, localized in all three languages.

### Tests

- `RestorePathsTest`: work lives under `filesDir` and never under `cacheDir`, a legacy cache journal
  is carried over intact, and running the migration twice changes nothing (116 JVM tests).

## [1.0.20] — 2026-12-15

`401 Bad credentials` was a dead end: the app stored the rejected token and kept retrying it.

### Fixed

- **A rejected token is no longer saved.** `AuthRepository.signInWithToken` wrote the token to the
  vault *before* calling GitHub, so a typo, an expired token or a revoked one was persisted and every
  later request repeated the same 401 — and the app still claimed to be signed in. The token is now
  verified against `GET /user` first and stored only if GitHub accepts it.
- **`refresh()` drops a dead token.** On 401 it clears the token and the cached login and returns to
  the signed-out state with an actionable message, instead of showing a session that cannot work.
- **Stray whitespace is stripped.** Tokens pasted from a browser or a chat app arrive with spaces and
  newlines; `core/Tokens.kt` removes all whitespace before use (`ghp_ab\nc123` used to be sent
  verbatim).
- **Upload failures say what happened.** A 401 during an upload was stored and shown as
  `HTTP 401: Bad credentials`; it now maps to the localized "GitHub rejected the token" text, and a
  403 that is not a rate limit maps to a new message naming the missing permission
  (`Contents: Read and write`, or `repo`).

### Added

- The sign-in dialog has a **Create a token** button that opens GitHub's token page with the `repo`
  scope preselected, and warns when the pasted value does not look like a token
  (`ghp_…`, `github_pat_…`, or a 40-character enterprise token).
- `TokensTest` and `AuthRepositoryTest` (MockWebServer + a fake `TokenStore`): a 401 stores nothing,
  a working token is stored trimmed, and `refresh()` erases a token GitHub rejects (113 JVM tests).

## [1.0.19] — 2026-12-15

Selecting a file and scrolling the file list crashed the app. Found from a user's shared crash report
(Android 13, Infinix X6528B).

### Fixed

- **Duplicate LazyColumn key.** The file list showed each selection twice in the same list — once as a
  file row and once as its upload plan — and both rows were keyed by the bare URI
  (`items(files, key = { it.uri })` and `items(plans, key = { it.file.uri })`). Compose keeps one key
  namespace per list, so the second row threw
  `IllegalArgumentException: Key "content://…/د.zip" was already used` as soon as both were composed,
  which happens while scrolling. Each section now namespaces its keys (`file:` / `plan:`), and
  repository and release rows got the same treatment (`repo:` / `release:`) since their ids are both
  `Long`.

### Tests

- `ItemKeysTest` pins the invariant: a file's row key never equals its plan key, a repository id never
  equals a release id, and every row of a selection is unique across both sections (107 JVM tests).

## [1.0.18] — 2026-12-15

Uploads could fail to start on Android 11 and older, and a crash left the user with nothing to send.

### Fixed

- **`UploadWorker.getForegroundInfo()`** was never overridden. WorkManager runs expedited work inside
  a foreground service on API ≤ 30 and asks the worker for its notification; the base implementation
  throws `IllegalStateException: Not implemented`, so on Android 7–11 the queue could fail before the
  first byte moved. It now returns the same progress notification the worker posts itself.
- **Queue inserts left the main thread.** `UploadEngine.enqueue` wrote the task and part rows straight
  from `viewModelScope`; the writes now happen on `Dispatchers.IO`, so a slow disk cannot stall or
  trip the UI thread while a 50 GB file is queued.

### Added

- **Crash banner on Home.** When the last run ended in a fatal error, the home screen shows the top of
  the stack trace with *Share* and *Dismiss*. "The app closes by itself" becomes one tap away from a
  report that includes the version, Android release, device model and thread — the same file the log
  screen already showed, now impossible to miss.
- `UploadWorkerTest` builds the real worker through `work-testing` and asserts the foreground
  notification exists and uses the upload channel (104 JVM tests).

## [1.0.17] — 2026-12-15

A restore that dies now picks up where it stopped instead of starting a 50 GB download again.

### Added

- **Resumable restores.** After every appended part the app writes a journal
  (`cache/restore/<id>/journal.json`) recording which parts are in the assembled file and how many
  bytes they hold. A new attempt truncates the file to the journalled size, re-hashes that prefix from
  disk, downloads only the missing parts and verifies the whole SHA-256 before writing to the
  destination. Parts are still appended and deleted as they arrive, so the peak disk cost stays at one
  copy of the file.
- **Resume** button in the release dialog whenever a journal exists; it continues to the destination
  the user already chose, without a second file picker (`RestoreService.ACTION_RESUME`).
- An interrupted transfer now reports *paused* (and says where to resume it) instead of *failed*, and
  the app log records the byte offset it stopped at.
- Journalled work survives for a week; anything older, or without a journal, is cleaned up.

### Changed

- The restore service streams parts straight into one growing file instead of downloading everything
  first and reassembling afterwards — the same disk cost as 1.0.15, but restartable at any part.
- A failure keeps partial work only when something was appended; a missing manifest, a digest
  mismatch or a full disk is discarded, because a retry would fail the same way.
- `ReleaseRestoreService` takes a `RestoreRunner.Request` and no longer deletes its work directory on
  failure (the service decides).

### Tests

- `RestoreRunnerTest` grew two cases: a transfer that breaks on part 2 must resume without fetching
  part 1 again (counted at the fake API) and still produce the original bytes; an assembled file that
  grew past the journal must be truncated, not stitched. 103 JVM tests.

## [1.0.16] — 2026-12-15

A restore now survives the app leaving the screen, and the test suite drives the real service.

### Added

- **`RestoreService`**: restores run in a `dataSync` foreground service instead of the screen's
  coroutine, with a progress notification (phase, bytes, percentage), a **Cancel** action and a
  separate result notification for restored / failed / cancelled. Progress lives in a process-wide
  `StateFlow`, so rotating the phone or reopening the app reattaches to a restore already in flight.
- **Cancel** button in the release dialog while a restore is running.
- **`RestoreRunner`**: the restore path without the service plumbing, so tests can drive it directly.
- Tests: `RestoreRunnerTest` (a fake asset API serves a two-part release; the output must be
  byte-identical, every part verified and consumed, and a corrupted part must write nothing) and
  `RestoreServiceTest` (foreground start, failure reporting, self-stop, cancel). 101 JVM tests.

### Changed

- `ReleaseRestoreService` takes a release id instead of a whole `GhRelease`.
- Stale `cache/restore/<id>` directories left by a killed process are removed before the next run.
- Cancelling is reported as *cancelled* even when a blocking download keeps running for a few seconds
  after `cancel()`, instead of surfacing whatever exception the interrupted call threw.

## [1.0.15] — 2026-12-15

A 50 GB restore now fits in a phone's free space, and the UI has pictures to prove it.

### Fixed

- **Restoring a large release needed twice the file size in free space.** Parts were downloaded,
  reassembled into a second full copy, then copied to the destination. Each part file is now deleted
  the moment it has been appended and hashed, so the peak cost is about one copy.
- **A full disk surfaced as `ENOSPC` mid-restore.** The app now checks `size + largest part + 64 MiB`
  before the first download and refuses with a message naming the required and available bytes
  (`err_restore_no_space`, in all three languages).
- **Stat tiles clipped their labels.** "Files uploaded", "Data uploaded" and "Parts remaining" were
  ellipsized on a 411 dp phone; the label column now takes the tile's remaining width, wraps to two
  lines, and the third tile reads "Parts left" so nothing is cut.

### Added

- **`ScreenshotTest`** renders the real Compose tree under Robolectric with native graphics and writes
  PNGs (`ULTRAGIT_SCREENSHOTS=1`). The five images in `docs/screenshots/` are generated by it — the
  README now shows the app, not a mock-up.
- **`ReassemblerTest`**: order and hashing, part release during reassembly, size mismatch, digest
  mismatch, and the space estimate.

### Tests

97 tests, 5 opt-in (three live GitHub tests, one 4 GiB large-file test, one screenshot capture),
0 failures.

## [1.0.14] — 2026-12-14

The LFS happy path is now covered without a network, and a pattern bug is gone.

### Fixed

- **`.gitattributes` picked the wrong pattern when a folder contained a dot.** `v1.0/archive` produced
  `*.0/archive` — a rule that matches nothing — because the extension was taken from the whole path.
  The pattern now comes from the file name only, and an extensionless file or a dotfile is tracked by
  its exact path.

### Added

- **`ReleaseUploadEngineTest`: the whole LFS flow against a fake server.** It asserts that the object
  is described by the file's SHA-256, that the exact bytes reach storage, that `verify` is called
  once, that `.gitattributes` gains `*.zip filter=lfs diff=lfs merge=lfs -text`, that the pointer at
  `build/archive.zip` carries the right oid and size, and that the post-upload batch no longer offers
  an upload. A second test covers an extensionless path (`v1.0/archive`).

### Tests

91 tests, 4 opt-in (three live GitHub tests, one 4 GiB large-file test), 0 failures. All three live
tests re-run green against `api.github.com`.

## [1.0.13] — 2026-12-14

Git LFS never worked. A live test found three separate faults; all are fixed and verified.

### Fixed

- **The batch request went to the wrong host.** It posted to
  `api.github.com/repos/{owner}/{repo}/git/lfs/objects/batch`, an endpoint that does not exist, so
  every LFS upload ended in 404 and was reported as *"LFS is not enabled"*. It now posts to
  `github.com/{owner}/{repo}.git/info/lfs/objects/batch` with HTTP basic auth
  (`x-access-token:<token>`), which is what the Git LFS protocol specifies.
- **The `verify` step was never called.** GitHub answers a batch with `upload` *and* `verify`. The
  bytes reached storage, but the object was never registered, so a clone could not fetch it. The
  engine now calls `verify` for every object and retries it with the configured policy.
- **`.gitattributes` was left alone.** A pointer file is only useful when git knows the path is
  LFS-tracked; otherwise a clone gets the 130-byte pointer text instead of the file. The upload now
  appends `<pattern> filter=lfs diff=lfs merge=lfs -text` when it is missing, and leaves an existing
  entry untouched.

### Changed

- `Base64Codec`, a small pure-Kotlin encoder/decoder, replaces `android.util.Base64` on the network
  and upload paths. `android.util.Base64` is stubbed out in JVM tests (it silently returned null and
  produced `Authorization: Basic null`), which is how the auth failure stayed hidden.
- `GitHubApi.getFileText` reads a small text file from a branch, used for `.gitattributes`.

### Verified live

`LfsLiveTest` uploads a 256 KB object through the batch API, verifies it, commits the pointer and
`.gitattributes` to a throw-away branch, then asks GitHub for a second batch — **no `upload` action**
comes back, which is GitHub's own statement that the object is stored. The branch is deleted after.
All three live tests pass together: release upload, unpack, LFS.

## [1.0.12] — 2026-12-14

Branch names that do not exist yet now work, and the multi-gigabyte claim is measured.

### Added

- **A new branch is created from the default branch instead of failing.** Typing `release/1.0` in
  the branch field used to end in *"Branch release/1.0 does not exist"* after the bytes were already
  sent. The engine now creates it from the default branch first, for `REPO_COMMIT`, `REPO_TREE` and
  `LFS`. A repository with no commits gets a clear message instead of a 404.
- **`LargeFileStreamingTest`** (opt-in): a **4 GiB** file is split into 64 MiB parts, every part is
  hashed, re-hashed after being cut, and the parts are reassembled into a file whose SHA-256 matches
  the original. Run under `-PtestMaxHeap=256m` it peaks at **18 MB** of heap in 109 s — memory cost
  does not grow with file size.
- `testMaxHeap` Gradle property, so the suite can be re-run under a small heap.

### Tests

84 tests, 3 opt-in (two live GitHub tests, one large-file test), 0 failures.

## [1.0.11] — 2026-12-14

Proven against real GitHub, and the background service now reports its own refusals.

### Verified end to end (not simulated)

Two opt-in live tests ran against `api.github.com` with a real token:

1. **Multi-part release upload** — 12 MB in two 8 MiB parts, GitHub's own `sha256:` digest compared
   with the local one for each part, both parts downloaded again, reassembled, and the original
   SHA-256 matched byte for byte. The throw-away release was deleted afterwards.
2. **Unpack path** — a ZIP with a Kotlin source file, a 300 KB binary and an Arabic markdown file
   was extracted, each entry uploaded as a blob, committed to a temporary branch, and GitHub's
   stored blob id compared with the id computed locally for every file. The branch was deleted.

Run them yourself:

```
ULTRAGIT_LIVE_TESTS=1 GITHUB_TOKEN=... ULTRAGIT_TEST_REPO=owner/repo \
  gradle :app:testDebugUnitTest --tests '*GitHubLiveTest*' --tests '*RepoTreeLiveTest*'
```

### Fixed

- **A refused background service is no longer silent.** When an OEM build rejects the `dataSync`
  foreground service, the log now says *"Background service refused: …"* instead of letting the
  queue die quietly once the app leaves the screen.
- **The queue worker asks to be expedited** (`RUN_AS_NON_EXPEDITED_WORK_REQUEST`), so an upload
  starts immediately after queueing instead of waiting for a scheduler window.

### Added

- `GitHubApi.createRef` / `deleteRef`, used to commit to a short-lived branch and clean it up.
- `RepoTreeLiveTest`, the unpack round-trip described above (skips itself unless enabled).

## [1.0.10] — 2026-12-14

No more silent exits. Every path that could close the app now ends in a visible error instead.

### Fixed

- **UI actions can no longer take the process down.** All 24 view-model entry points (pick files,
  pick folder, queue, pause, resume, cancel, delete, verify, restore, sign-in, self-test) run through
  one guarded launcher: an unexpected throwable is written to the log with its stack and shown as a
  snackbar. An uncaught main-thread exception in a coroutine is exactly how "the app closes by
  itself" happens, and that door is now shut.
- **`OutOfMemoryError` has its own message.** It used to surface as a class name; now the task fails
  with a translated explanation and a concrete fix (free storage, lower the part size).
- **Returning to the app restarts the queue.** `onStart` kicks the engine, so a paused-by-the-system
  queue resumes the moment the app is visible again.

### Added

- **Sudden-death watchdog.** While a task runs, a marker file records the task, the file, the app
  version, the heap ceiling and the device's free memory. If the process disappears without clearing
  it — the system reclaiming memory, an OEM battery manager, a native crash — the next launch logs
  *"the app was killed while uploading"* with that snapshot, re-queues the task, and stops guessing.
  This is the only way to see a kill that leaves no Java stack trace.
- 2 watchdog tests (finished upload leaves no marker; a killed one is reported exactly once).

## [1.0.9] — 2026-12-14

Unpacking is the default now, and it can never cost you a failed upload.

### Changed

- **ZIP and APK files up to 300 MB are unpacked by default.** Drop `app.zip` in the queue and the
  repository receives `app/src/main.kt`, `app/assets/logo.bin`, … in one commit — no chip to
  remember. APK, XAPK, AAB, JAR, AAR, OBB, EPUB, DOCX, XLSX and PPTX count as ZIP.
- **Automatic fallback instead of a failure.** When an archive turns out to hold more than 400
  files, one file above 45 MB, or more than 300 MB of contents, nothing is committed and the archive
  is stored as a single exact blob at `<folder>/<name>`; the task completes and the log records why.
  You never get a half-extracted folder and never a dead task.
- **New setting: "Unpack ZIP/APK into files"** (Settings → upload options) to turn the behaviour off
  and always store archives as one file. The strategy chip on the upload screen still overrides the
  setting per file.

### Added

- 6 tests: 5 planner cases (zip, APK, over-budget archive, setting off, non-archive) and one that
  drives a 401-file archive through the real engine and proves it lands as one blob whose bytes are
  identical to the archive.

## [1.0.8] — 2026-12-14

Archives: upload the ZIP itself, or unpack it into real files. Plus the hang and corruption guards
behind the last field report.

### Added

- **"Unpack ZIP into files" strategy.** A ZIP (or APK/XAPK/AAB/JAR, which are ZIPs) can now be
  committed as its individual files instead of one opaque blob: `src/main.kt`, `assets/logo.bin`, …
  appear under the requested path, all in **one atomic commit**, so the repository never shows a
  half-extracted folder. Default stays "store the archive as-is"; the strategy is a chip on the
  upload screen and the plan explains itself.
- **Safety limits on unpacking**, because an archive is untrusted input: entries that escape the
  target directory (`../`, absolute paths, drive letters) abort the task, a 45 MiB per-file and
  300 MiB total budget stops decompression bombs, and 400 files is the ceiling before the app tells
  you to upload the archive instead.
- **Blob integrity guard.** After GitHub stores a blob, its git id is compared with the one computed
  locally from the file that was read. A mismatch aborts before the commit, so a corrupted copy can
  never land in the repository.
- 8 new tests: 6 for the extractor (round-trip bytes, zip-slip, entry/byte budgets, empty archive,
  path normalisation) and 2 that drive the real engine into a fake Git Data API and check that every
  entry arrives as its own blob with identical bytes.

### Fixed

- **Pause and cancel did nothing during staging.** When a provider cannot be seeked, the file is
  copied to the cache first; that copy ignored cancellation, so a multi-gigabyte copy kept running
  after the user pressed pause — the "app is frozen" report. The loop now checks the job state every
  128 KiB.
- **Queue screen slowed down with many parts.** Parts were filtered once per visible card; a 50 GB
  upload with small manual parts produces thousands of rows. They are grouped once per update now.

## [1.0.7] — 2026-12-14

Errors are now something you can see and send, not something you have to describe.

### Added

- **Error filters in the Log tab**: All / Warnings / Errors chips, with the live error count on the
  Errors chip.
- **Share errors button**: a bug icon with a badge showing the error count. It shares exactly the
  entries the current filter shows, already redacted.
- **Failed-upload banner on Home**: "N failed upload(s)" with the reason of the newest failure;
  tapping it opens the queue, where each card carries its own message and a retry button.
- 3 tests for the filter.

### Notes

The Log tab already keeps the last crash report at the top, so a single Share from that screen now
carries both the crash trace and the error trail that led to it.

## [1.0.6] — 2026-12-14

Two ways to get past a device-specific upload crash, and a self-check that proves the path works.

### Added

- **In-app upload self-check** (Settings → Diagnostics). It runs the real path against the selected
  repository: token → repository push permission → temporary release → 64 KiB asset upload with
  server digest verification → cleanup. Each step is shown with a tick or a cross and its detail, and
  the result is written to the activity log. Nothing is left on GitHub afterwards.
- **Background upload service switch** (Settings → upload options). If uploads close the app on a
  specific device, turning this off keeps the queue running while the app is open without asking for
  a `dataSync` foreground service — an escape hatch instead of a dead end.
- 3 tests for the self-check (healthy account, missing repository, bad token).

### Changed

- The worker reads the switch before calling `setForeground()`, so the crash path can be avoided
  without reinstalling.

## [1.0.5] — 2026-12-14

Diagnosing "the app closes when I start an upload", plus the fixes that came out of that audit.

### Added

- **Crash report on device.** An uncaught exception is now written to `last-crash.txt` (version,
  Android level, manufacturer, model, full stack trace, tokens redacted) before the process dies, and
  shown as a card at the top of the Log screen with Share and Delete. No more guessing at
  "the app just closes".
- Partial wake lock while the queue drains, so a transfer survives the screen turning off.
- 3 tests for the crash reporter (written, redacted, cleared).

### Fixed

- **WorkManager 2.9.1 -> 2.10.5.** 2.9.1 predates the Android 14/15 foreground-service rules and can
  take the process down when the worker calls `setForeground()` for a `dataSync` upload.
- **A cancelled or failed unique worker blocked every later upload.** `ExistingWorkPolicy.KEEP`
  kept the dead work item, so `schedule()` silently did nothing and uploads only ran while the app
  was open. Now `APPEND_OR_REPLACE`.
- An exception escaping the engine scope (for example inside `fail()` or a notification update)
  reached the default handler and killed the process. The scope now has a
  `CoroutineExceptionHandler` that logs and keeps the app alive.
- `android:largeHeap="true"`: Compose plus a 100-part queue on a 2 GB Android 7 phone was close to
  the default heap ceiling.

### Notes

The wake lock is released when the queue empties, and it is a partial lock only: no screen wake, no
GPS, no background service beyond the one WorkManager already runs.

## [1.0.4] — 2026-12-13

Verification round: the upload pipeline is now exercised end to end on the JVM, and the remaining
cryptic GitHub rejections became actionable messages.

### Added

- `ReleaseUploadEngineTest`: six integration tests that drive the real `UploadEngine` against an
  in-memory Room database and a fake GitHub release API which keeps the bytes it receives.
  - a 17 MiB archive split into 8 MiB parts is reassembled **byte for byte** from what the server got;
  - a part whose server digest disagrees is deleted and uploaded again;
  - resuming after a failure adopts the parts that already landed and re-sends only the failed one;
  - a read-only token fails before any release or asset is created;
  - a missing repository reports a readable error;
  - an LFS upload on a repository without LFS explains itself.

### Changed

- HTTP 413 now reads "GitHub rejected the payload size. Pick a smaller part size and retry." and 422
  surfaces GitHub's own reason instead of a bare status code.
- An LFS upload to a repository where LFS is disabled reports that explicitly (with the repository
  name and the alternative) instead of `HTTP 404`.

## [1.0.3] — 2026-12-13

Hardening pass for long transfers: fail before wasting bandwidth, resume without a tap, waste less
when a connection drops.

### Added

- Destination preflight: the engine calls `GET /repos/{owner}/{repo}` and checks `permissions.push`
  **before** staging, hashing or uploading anything. A wrong repository name or a read-only token now
  fails in about a second instead of after a multi-gigabyte transfer.
- `StrategyReason.EXCEEDS_API_PAYLOAD` with a localized explanation, so the reason a 60 MiB file
  became a release asset is visible in the UI.
- `NetworkMonitor.awaitUnmetered` / `awaitOnline`: a suspend helper that waits for a suitable network
  using a `NetworkCallback`, with a 30 s polling fallback if registration is refused.
- Free-space guard when staging a file into the app cache, with 32 MiB of headroom, plus a readable
  `err_no_space` message.
- `CHANGELOG.md`, a Download section in the README and a GitHub release with signed artifacts.

### Changed

- Automatic strategy selection no longer routes files between 50 MiB and 100 MiB through a normal
  commit: the base64 request body would be roughly 67–133 MB. They now become release assets. An
  explicit `REPO_COMMIT` choice is still honoured inside the 100 MiB repository limit.
- Automatic part size is 512 MiB instead of 1 GiB. A dropped connection now wastes at most half a
  gigabyte per part and resume granularity stays useful on mobile networks.
- Wi-Fi-only queues resume themselves when an unmetered network appears instead of staying paused
  until the user taps Resume.

### Fixed

- Queue stayed paused forever after `wifiOnly` stopped a transfer on a metered connection.

### Tests

50 JVM tests (+1 live test that skips itself), 0 failures. New coverage: payload-band selection,
explicit commit requests, part-size cap.

## [1.0.2] — 2026-12-13

### Fixed

- **Compressed archives could not be uploaded.** Browsers, download managers and archive apps hand
  SAF documents without `OpenableColumns.SIZE`; those picks resolved to `0` bytes, were filtered out
  of the selection and skipped by the queue, so choosing a `.zip` appeared to do nothing.
  - `SourceResolver.metadata()` now falls back to `DocumentFile.length()`, then
    `openFileDescriptor().statSize`, then `openAssetFileDescriptor().length`, and reports `-1` when
    the size is genuinely unknown.
  - The view model keeps unknown-size picks and shows `SIZE_UNKNOWN` instead of dropping them.
  - `TaskFactory` queues them as provisional `AUTO` tasks that the engine re-plans after the first
    read reveals the real size.
- Truly empty or unreadable files fail with `err_empty_file` instead of a raw errno.
- Cache staging failures explain themselves (`err_cache_copy_failed`).

### Tests

48 JVM tests, 0 failures. New: hidden-size archive, explicit release destination, small archive
commit, 6 GiB split.

## [1.0.1] — 2026-12-13

### Fixed

- **Fatal crash on launch.** `MainActivity` extends `AppCompatActivity` while the app theme inherited
  from `android:Theme.Material.*`, which throws "You need to use a Theme.AppCompat theme".
  `Theme.UltraGit` now derives from `Theme.AppCompat.Light.NoActionBar` (and `values-night` from
  `Theme.AppCompat.NoActionBar`) with matching window backgrounds.

### Added

- `MainActivityLaunchTest`, `MainActivityUiTest` (Robolectric + Compose UI test, exercises every tab)
  and `DashboardScreenshotTest`, so an entry-point regression fails the build.
- `scripts/publish-release.sh` for local artifact publishing.
- 44 JVM tests.

## [1.0.0] — 2026-12-12

First complete release.

### Added

- Upload engines: repository commit, single release asset, chunked release assets, Git LFS, plus
  automatic selection with a visible reason and manual override.
- Chunk planner with manual or automatic part sizes, a SHA-256 manifest
  (`<name>.ultragit-manifest.json`) and byte-exact restore on the phone.
- Real resume: parts already present on GitHub are adopted by name, size and server digest; the
  manifest is only rewritten at the end.
- Per-part verification against the server digest with delete-and-retry on mismatch, exponential
  backoff with jitter, and 429 `Retry-After` handling.
- Streaming everywhere: files are never loaded into RAM as a whole, `content://` sources are read
  through bounded streams, and pipe-only providers are staged in the cache.
- WorkManager worker with a foreground notification, speed limiting, parallel parts, pause/resume/
  cancel, and crash recovery for interrupted tasks.
- GitHub: OAuth device flow and PAT sign-in, repository listing and creation, release/tag management,
  file management, private and public repositories.
- Compose UI with an iOS Liquid Glass look, light/dark themes, Arabic RTL, English and Russian.
- Dashboard with live speed, per-part progress, remaining time, queue, history and error log.
- Credentials in `EncryptedSharedPreferences` backed by the Android Keystore; tokens are never
  logged.
- Optional Shizuku support for privileged folder access, always with explicit consent.

[1.0.15]: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/tag/v1.0.15
[1.0.14]: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/tag/v1.0.14
[1.0.13]: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/tag/v1.0.13
[1.0.12]: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/tag/v1.0.12
[1.0.11]: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/tag/v1.0.11
[1.0.10]: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/tag/v1.0.10
[1.0.9]: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/tag/v1.0.9
[1.0.8]: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/tag/v1.0.8
[1.0.7]: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/tag/v1.0.7
[1.0.6]: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/tag/v1.0.6
[1.0.5]: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/tag/v1.0.5
[1.0.4]: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/tag/v1.0.4
[1.0.3]: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/tag/v1.0.3
[1.0.2]: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/tag/v1.0.2
[1.0.1]: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/tag/v1.0.1
[1.0.0]: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/tag/v1.0.0
