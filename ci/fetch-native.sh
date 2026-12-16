#!/usr/bin/env bash
# Fetch an exact upstream dependency; no native binary is checked into this source repository.
set -euo pipefail
URL=https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.1/sherpa-onnx-static-link-onnxruntime-2.0.1.aar
SHA256=07e042d97f3a6bd5b7fe74d4eef0513dc01a714b16c15a903250095aba43a575
DEST=genie/libs/sherpa-onnx-2.0.1-arm64.aar
TEMP=$(mktemp -d)
trap 'rm -rf "$TEMP"' EXIT
curl --fail --location --silent --show-error --retry 2 "$URL" -o "$TEMP/upstream.aar"
printf '%s  %s\n' "$SHA256" "$TEMP/upstream.aar" | sha256sum --check --status || {
  echo 'Upstream speech-library digest mismatch' >&2; exit 1;
}
mkdir -p genie/libs
# Keep upstream packaging intact. The app's arm64-v8a filter selects the same native payload as before.
cp "$TEMP/upstream.aar" "$DEST"
printf 'Verified sherpa-onnx v2.0.1 dependency: %s\n' "$SHA256"
