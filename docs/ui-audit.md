# UI audit — 2.0.7 (Compose + Material 3)

Every screen and dialog was read before anything was changed. The table states what was wrong and
why, not just what looks different now. "Cause" means the code fact that produced the symptom.

## The one root cause that affected every screen

`MainActivity` called `WindowCompat.setDecorFitsSystemWindows(window, false)` and never paid the
insets back. No composable in the tree used `statusBarsPadding()`, `navigationBarsPadding()`,
`windowInsetsPadding()` or `imePadding()`, and the `Scaffold` was given no inset policy at all.

Consequences, all from that single line:

* the wordmark bar and every screen heading started at y = 0, i.e. **under the status bar**;
* the floating navigation pill ended at the bottom of the window, i.e. **under the gesture bar** and
  under the three-button navigation bar;
* nothing reacted to the keyboard, so the branch/tag/path fields and the dialog fields were covered;
* landscape cutouts were ignored.

## Screens

| Screen | Symptom | Cause |
| --- | --- | --- |
| **Shell (app bar)** | Header under the status bar; product name truncated on narrow phones; a Settings icon duplicating the tab; no sign-in affordance | `AppTopBar` had no inset; the name shared one `Row` with an unbounded icon button; the settings action was copy-pasted from the tab |
| **Shell (bottom nav)** | Pill under the navigation bar; labels cut in five columns on 320dp; tabs smaller than 48dp | `FloatingNav` had no inset, fixed `padding(vertical = 7.dp)` and no width/label policy |
| **Dashboard** | Header repeated three times (app bar, `ScreenHeading`, hero); four stat tiles with different heights; a bare `4962 / 5000` with no title; 110dp of dead space under the list | `ScreenHeading(dash_title)` duplicated the app bar; the tiles had no height contract and labels of one/two lines shifted the numbers; the rate limit was rendered as a plain `Banner`; a hard-coded `Spacer(64.dp)` |
| **Files** | Heading said "No files selected" and the card under it said "No files selected"; keyboard covered the destination fields; chips ran off the edge | duplicated string; no `imePadding()`; `Row(horizontalScroll)` for the strategy chips |
| **Uploads (queue)** | Filter chips could be scrolled off-screen; list bottom padding was a magic `110.dp` | `Row(horizontalScroll)`, hard-coded padding |
| **Repositories** | "Connect GitHub" was dead text when signed out; list bottom padding `110.dp`; keyboard covered the search field | `EmptyState` had no action slot; hard-coded padding; no `imePadding()` |
| **Settings** | Part-size and speed-limit chips were clipped at the right edge (a real reachability bug in RTL) | `Row` without scroll or wrap for the part-size group; `horizontalScroll` for the others |
| **Log** | Bottom padding `110.dp` | hard-coded |
| **Dialogs (repo picker, branch picker, new repo, new release, token, device code)** | Fields and the primary button could be covered by the keyboard; a tall dialog could not scroll | raw `Dialog` + `Surface` with no `imePadding()` and no `verticalScroll()` |

## Second pass — defects found by rendering, not by reading

| Area | Symptom | Cause |
| --- | --- | --- |
| Dark theme | Every number ("0 B/s", "0%", the stat values) and the account chip rendered near-black on a dark card | The app draws glass with a modifier instead of a Material `Surface`, so `LocalContentColor` kept Compose's default black. `UltraGitTheme` now provides `colorScheme.onSurface` |
| Landscape / tablet | The 720dp content cap did nothing; cards stretched to 891dp | `Modifier.fillMaxSize().widthIn(max = 720.dp)` — `fillMaxSize` fixes an exact width, after which `widthIn` cannot shrink it. The cap must come **first**. Guarded by `ShellInsetsTest` at `w1000dp` |
| Lists | The last item could never be scrolled clear of the floating pill | `Layout.screenBottom` was `Space.xxl` (24dp); it is now 96dp |
| Uploads (empty) | "Nothing in the queue" was explained with the marketing tagline and offered no action | `EmptyState(subtitle = R.string.home_subtitle)`, no `action` |
| Repositories | Search field and refresh button did nothing while signed out; the empty title said "No repositories found" as if a search had failed | `OutlinedTextField`/`IconButton` had no `enabled` gate; one string for two different situations |

### Third pass — accessibility

| Element | Light theme | Dark theme |
| --- | --- | --- |
| Body text on card (`onSurface`) | 18.1:1 | 14.8:1 |
| Secondary text (`onSurfaceVariant`) | 7.9:1 | 8.5:1 |
| Status pill text (worst accent) | **1.51:1 → 4.5:1** | 4.47:1 → 5.25:1 |

Accents were painted as text on a 14% wash of themselves — a pastel on a pastel. `tintOnSurface()`
mixes them toward the ink colour on light and lifts them on dark; `ContrastTest` computes all 26 pairs
from the tokens so a future palette change cannot silently regress.

### Fourth pass — the card you stare at for an hour

| Defect | Before | After |
| --- | --- | --- |
| Pause / cancel / retry / delete targets | 34dp | 48dp |
| Release asset delete | 30dp | 48dp |
| Cancel with 12/114 parts uploaded | immediate, silent | names the file, the part count, what is lost |
| Long strategy pill | wrapped to one letter per line, name pushed out | single line with ellipsis, name keeps its share |

### Fifth pass — the Arabic screen

Rendered `gallery-arabic.png`, then read it as an Arabic user would.

| Defect | Before | After |
| --- | --- | --- |
| Upload card size line | `GiB / 10.00 1.05` | `1.05 / 10.00 GiB` |
| Upload card speed | `MiB/s 3.05` | `3.05 MiB/s` |
| File name starting with a digit | `summer-trip-raw-footage.zip -2026` | `2026-summer-trip-raw-footage.zip` |
| Progress line at 411dp | truncated to `1.05 GiB / 10.00` | unit printed once, fits |

## Measurements used as the acceptance criteria

| Rule | Value | Where |
| --- | --- | --- |
| Minimum touch target | 48dp | `Sizes.touch` |
| Page gutter / rhythm | 16dp, 12dp gaps | `Layout`, `Space` |
| Content width cap (tablet, landscape) | 720dp, centred | `Sizes.contentMaxWidth` |
| Nav labels shown | ≥ 64dp per tab **and** font scale < 1.6 **and** height > 480dp | `FloatingNav` |
| Stat grid | two columns ≥ 300dp and font scale < 1.6, else one | `StatGrid` |
| Hero card | stacks below 340dp or at font scale ≥ 1.4 | `HeroTransfer` |

## How this was verified

* `ShellInsetsTest` — the header must start below the status bar inset and the pill must end above
  the navigation inset; both are asserted in dp against the exact inset values.
* `ShellTest` — header content (brand, tagline, account, no duplicate settings), account pill as a
  48dp target, labels dropped but still described at a 200% font, meter card semantics, equal tile
  heights.
* `ScreenshotTest` — the real `MainActivity` tree rendered at 411dp, 320dp, landscape and Arabic.
* `UiGalleryTest` — the shell pieces at 411dp, 320dp, 320dp with a 200% font, and Arabic.
