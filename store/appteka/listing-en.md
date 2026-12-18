# UltraGit Uploader — Appteka listing copy

**App name:** UltraGit Uploader
**Category:** Tools
**Source:** https://github.com/write2mustaf-cpu/ultragit-uploader
**Package:** dev.ultragit.uploader
**Version:** 3.1.1 (versionCode 50) · minSdk 24 · targetSdk 35

## Description (plain text, 1 900 characters)

Upload anything from your phone to GitHub — including files that are far too big for a phone app to normally handle.

UltraGit Uploader is a full upload manager for GitHub, not a file picker with a progress bar. Choose a ZIP, 7Z, TAR, APK, XAPK, APKS, AAB, ISO or any binary, and it decides how to get it there: a normal repository commit for small files, a release asset for anything up to 2 GiB, Git LFS when the quota fits, or automatic splitting into parts with a manifest when the file is larger than the platform allows. It tells you why it picked that route and lets you override it.

Nothing is unpacked, recompressed or modified. Your original file stays exactly where it is, byte for byte.

Built for big transfers:
• Streaming I/O — a 50 GB archive never sits in RAM
• Parts with SHA-256 for each chunk plus a manifest that records order, sizes and hashes
• Resume that respects what GitHub actually supports: a part is only marked done after the server confirms it
• Automatic retry with backoff on network drops, 5xx and rate limits
• Queue with pause, resume, cancel and per-job speed cap
• Foreground service with a real notification, so a screen-off transfer keeps going
• Restore and verify: rebuild the original file and compare its SHA-256

GitHub side:
• Sign in with the device flow (one tap, no copy-pasting) or a personal access token
• Browse private and public repositories, pick branch and path
• Create releases and tags, upload many assets at once
• Manage files and folders in the repository
• Shows the real API quota so you know what is left

Privacy: your token is encrypted with Android Keystore (AES-256/GCM) and never leaves the device. There is no middle server — the app talks to api.github.com directly. No analytics, no ads, no tracking.

Interface: English, Arabic (full RTL) and Russian; light and dark themes; works on small screens and Android 7.0+.

Open source, GPL-3.0: https://github.com/write2mustaf-cpu/ultragit-uploader

## What's new (3.1.1)
One-tap GitHub sign-in is now covered end to end, and a token that the device refuses to encrypt is reported instead of looking signed in.
