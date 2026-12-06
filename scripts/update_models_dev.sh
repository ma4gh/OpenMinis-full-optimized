#!/bin/bash
# Updates the bundled models.dev/api.json used as a fallback model registry.
# Run this periodically to keep the bundled data fresh.
#
# Android-only: the catalog is downloaded straight into the Android asset
# directory and then slimmed to parser-used fields. There used to be a
# second, full copy under src/ios/Resources/ that the download and the
# verifier read; src/ios was deleted (2026-12-06, Android-only fork), so
# the iOS download/verify step is gone — do not re-add it.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
ANDROID_DEST="$SCRIPT_DIR/../src/android/app/src/main/assets/models-dev-api.json"
URL="https://models.dev/api.json"

echo "Downloading $URL ..."
curl -fsSL "$URL" -o "$ANDROID_DEST.tmp"

# Validate JSON
if ! python3 -m json.tool "$ANDROID_DEST.tmp" > /dev/null 2>&1; then
    echo "ERROR: Downloaded file is not valid JSON"
    rm -f "$ANDROID_DEST.tmp"
    exit 1
fi

PROVIDERS=$(python3 -c "import json; d=json.load(open('$ANDROID_DEST.tmp')); print(len(d))")
echo "Valid JSON — $PROVIDERS providers"

mv "$ANDROID_DEST.tmp" "$ANDROID_DEST"
echo "Updated $ANDROID_DEST"

# Slim to parser-used fields only (drops description and every other field
# ModelsDevApi never reads, ~49% smaller) so a catalog refresh can never
# silently restore the stripped fields.
python3 "$SCRIPT_DIR/slim_models_dev.py" "$ANDROID_DEST"

# The app resolves cross-provider model ids through a precomputed stage-2 index
# (ModelsDevAPI.buildStage2Index). Verify the new catalog still resolves exactly
# as a full per-key scan would, so a catalog update can never silently change
# which entry wins the majority vote.
echo "Verifying stage-2 resolution against the new catalog ..."
python3 "$SCRIPT_DIR/verify_models_dev_resolution.py"

# Show size
SIZE=$(wc -c < "$ANDROID_DEST" | tr -d ' ')
echo "File size: ${SIZE} bytes (Android asset, slimmed)"
