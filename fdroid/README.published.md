# UltraGit — signed F-Droid repository

This branch holds the *built* repository, so any F-Droid client can install and update UltraGit
Uploader without an app store account.

Add this URL in F-Droid, Droid-ify or Neo Store → **Settings → Repositories → +**:

```
https://raw.githubusercontent.com/write2mustaf-cpu/ultragit-uploader/fdroid/repo
```

The index is signed with the repository key

```
F2:FA:46:51:B3:5B:91:87:AF:43:CC:42:38:59:C4:C8:60:62:5C:B3:74:4B:89:34:FB:01:47:BC:FC:CB:DA:D3
```

and the APKs inside are the same signed builds published on GitHub Releases (signing certificate
SHA-256 `A2:7C:42:5A:8F:DB:9B:2C:D0:AA:9D:FF:22:FF:8F:7B:74:48:C7:45:AA:B8:64:17:C7:19:BD:34:F3:C4:DE:A9`).

Do not edit this branch by hand — `scripts/build-fdroid-repo.sh` regenerates it from `main`.
