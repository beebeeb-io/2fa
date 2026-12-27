#!/usr/bin/env bash
# Signs a release build for Google Play. The key and its passwords come from the environment, never from this repository.
#
#   ANDROID_KEYSTORE=path/to/key.jks ANDROID_KEY_ALIAS=alias \
#   ANDROID_KEYSTORE_PASS_FILE=path/to/pass.txt scripts/android-release.sh sign <unsigned .aab or .apk> <out>
#
# The passwords stay in the file; nothing on the command line or in the output shows them.
# Needs a JDK (jarsigner, keytool) and, for an APK, the Android build tools (zipalign, apksigner).
set -euo pipefail

usage() { echo "usage: scripts/android-release.sh sign <unsigned .aab or .apk> <out>" >&2; exit 2; }

need() {
  local missing=()
  [ -n "${ANDROID_KEYSTORE:-}" ] || missing+=(ANDROID_KEYSTORE)
  [ -n "${ANDROID_KEY_ALIAS:-}" ] || missing+=(ANDROID_KEY_ALIAS)
  [ -n "${ANDROID_KEYSTORE_PASS_FILE:-}" ] || missing+=(ANDROID_KEYSTORE_PASS_FILE)
  if [ "${#missing[@]}" -gt 0 ]; then
    echo "missing environment: ${missing[*]}" >&2
    exit 2
  fi
  [ -f "$ANDROID_KEYSTORE" ] || { echo "no keystore at ANDROID_KEYSTORE" >&2; exit 2; }
  [ -f "$ANDROID_KEYSTORE_PASS_FILE" ] || { echo "no password file at ANDROID_KEYSTORE_PASS_FILE" >&2; exit 2; }
}

[ "${1:-}" = "sign" ] || usage
[ "$#" -eq 3 ] || usage
IN="$2"
OUT="$3"

need

[ -f "$IN" ] || { echo "no input file: $IN" >&2; exit 2; }

case "$IN" in
  *.aab|*.apk) ;;
  *) echo "input must be an .aab or .apk" >&2; exit 2 ;;
esac

case "$IN" in
  *.aab)
    jarsigner \
      -keystore "$ANDROID_KEYSTORE" \
      -storepass:file "$ANDROID_KEYSTORE_PASS_FILE" \
      -keypass:file "$ANDROID_KEYSTORE_PASS_FILE" \
      -sigalg SHA256withRSA -digestalg SHA-256 \
      -signedjar "$OUT" "$IN" "$ANDROID_KEY_ALIAS"
    jarsigner -verify "$OUT" >/dev/null || { echo "jarsigner did not verify" >&2; exit 1; }
    keytool -printcert -jarfile "$OUT" | grep -m1 'SHA256:' | sed 's/^[[:space:]]*//; s/SHA256:/SHA-256:/'
    ;;
  *.apk)
    TMP="$(mktemp -t release-aligned-XXXXXX.apk)"
    trap 'rm -f "$TMP"' EXIT
    zipalign -f -p 4 "$IN" "$TMP"
    apksigner sign \
      --ks "$ANDROID_KEYSTORE" \
      --ks-key-alias "$ANDROID_KEY_ALIAS" \
      --ks-pass "file:$ANDROID_KEYSTORE_PASS_FILE" \
      --key-pass "file:$ANDROID_KEYSTORE_PASS_FILE" \
      --out "$OUT" "$TMP"
    apksigner verify --print-certs "$OUT" >/dev/null || { echo "apksigner did not verify" >&2; exit 1; }
    apksigner verify --print-certs "$OUT" | grep -m1 'certificate SHA-256 digest:' | sed 's/^.*digest:[[:space:]]*/SHA-256: /'
    ;;
esac
