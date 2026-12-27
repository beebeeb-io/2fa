#!/usr/bin/env bash
# Turns this checkout into an App Store / TestFlight build (prod) or a development .ipa for a phone (test).
#
#   scripts/ios-release.sh archive|export|upload [--unsigned] [--variant prod|test]     (default variant: prod)
#
#   archive   Release archive at build/release/<variant>/Beebeeb2FA.xcarchive (dSYMs kept inside it).
#             Refuses unless CORE_REV is a hash of 40 characters; build/core must be built from it.
#             Build number = 140 + `git rev-list --count HEAD`; MARKETING_VERSION comes from ios/project.yml.
#             --unsigned passes CODE_SIGNING_ALLOWED=NO: a compile-and-package check, not exportable.
#   export    .ipa at build/release/<variant>/export/, with ios/ExportOptions-appstore.plist (prod) or
#             ios/ExportOptions-development.plist (test).
#   upload    prod only. Refuses unless BB_IOS_UPLOAD_OK=1 and ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_PATH are set.
#             Prints the build number and the result, nothing else. The key values are never printed.
#
# It builds, packages and (on an explicit go) uploads. It never installs or launches an app, never talks to an
# API and never reads the codes, so it cannot touch anyone's real 2FA codes.
set -euo pipefail

usage() { sed -n '4p' "$0" | sed 's/^# *//' >&2; exit 2; }

CMD="${1:-}"; [ $# -gt 0 ] && shift
VARIANT=prod; UNSIGNED=0
while [ $# -gt 0 ]; do
  case "$1" in
    --unsigned) UNSIGNED=1 ;;
    --variant) VARIANT="${2:-}"; shift ;;
    --variant=*) VARIANT="${1#--variant=}" ;;
    *) usage ;;
  esac
  shift
done
case "$CMD" in archive|export|upload) ;; *) usage ;; esac
case "$VARIANT" in prod|test) ;; *) echo "--variant must be prod or test, got '$VARIANT'" >&2; exit 2 ;; esac

ROOT="$(cd "$(dirname "$0")/.." && pwd -P)"
OUT="$ROOT/build/release/$VARIANT"
ARCHIVE="$OUT/Beebeeb2FA.xcarchive"
EXPORT="$OUT/export"

# The App Store Connect API key, for the upload only: signing uses the account in Xcode's settings. Only whether each is set is ever reported.
asc_missing() {
  local m=""
  [ -n "${ASC_KEY_ID:-}" ] || m="$m ASC_KEY_ID"
  [ -n "${ASC_ISSUER_ID:-}" ] || m="$m ASC_ISSUER_ID"
  [ -n "${ASC_KEY_PATH:-}" ] || m="$m ASC_KEY_PATH"
  echo "${m# }"
}

# Runs a command with its output in a log file, so the exit status is the command's own and nothing it prints
# (paths, ids) reaches the terminal. Shows the error lines when it fails.
run_logged() {
  local log="$1"; shift
  local rc=0
  "$@" >"$log" 2>&1 || rc=$?
  if [ "$rc" -ne 0 ]; then
    grep -E "error:|ERROR|\*\* .* FAILED \*\*" "$log" | head -20 >&2 || true
    echo "failed (exit $rc); full log: $log" >&2
  fi
  return "$rc"
}

archive_build_number() {
  /usr/libexec/PlistBuddy -c 'Print :ApplicationProperties:CFBundleVersion' "$ARCHIVE/Info.plist" 2>/dev/null
}

do_archive() {
  command -v xcodegen >/dev/null || { echo "xcodegen not installed" >&2; exit 1; }
  [ -f "$ROOT/CORE_REV" ] || { echo "CORE_REV is missing" >&2; exit 1; }
  local core_rev; core_rev="$(tr -d '[:space:]' < "$ROOT/CORE_REV")"
  [[ "$core_rev" =~ ^[0-9a-f]{40}$ ]] || { echo "CORE_REV is not a hash of 40 characters: '$core_rev'" >&2; exit 1; }
  local swift="$ROOT/build/core/BeebeebCore.swift"
  if [ ! -d "$ROOT/build/core/BeebeebCore.xcframework" ] || [ ! -f "$swift" ]; then
    echo "missing build/core (xcframework + swift bindings): run scripts/build-apple.sh" >&2; exit 1
  fi
  # Same rule as scripts/build-apple.sh: a core source newer than the generated Swift means the bindings no
  # longer match the core. A release must never ship that.
  local stale=""
  if [ -d "$ROOT/build/core-src" ]; then
    stale="$(find "$ROOT/build/core-src" -name '*.rs' -not -path '*/target/*' -newer "$swift" | head -3)"
  fi
  if [ -n "$stale" ]; then
    echo "stale bindings: build/core is older than these core sources; run scripts/build-apple.sh" >&2
    echo "$stale" >&2; exit 1
  fi
  # A signed archive is a release candidate: its build number must name exactly one commit.
  if [ "$UNSIGNED" -eq 0 ] && [ -n "$(git -C "$ROOT" status --porcelain --untracked-files=no)" ]; then
    echo "uncommitted changes: commit first, the build number comes from the commit count" >&2; exit 1
  fi
  # App Store Connect takes a build number once, and the first ones were used before this history began: hence 140.
  local build; build=$((140 + $(git -C "$ROOT" rev-list --count HEAD)))
  local args=(
    -project BeebeebTwoFactor.xcodeproj -scheme BeebeebTwoFactor -configuration Release
    -destination "generic/platform=iOS"
    -archivePath "$ARCHIVE" -derivedDataPath "$OUT/derived"
    "TWOFA_VARIANT=$VARIANT" "CURRENT_PROJECT_VERSION=$build"
    "DEBUG_INFORMATION_FORMAT=dwarf-with-dsym"
  )
  if [ "$UNSIGNED" -eq 1 ]; then
    args+=("CODE_SIGNING_ALLOWED=NO")
  else
    args+=(-allowProvisioningUpdates)
  fi
  mkdir -p "$OUT"; rm -rf "$ARCHIVE"
  (cd "$ROOT/ios" && run_logged "$OUT/xcodegen.log" xcodegen) || exit 1
  (cd "$ROOT/ios" && run_logged "$OUT/archive.log" xcodebuild archive "${args[@]}") || exit 1
  [ -d "$ARCHIVE/dSYMs" ] && [ -n "$(ls -A "$ARCHIVE/dSYMs")" ] || { echo "archive has no dSYMs: $ARCHIVE" >&2; exit 1; }
  local got; got="$(archive_build_number)"
  [ "$got" = "$build" ] || { echo "archive build number is '$got', expected $build" >&2; exit 1; }
  local version; version="$(/usr/libexec/PlistBuddy -c 'Print :ApplicationProperties:CFBundleShortVersionString' "$ARCHIVE/Info.plist")"
  echo "archived $VARIANT $version ($build)$([ "$UNSIGNED" -eq 1 ] && echo ' unsigned'): ${ARCHIVE#"$ROOT"/}"
}

do_export() {
  [ "$UNSIGNED" -eq 0 ] || { echo "an unsigned archive cannot be exported; archive without --unsigned" >&2; exit 1; }
  [ -d "$ARCHIVE" ] || { echo "no archive at ${ARCHIVE#"$ROOT"/}: run 'archive --variant $VARIANT' first" >&2; exit 1; }
  local plist="$ROOT/ios/ExportOptions-appstore.plist"
  [ "$VARIANT" = prod ] || plist="$ROOT/ios/ExportOptions-development.plist"
  [ -f "$plist" ] || { echo "missing ${plist#"$ROOT"/}" >&2; exit 1; }
  local args=(-exportArchive -archivePath "$ARCHIVE" -exportPath "$EXPORT" -exportOptionsPlist "$plist" -allowProvisioningUpdates)
  rm -rf "$EXPORT"
  run_logged "$OUT/export.log" xcodebuild "${args[@]}" || exit 1
  local ipa; ipa="$(find "$EXPORT" -maxdepth 1 -name '*.ipa' | head -1)"
  [ -n "$ipa" ] || { echo "export made no .ipa; see $OUT/export.log" >&2; exit 1; }
  echo "exported $VARIANT ($(archive_build_number)): ${ipa#"$ROOT"/}"
}

do_upload() {
  # The gate comes first: without the go and the key, nothing else is looked at.
  local missing; missing="$(asc_missing)"
  if [ "${BB_IOS_UPLOAD_OK:-}" != 1 ] || [ -n "$missing" ]; then
    echo "upload refused: needs BB_IOS_UPLOAD_OK=1 and ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_PATH" >&2; exit 1
  fi
  [ "$VARIANT" = prod ] || { echo "upload refused: only the prod variant goes to App Store Connect" >&2; exit 1; }
  [ -f "$ASC_KEY_PATH" ] || { echo "upload refused: ASC_KEY_PATH is not a file" >&2; exit 1; }
  local ipa; ipa="$(find "$EXPORT" -maxdepth 1 -name '*.ipa' 2>/dev/null | head -1)"
  [ -n "$ipa" ] || { echo "no .ipa in ${EXPORT#"$ROOT"/}: run 'export --variant prod' first" >&2; exit 1; }
  local build; build="$(archive_build_number)"
  local rc=0
  # The log stays in build/release/ (never committed); altool gets the key by path, not by value.
  xcrun altool --upload-app -f "$ipa" -t ios --api-key "$ASC_KEY_ID" --api-issuer "$ASC_ISSUER_ID" \
    --p8-file-path "$ASC_KEY_PATH" >"$OUT/upload.log" 2>&1 || rc=$?
  # altool can exit 0 on a rejected upload, and prints log lines holding "ERROR" or "error:" on a good one; its own
  # verdict decides: "UPLOAD SUCCEEDED" and no "UPLOAD FAILED" (an old altool without the verdict: exit 0, no error line).
  local ok=0
  if grep -q "UPLOAD SUCCEEDED" "$OUT/upload.log"; then
    grep -q "UPLOAD FAILED" "$OUT/upload.log" || ok=1
  elif [ "$rc" -eq 0 ] && ! grep -qE "ERROR|error:|UPLOAD FAILED" "$OUT/upload.log"; then
    ok=1
  fi
  if [ "$ok" = 1 ]; then
    echo "build $build: uploaded"
  else
    echo "build $build: upload failed (log: ${OUT#"$ROOT"/}/upload.log)" >&2; exit 1
  fi
}

case "$CMD" in
  archive) do_archive ;;
  export) do_export ;;
  upload) do_upload ;;
esac
