#!/usr/bin/env bash
# Builds what the Android app needs from https://github.com/beebeeb-io/core: the native library and its functions in Kotlin.
# Both land in build/core-src, where android/gradle.properties looks for them (beebeeb.core.dir).
#
#   scripts/build-android-core.sh                        core at the revision in CORE_REV
#   BEEBEEB_CORE_SRC=../core scripts/build-android-core.sh   your own checkout; build with -Pbeebeeb.core.dir=<that folder, absolute>
#
# Needs Rust (rustup), cargo-ndk and an Android NDK (ANDROID_NDK_HOME).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"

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
(cd "$SRC" && BEEBEEB_OTP=1 CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="--cfg aes_armv8 --cfg polyval_armv8" bash build-android.sh)

grep -rq 'class OtpVault' "$SRC/bindings/kotlin" || { echo "this revision of core has no functions for two-factor codes" >&2; exit 1; }
echo "done: $SRC"
