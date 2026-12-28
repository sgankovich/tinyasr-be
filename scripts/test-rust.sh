#!/usr/bin/env bash
set -euo pipefail

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)

if [ ! -f "$ROOT/native/tinyasr/Cargo.toml" ]; then
    "$ROOT/scripts/fetch-tinyasr.sh"
fi

cargo test --manifest-path "$ROOT/native/bridge/Cargo.toml"
