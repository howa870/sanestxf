#!/usr/bin/env bash
#
# (c) 2026 Muhammed Ali Bulut, All rights reserved.
#
# See LICENSE file in repository root for copy file of license. For copyright
# notices, technical issues, feedback, or any other related to this code file or
# project, please contact me via mamii@mamii.dev or other ways.
#

set -euo pipefail

OWNER="instafel"
REPO="p-rel"
ASSET_PREFIX="ifl-patcher-"
ASSET_SUFFIX="-release.jar"

API="https://api.github.com/repos/${OWNER}/${REPO}/releases/latest"

AUTH_HEADER=()

echo "Fetching latest patcher release info from: ${OWNER}/${REPO}"
body=$(curl -fsSL --retry 3 --retry-delay 2 "${AUTH_HEADER[@]}" -H "Accept: application/vnd.github+json" "$API")

if command -v jq >/dev/null 2>&1; then
  asset_info=$(echo "$body" | jq -r --arg pre "$ASSET_PREFIX" --arg suf "$ASSET_SUFFIX" '
    .assets[] | select(.name | startswith($pre) and endswith($suf))
  ')
  if [[ -z "$asset_info" || "$asset_info" == "null" ]]; then
    echo "No asset matched! Prefix: $ASSET_PREFIX, Suffix: $ASSET_SUFFIX" >&2
    echo "All assets in this release:" >&2
    echo "$body" | jq -r '.assets[].name' >&2
    exit 1
  fi
  download_url=$(echo "$asset_info" | jq -r '.browser_download_url')
elif command -v python3 >/dev/null 2>&1; then
  download_url=$(python3 - <<'PY' "$body" "$ASSET_PREFIX" "$ASSET_SUFFIX"
import json, sys
data = json.loads(sys.argv[1])
pre, suf = sys.argv[2], sys.argv[3]
assets = data.get("assets", [])
for a in assets:
    name = a.get("name", "")
    if name.startswith(pre) and name.endswith(suf):
        print(a["browser_download_url"])
        raise SystemExit(0)
print("No asset matched! Available:", [a.get("name") for a in assets], file=sys.stderr)
raise SystemExit(1)
PY
)
else
  echo "ERROR: Either 'jq' or 'python3' is required to parse GitHub release metadata." >&2
  exit 1
fi

outpath="$(pwd)/ifl-patcher.jar"
tmpfile="${outpath}.part"

echo "Downloading → $outpath"

curl -L --fail --retry 3 --retry-delay 2 --progress-bar -o "$tmpfile" \
  "${AUTH_HEADER[@]}" \
  -H "Accept: application/octet-stream" \
  "$download_url"

mv "$tmpfile" "$outpath"
echo "Download Completed: $outpath"