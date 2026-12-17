#!/bin/bash
# Offline rebuild from the recorded M8 takes. Does not touch an emulator or run Gradle.
set -euo pipefail
cd "$(dirname "$0")/../.."
promo=tools/promo
work="$promo/.work"
mkdir -p "$work" dist
for name in demo macro fusion prism fx storm flight orbit; do
    take="$promo/raw_$name.mp4"
    if [[ ! -s "$take" ]]; then
        echo "Missing original take: $take" >&2
        exit 1
    fi
done
python3 "$promo/make_audio.py"
# Use the synchronous AVFoundation APIs available on both macOS 13 and newer SDKs.
swiftc -O -suppress-warnings "$promo/compose_promo.swift" -o "$work/compose"
swiftc -O -suppress-warnings "$promo/verify.swift" -o "$work/verify"
"$work/compose"
"$work/verify"
