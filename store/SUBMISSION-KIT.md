# Store submission kit — UltraGit Uploader 3.1.2

Everything a store asks for, in one place: the copy, the images, the exact binary and its hash, and
what is still missing for each store.

## Where the app is published today

| Channel | Status | Link |
| --- | --- | --- |
| GitHub Releases | **live** | <https://github.com/write2mustaf-cpu/ultragit-uploader/releases/latest> |
| Appteka | **live** | <https://appteka.store/app/59er350831> |
| Own signed F-Droid repository | **live** — add the URL in F-Droid / Droid-ify / Neo Store | `https://raw.githubusercontent.com/write2mustaf-cpu/ultragit-uploader/fdroid/repo` |
| F-Droid.org | ready to submit — needs a GitLab account | see [F-Droid](#fdroidorg) below |
| IzzyOnDroid | ready to submit — needs a Codeberg account | see [IzzyOnDroid](#izzyondroid) below |
| APKPure, Aptoide, Uptodown, Amazon, Samsung, Huawei, RuStore | kit ready — each needs a developer account you own | see below |
| Obtainium | nothing to do — it installs straight from the GitHub release page | — |

Every store gets the **same signed APK**:

```
dist/UltraGit-Uploader-3.1.2-release.apk
13,487,014 bytes
SHA-256 8509b78ff7782f32bc4781308eefb9b749c5bcafb4408da2316a473b86cc6aae
signing certificate SHA-256 A2:7C:42:5A:8F:DB:9B:2C:D0:AA:9D:FF:22:FF:8F:7B:74:48:C7:45:AA:B8:64:17:C7:19:BD:34:F3:C4:DE:A9
versionCode 51 · versionName 3.1.2 · minSdk 24 (Android 7.0) · targetSdk 35
```

## The copy

Canonical text lives in `fastlane/metadata/android/<locale>/` and is what F-Droid and IzzyOnDroid
read automatically. Use the same text everywhere else:

| Field | English | Arabic | Russian |
| --- | --- | --- | --- |
| Title | `UltraGit Uploader` | `UltraGit Uploader` | `UltraGit Uploader` |
| Short description | `Upload large files to GitHub with chunking, resume and SHA-256 checks` | `رفع الملفات الضخمة إلى GitHub بالتقسيم والاستكمال والتحقق` | `Загрузка больших файлов на GitHub: части, докачка, SHA-256` |
| Full description | `fastlane/metadata/android/en-US/full_description.txt` | `…/ar/full_description.txt` | `…/ru/full_description.txt` |
| What's new | `fastlane/metadata/android/en-US/changelogs/51.txt` | `…/ar/changelogs/51.txt` | `…/ru/changelogs/51.txt` |
| Category | Tools / Utilities | — | — |
| Tags | `github`, `uploader`, `file manager`, `open source`, `developer tools` | — | — |
| License | MIT | | |
| Source | <https://github.com/write2mustaf-cpu/ultragit-uploader> | | |
| Privacy policy | <https://github.com/write2mustaf-cpu/ultragit-uploader/blob/main/PRIVACY.md> | | |
| Contact | <https://github.com/write2mustaf-cpu/ultragit-uploader/issues> | | |

## The images

| File | Size | Used for |
| --- | --- | --- |
| `store/appteka/icon-512.png` | 512 × 512 | every store's app icon |
| `store/appteka/feature-graphic-1024x500.png` | 1024 × 500 | Aptoide, Amazon, APKPure, Samsung headers |
| `store/appteka/shot-01…04-*.png` | 1080 × 1920 | phone screenshots (4) |
| `fastlane/metadata/android/en-US/images/icon.png` | 512 × 512 | F-Droid / IzzyOnDroid |
| `fastlane/metadata/android/en-US/images/featureGraphic.png` | 1024 × 500 | F-Droid / IzzyOnDroid |
| `fastlane/metadata/android/en-US/images/phoneScreenshots/1…4.png` | 1080 × 1920 | F-Droid / IzzyOnDroid |

## F-Droid.org

F-Droid builds from source and signs with its own key, so it needs no binary upload — only a metadata
merge request.

1. Fork <https://gitlab.com/fdroid/fdroiddata> (needs a GitLab account).
2. Add `metadata/dev.ultragit.uploader.yml` — the draft is
   [`store/fdroid/dev.ultragit.uploader.yml`](fdroid/dev.ultragit.uploader.yml).
3. Open the merge request titled `New app: UltraGit Uploader (dev.ultragit.uploader)`.

Prerequisites are already satisfied in the repository: MIT `LICENSE`, public source, no Google
services or Firebase, no trackers, upstream `fastlane/` metadata in all three locales, and a tagged
release (`v3.1.2`). `assembleRelease` now also succeeds **without** a keystore — F-Droid builds
unsigned and signs itself; before 3.1.2 the release build hard-required `signing/ultragit-release.jks`.

## IzzyOnDroid

IzzyOnDroid takes the signed APK from GitHub Releases and republishes it; no build needed.

Open an issue at <https://codeberg.org/IzzyOnDroid/repodata/issues> (needs a Codeberg account) with:

> **App inclusion request: UltraGit Uploader (dev.ultragit.uploader)**
>
> - Source: https://github.com/write2mustaf-cpu/ultragit-uploader
> - License: MIT
> - Releases: https://github.com/write2mustaf-cpu/ultragit-uploader/releases/latest
> - Fastlane metadata: present (`fastlane/metadata/android/en-US`, `ar`, `ru`)
> - Version: 3.1.2 (51), minSdk 24, targetSdk 35
> - Signing certificate SHA-256: `A27C425A8FDB9B2CD0AA9DFF22FF8F7B7448C745AAB86417C719BD34F3C4DEA9`
> - No trackers, no ads, no analytics; talks only to api.github.com
> - APK SHA-256: `8509B78FF7782F32BC4781308EEFB9B749C5BCAFB4408DA2316A473B86CC6AAE`

## APKPure

<https://developer.apkpure.com> → *Upload APK* (account required).

- APK: `dist/UltraGit-Uploader-3.1.2-release.apk`
- Title, short and full description: as above; language `English`, add `Arabic` and `Russian` as extra
  locales if the form offers them.
- Category: Tools. Icon 512, screenshots: the four 1080 × 1920 files.
- Developer email: your address (the form requires one).

## Aptoide

<https://upload.aptoide.com> — "Upload an app" (login by email or Google required).

- APK upload, then the metadata form: title, description, category *Tools*, icon 512, feature graphic
  1024 × 500, 4 screenshots.
- Aptoide verifies the APK signature automatically; the certificate above must match on later updates.

## Uptodown

<https://developers.uptodown.com> → *Submit app* (account required).

- Same APK and copy; Uptodown reviews every submission by hand, so expect a delay.
- They ask for a short "about the developer" line — "Open-source Android tools by BHN Softech" works.

## Amazon Appstore

<https://developer.amazon.com/apps-and-games> (Amazon account, free, tax interview required).

- Upload the APK, then fill the listing: title, short description, full description, 3–10 screenshots,
  icon 512, feature graphic 1024 × 500, privacy policy URL, content rating questionnaire.
- Amazon requires the privacy policy URL: <https://github.com/write2mustaf-cpu/ultragit-uploader/blob/main/PRIVACY.md>.

## Samsung Galaxy Store

<https://seller.samsungapps.com> (Samsung account + seller registration; individual sellers accepted
in most countries).

- Binary upload accepts the signed APK; the store then asks for title, description, icon 512,
  screenshots 1080 × 1920, and a privacy policy URL.
- Samsung reviews new apps manually.

## Huawei AppGallery

<https://developer.huawei.com/consumer/en/> → AppGallery Connect (Huawei ID + developer verification).

- Needs an app package upload, icon 216 × 216 **and** 512 × 512, screenshots, privacy policy URL, and
  a content rating questionnaire. Individual verification is accepted in most regions.

## RuStore

<https://console.rustore.ru> (account via phone or VK; individual developers accepted).

- Upload the APK, choose category *Tools*, add the Russian description from
  `fastlane/metadata/android/ru/full_description.txt`, icon 512, screenshots, privacy policy URL.
- Moderation is manual; the Russian listing text is already written.

## What I still need from you

Each store above needs an account that only you can create (email or phone verification, and in some
cases a tax or identity check). Two ways to finish:

1. Give me the login (or a session cookie for the store's web console) and I will drive the upload
   end to end, the way the Appteka listing was published.
2. Or create the accounts yourself and tell me; I will walk the console with you field by field.

F-Droid and IzzyOnDroid need only a GitLab / Codeberg account — no binary upload at all, and the
metadata is already written.
