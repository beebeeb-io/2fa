#!/usr/bin/env bash
# Builds what the iPhone app needs from https://github.com/beebeeb-io/core and puts it in build/core as a Swift package:
#   build/core/BeebeebCore.xcframework   the library (iPhone and simulator)
#   build/core/BeebeebCore.swift         its functions in Swift
#   build/core/Package.swift             module BeebeebCore, used by the app, its extensions and the account kit
#
#   scripts/build-apple.sh                              core at the revision in CORE_REV
#   BEEBEEB_CORE_SRC=../core scripts/build-apple.sh     your own checkout of core, as it is
#
# Needs a Mac with Xcode and Rust (rustup).
set -euo pipefail

[ "$(uname -s)" = "Darwin" ] || { echo "build-apple.sh needs macOS with Xcode" >&2; exit 1; }
command -v xcodebuild >/dev/null || { echo "xcodebuild not found (install Xcode)" >&2; exit 1; }
command -v cargo >/dev/null || { echo "cargo not found (install Rust from https://rustup.rs)" >&2; exit 1; }

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/build/core"

if [ -n "${BEEBEEB_CORE_SRC:-}" ]; then
  SRC="$(cd "$BEEBEEB_CORE_SRC" && pwd)"
else
  SRC="$ROOT/build/core-src"
  REV="$(tr -d '[:space:]' < "$ROOT/CORE_REV")"
  [ -n "$REV" ] || { echo "CORE_REV is empty" >&2; exit 1; }
  if [ ! -d "$SRC/.git" ]; then
    git init -q "$SRC"
    git -C "$SRC" remote add origin "${BEEBEEB_CORE_GIT:-https://github.com/beebeeb-io/core.git}"
  fi
  git -C "$SRC" fetch -q --depth 1 origin "$REV"
  git -C "$SRC" checkout -q --detach --force FETCH_HEAD
fi

echo "core: $(git -C "$SRC" rev-parse HEAD 2>/dev/null || echo unknown) in $SRC"
# The processor's own AES and GHASH instructions for the ciphers; without these two switches they run in software.
CIPHERS="--cfg aes_armv8 --cfg polyval_armv8"
(cd "$SRC" && BEEBEEB_OTP=1 IPHONEOS_DEPLOYMENT_TARGET=26.2 \
  CARGO_TARGET_AARCH64_APPLE_IOS_RUSTFLAGS="$CIPHERS" CARGO_TARGET_AARCH64_APPLE_IOS_SIM_RUSTFLAGS="$CIPHERS" bash build-ios.sh)

grep -q 'class OtpVault' "$SRC/BeebeebCore.swift" || { echo "this revision of core has no functions for two-factor codes" >&2; exit 1; }

mkdir -p "$OUT"
rm -rf "$OUT/BeebeebCore.xcframework"
cp -R "$SRC/BeebeebCore.xcframework" "$OUT/BeebeebCore.xcframework"
cp "$SRC/BeebeebCore.swift" "$OUT/BeebeebCore.swift"

cat > "$OUT/Package.swift" <<'PACKAGE'
// swift-tools-version: 6.0
// Written by scripts/build-apple.sh.
import PackageDescription

let package = Package(
    name: "BeebeebCore",
    platforms: [.iOS("26.2")],
    products: [.library(name: "BeebeebCore", targets: ["BeebeebCore"])],
    targets: [
        .binaryTarget(name: "beebeeb_uniffiFFI", path: "BeebeebCore.xcframework"),
        .target(
            name: "BeebeebCore",
            dependencies: ["beebeeb_uniffiFFI"],
            path: ".",
            exclude: ["BeebeebCore.xcframework"],
            sources: ["BeebeebCore.swift"],
            linkerSettings: [.linkedLibrary("c++"), .linkedFramework("Security"), .linkedFramework("SystemConfiguration")]
        ),
    ],
    swiftLanguageModes: [.v5]
)
PACKAGE

echo "done: $OUT"
