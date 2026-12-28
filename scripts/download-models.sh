#!/usr/bin/env bash
set -euo pipefail

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
MODEL_DIR="$ROOT/app/src/main/assets/models"
COMMIT=${TINYASR_COMMIT:-"39021c5372df3d311c9968583c60331e03ab097b"}
BASE_URL=${TINYASR_MODEL_BASE_URL:-"https://raw.githubusercontent.com/dkaraush/tinyasr/$COMMIT/models"}

for command in curl gzip sha256sum; do
    if ! command -v "$command" >/dev/null 2>&1; then
        printf 'Error: %s is required\n' "$command" >&2
        exit 1
    fi
done

mkdir -p "$MODEL_DIR"
TMP_DIR=$(mktemp -d "$MODEL_DIR/.download.XXXXXX")
trap 'rm -rf "$TMP_DIR"' EXIT

fetch_model() {
    local name=$1
    local expected=$2

    if [ -f "$MODEL_DIR/$name" ] &&
        (cd "$MODEL_DIR" && printf '%s  %s\n' "$expected" "$name" | sha256sum -c --status); then
        printf '%s is already downloaded\n' "$name"
        return
    fi

    printf 'Downloading %s\n' "$name"
    curl -fL --retry 3 "$BASE_URL/$name.gz" -o "$TMP_DIR/$name.gz"
    gzip -t "$TMP_DIR/$name.gz"
    gzip -dc "$TMP_DIR/$name.gz" > "$TMP_DIR/$name"

    if ! (cd "$TMP_DIR" && printf '%s  %s\n' "$expected" "$name" | sha256sum -c --status); then
        printf 'Error: checksum mismatch for %s\n' "$name" >&2
        exit 1
    fi

    mv "$TMP_DIR/$name" "$MODEL_DIR/$name"
}

fetch_model be.tzf 9a7deed4e0a6d5e9a6c700b4f50a450fccd0866c13aebea8cd6600aca3491e40
fetch_model en-ru-uk.tzf 78ab8bfdf294829dcc804ec9403283bb9ce4e69483ea59812c49ea5934b7ee69
fetch_model silero_vad.onnx f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31

printf 'Models are ready in %s\n' "$MODEL_DIR"
