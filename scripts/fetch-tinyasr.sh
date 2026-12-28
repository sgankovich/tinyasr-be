#!/usr/bin/env bash
set -euo pipefail

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TARGET="$ROOT/native/tinyasr"
REPOSITORY=${TINYASR_REPOSITORY:-"https://github.com/dkaraush/tinyasr.git"}
COMMIT=${TINYASR_COMMIT:-"39021c5372df3d311c9968583c60331e03ab097b"}

if [ -e "$TARGET" ] && [ ! -d "$TARGET/.git" ]; then
    printf 'Error: %s exists and is not a git checkout\n' "$TARGET" >&2
    exit 1
fi

if [ ! -d "$TARGET/.git" ]; then
    mkdir -p "$(dirname -- "$TARGET")"
    git init -q "$TARGET"
    git -C "$TARGET" remote add origin "$REPOSITORY"
    git -C "$TARGET" sparse-checkout init --cone
    git -C "$TARGET" sparse-checkout set src include
fi

CURRENT=$(git -C "$TARGET" rev-parse HEAD 2>/dev/null || true)
if [ "$CURRENT" != "$COMMIT" ]; then
    git -C "$TARGET" fetch --depth 1 origin "$COMMIT"
    git -C "$TARGET" checkout --detach FETCH_HEAD
fi

printf 'TinyASR %s is ready in %s\n' "$COMMIT" "$TARGET"
