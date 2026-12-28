#!/usr/bin/env bash
set -euo pipefail

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TINYASR_DIR="$ROOT/native/tinyasr"

if [ ! -f "$TINYASR_DIR/Cargo.toml" ]; then
    "$ROOT/scripts/fetch-tinyasr.sh"
fi

if [ -z "${ANDROID_NDK_HOME:-}" ]; then
    printf 'Error: set ANDROID_NDK_HOME to an installed Android NDK directory\n' >&2
    exit 1
fi

case "$(uname -s)" in
    Linux) HOST_TAG=linux-x86_64 ;;
    Darwin) HOST_TAG=darwin-x86_64 ;;
    *)
        printf 'Error: unsupported host %s\n' "$(uname -s)" >&2
        exit 1
        ;;
esac

TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$HOST_TAG"
LINKER="$TOOLCHAIN/bin/aarch64-linux-android26-clang"
AR="$TOOLCHAIN/bin/llvm-ar"

if [ ! -x "$LINKER" ] || [ ! -x "$AR" ]; then
    printf 'Error: ARM64 Android 26 tools were not found in %s\n' "$TOOLCHAIN/bin" >&2
    exit 1
fi

if ! rustup target list --installed | grep -qx aarch64-linux-android; then
    printf 'Error: run rustup target add aarch64-linux-android first\n' >&2
    exit 1
fi

export CARGO_TARGET_DIR=${CARGO_TARGET_DIR:-"$ROOT/build/tinyasr"}
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$LINKER"
export CC_aarch64_linux_android="$LINKER"
export AR_aarch64_linux_android="$AR"

cargo build \
    --manifest-path "$ROOT/native/bridge/Cargo.toml" \
    --release \
    --target aarch64-linux-android

LIBRARY="$CARGO_TARGET_DIR/aarch64-linux-android/release/libtinyasr_dictation_bridge.a"
if [ ! -s "$LIBRARY" ]; then
    printf 'Error: cargo did not produce %s\n' "$LIBRARY" >&2
    exit 1
fi

printf 'TinyASR ARM64 static library: %s\n' "$LIBRARY"
