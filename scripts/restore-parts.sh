#!/usr/bin/env bash
# Rebuilds an original file from UltraGit parts using only the published manifest.
# Usage: restore-parts.sh <manifest.json> <directory-with-parts> <output-file>
set -euo pipefail

manifest="${1:?usage: restore-parts.sh <manifest.json> <parts-dir> <output>}"
dir="${2:?usage: restore-parts.sh <manifest.json> <parts-dir> <output>}"
output="${3:?usage: restore-parts.sh <manifest.json> <parts-dir> <output>}"

python3 - "$manifest" "$dir" "$output" <<'PY'
import hashlib, json, os, sys

manifest_path, parts_dir, output = sys.argv[1:4]
with open(manifest_path, "r", encoding="utf-8") as handle:
    manifest = json.load(handle)

errors = []
if manifest.get("format_version") != 1:
    errors.append("unsupported format_version")
parts = manifest.get("parts") or []
if len(parts) != manifest.get("part_count"):
    errors.append("part_count does not match the listed parts")
if sum(p["size"] for p in parts) != manifest.get("size"):
    errors.append("part sizes do not add up to the declared size")
if errors:
    sys.exit("invalid manifest: " + "; ".join(errors))

digest = hashlib.sha256()
written = 0
tmp = output + ".part"
with open(tmp, "wb") as out:
    for part in parts:
        path = os.path.join(parts_dir, part["name"])
        if not os.path.exists(path):
            sys.exit(f"missing part: {path}")
        part_digest = hashlib.sha256()
        size = 0
        with open(path, "rb") as src:
            while True:
                chunk = src.read(1024 * 1024)
                if not chunk:
                    break
                part_digest.update(chunk)
                digest.update(chunk)
                out.write(chunk)
                size += len(chunk)
        if size != part["size"]:
            sys.exit(f"{part['name']}: expected {part['size']} bytes, got {size}")
        if part_digest.hexdigest() != part["sha256"]:
            sys.exit(f"{part['name']}: SHA-256 mismatch")
        written += size

if digest.hexdigest() != manifest["sha256"]:
    sys.exit("reassembled file SHA-256 does not match the manifest")
os.replace(tmp, output)
print(f"restored {output} ({written} bytes, sha256 {digest.hexdigest()})")
PY
