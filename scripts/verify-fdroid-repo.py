#!/usr/bin/env python3
"""Check the published F-Droid repository the way a client does.

    scripts/verify-fdroid-repo.py [repo-url]

Fetches entry.json, checks the index hash it declares, reads index-v2.json, downloads the newest APK
and compares its size, SHA-256 and signing certificate with what the index claims. Exits non-zero on
the first mismatch, so it can run in CI after every publish.
"""
import hashlib
import io
import json
import os
import subprocess
import time
import zipfile
import sys
import tempfile
import urllib.request

DEFAULT_URL = (
    "https://raw.githubusercontent.com/write2mustaf-cpu/ultragit-uploader/fdroid/repo"
)


def fetch(url: str, bust_cache: bool = False) -> bytes:
    if bust_cache:
        url = f"{url}?cb={os.urandom(6).hex()}"
    with urllib.request.urlopen(url, timeout=120) as r:
        return r.read()


def main() -> int:
    base = (sys.argv[1] if len(sys.argv) > 1 else DEFAULT_URL).rstrip("/")

    # Clients fetch entry.jar first and check its signature, so start there rather than at
    # entry.json: an unsigned or weakly signed entry.jar is a repository no client will accept.
    entry_jar = fetch(f"{base}/entry.jar")
    if fetch(f"{base}/entry.json", True) != zipfile.ZipFile(io.BytesIO(entry_jar)).read("entry.json"):
        print("..   entry.jar was cached; refetching past the CDN")
        entry_jar = fetch(f"{base}/entry.jar", True)
    with tempfile.NamedTemporaryFile(suffix=".jar", delete=False) as tmp:
        tmp.write(entry_jar)
        entry_path = tmp.name
    try:
        signed = subprocess.run(
            ["jarsigner", "-verify", entry_path], capture_output=True, text=True
        )
    except FileNotFoundError:
        print("skip entry.jar signature check: jarsigner not on PATH")
        signed = None
    finally:
        os.unlink(entry_path)
    if signed is not None and "jar verified" not in signed.stdout:
        print(f"FAIL entry.jar signature: {signed.stdout.strip() or signed.stderr.strip()}")
        return 1
    if signed is not None:
        print(f"ok   entry.jar signature verified ({len(entry_jar)} bytes)")

    entry = json.loads(zipfile.ZipFile(io.BytesIO(entry_jar)).read("entry.json"))
    index_url = f"{base}/{entry['index']['name'].lstrip('/')}"
    # raw.githubusercontent.com serves the previous index for a few minutes after a publish.
    for attempt in range(6):
        index = fetch(index_url, bust_cache=attempt > 1)
        digest = hashlib.sha256(index).hexdigest()
        if digest == entry["index"]["sha256"]:
            break
        print(f"..   index not refreshed yet ({attempt + 1}/6), waiting")
        time.sleep(30)
    else:
        print(f"FAIL index hash {digest} != {entry['index']['sha256']}")
        return 1
    if len(index) != entry["index"]["size"]:
        print(f"FAIL index size {len(index)} != {entry['index']['size']}")
        return 1
    print(f"ok   entry.json -> {entry['index']['name']} ({len(index)} bytes, sha256 matches)")

    data = json.loads(index)
    print(f"ok   repository '{data['repo']['name']}' at {data['repo']['address']}")

    pkg = "dev.ultragit.uploader"
    versions = data["packages"][pkg]["versions"]
    newest = max(versions.values(), key=lambda v: v["manifest"]["versionCode"])
    name = newest["file"]["name"].lstrip("/")
    print(
        f"ok   {pkg} {newest['manifest']['versionName']} "
        f"({newest['manifest']['versionCode']}), apk {name}"
    )

    apk = fetch(f"{base}/{name}")
    if len(apk) != newest["file"]["size"]:
        print(f"FAIL apk size {len(apk)} != {newest['file']['size']}")
        return 1
    apk_hash = hashlib.sha256(apk).hexdigest()
    if apk_hash != newest["file"]["sha256"]:
        print(f"FAIL apk sha256 {apk_hash} != {newest['file']['sha256']}")
        return 1
    print(f"ok   apk downloaded, {len(apk)} bytes, sha256 {apk_hash}")

    apksigner = os.environ.get("APKSIGNER") or "apksigner"
    with tempfile.NamedTemporaryFile(suffix=".apk", delete=False) as tmp:
        tmp.write(apk)
        path = tmp.name
    try:
        out = subprocess.run(
            [apksigner, "verify", "--print-certs", path],
            capture_output=True,
            text=True,
        )
    except FileNotFoundError:
        print("skip certificate check: apksigner not on PATH")
        return 0
    finally:
        os.unlink(path)

    if out.returncode != 0:
        print(f"FAIL apk signature: {out.stderr.strip() or out.stdout.strip()}")
        return 1
    line = next(
        (l for l in out.stdout.splitlines() if "SHA-256 digest" in l and "certificate" in l),
        "",
    )
    cert = line.rsplit(":", 1)[-1].strip().lower()
    expected = {s.lower() for s in newest["manifest"]["signer"]["sha256"]}
    if cert not in expected:
        print(f"FAIL certificate {cert} not in index signer list {sorted(expected)}")
        return 1
    print(f"ok   apk signed by {cert} — the certificate the index pins")
    print("\nrepository verified end to end")
    return 0


if __name__ == "__main__":
    sys.exit(main())
