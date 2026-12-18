# UltraGit — signed F-Droid repository

This branch is the *built* repository, published so any F-Droid client can install and update
UltraGit Uploader without an app store account.

Add this URL in F-Droid, Droid-ify or Neo Store → **Settings → Repositories → +**:

```
https://raw.githubusercontent.com/write2mustaf-cpu/ultragit-uploader/fdroid/repo
```

The index is signed with the repository key
`F2:FA:46:51:B3:5B:91:87:AF:43:CC:42:38:59:C4:C8:60:62:5C:B3:74:4B:89:34:FB:01:47:BC:FC:CB:DA:D3`.
The APKs inside are the same signed builds published on GitHub Releases.

Do not edit this branch by hand — it is produced by `scripts/build-fdroid-repo.sh` from `main`.
