#!/usr/bin/env bash
set -euo pipefail

abi="${1:-}"
if [[ -z "$abi" || -z "${NDK_HOME:-}" ]]; then
    echo "usage: NDK_HOME=<Android NDK> $0 <abi>" >&2
    exit 2
fi

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
hev="$root/android/hev-socks5-tunnel"
out="$root/android/app/src/main/jniLibs"
build="${RUNNER_TEMP:-/tmp}/aet66-hev-build"
licenses="$root/android/app/src/main/assets/LICENSES"

mkdir -p "$licenses"
cp "$root/LICENSE" "$licenses/Aet66-LICENSE.txt"
cp "$hev/LICENSE" "$licenses/hev-socks5-tunnel-LICENSE.txt"
for source in "$hev"/third-part/*/LICENSE* "$hev"/src/core/LICENSE*; do
    [[ -f "$source" ]] || continue
    parent="$(basename "$(dirname "$source")")"
    cp "$source" "$licenses/${parent}-$(basename "$source")"
done

"$NDK_HOME/ndk-build" \
    NDK_PROJECT_PATH="$hev" \
    APP_BUILD_SCRIPT="$hev/Android.mk" \
    APP_ABI="$abi" \
    APP_PLATFORM=android-29 \
    APP_MODULES=hev-socks5-tunnel \
    NDK_LIBS_OUT="$out" \
    NDK_OUT="$build" \
    "APP_CFLAGS=-O3 -DPKGNAME=io/aet66/android -DCLSNAME=TunBridge"
