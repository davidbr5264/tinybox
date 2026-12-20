#!/usr/bin/env bash
# Fetches the microG APKs that get bundled into TinyBox and writes the manifest the app reads.
#
#   scripts/fetch-microg.sh [output-dir]        (default: app/src/main/assets/microg)
#
# Needs: gh (GitHub CLI, authenticated: set GH_TOKEN), sha256sum, and the Android SDK
# build-tools (aapt2) via ANDROID_HOME / ANDROID_SDK_ROOT.
#
# Optional environment:
#   MICROG_GMS_TAG      GmsCore release tag to use (default: latest). Pin this for reproducible builds.
#   MICROG_STORE_TAG    FakeStore release tag, used only if the GmsCore release has no companion APK.
#   MICROG_VARIANT      "standard" (default) or "hw". microG publishes a "-hw" build for Huawei
#                       phones on the stock OS (it drops the system-only location-provider services
#                       and adds Huawei AppGallery glue). Try standard first; switch if it misbehaves.
#   MICROG_CERT_SHA256  Every APK must be signed by a certificate with this SHA-256 digest (hex,
#                       colons optional). Defaults to the NOGAPPS Project key that signs microG's
#                       releases (verified against v0.3.18.252432); set to "none" to disable. This is
#                       what stops a tampered release asset from being bundled.
#   MICROG_GMS_REPO / MICROG_STORE_REPO   override the source repositories.
#
# The output directory is only touched once everything has been downloaded and verified, so a
# failed run never leaves a half-built bundle behind.
set -euo pipefail

OUT="${1:-app/src/main/assets/microg}"
GMS_REPO="${MICROG_GMS_REPO:-microg/GmsCore}"
STORE_REPO="${MICROG_STORE_REPO:-microg/FakeStore}"
GMS_TAG="${MICROG_GMS_TAG:-}"
STORE_TAG="${MICROG_STORE_TAG:-}"
VARIANT="${MICROG_VARIANT:-standard}"
DEFAULT_CERT="9bd06727e62796c0130eb6dab39b73157451582cbd138e86c468acc395d14165"
CERT_PIN="$(printf '%s' "${MICROG_CERT_SHA256:-$DEFAULT_CERT}" | tr -d ':' | tr 'A-F' 'a-f')"
[[ "$CERT_PIN" != "none" ]] || CERT_PIN=""

case "$VARIANT" in
  standard) SUFFIX="" ;;
  hw)       SUFFIX="-hw" ;;
  *) echo "fetch-microg: MICROG_VARIANT must be 'standard' or 'hw'" >&2; exit 1 ;;
esac

fail() { echo "fetch-microg: $*" >&2; exit 1; }
need() { command -v "$1" >/dev/null 2>&1 || fail "required tool not found: $1"; }

need gh
need sha256sum
need unzip
need openssl

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
latest_tool() { # name -> newest build-tools copy, or empty
  ls -d "$SDK"/build-tools/*/"$1" 2>/dev/null | sort -V | tail -n 1 || true
}
AAPT2="$(latest_tool aapt2)"
[[ -n "$AAPT2" && -x "$AAPT2" ]] || fail "aapt2 not found (set ANDROID_HOME to an SDK with build-tools)"

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
DL="$TMP/dl"; STAGE="$TMP/stage"
mkdir -p "$DL" "$STAGE"

download() { # repo tag pattern
  local args=(--repo "$1" --pattern "$3" --dir "$DL" --clobber)
  if [[ -n "$2" ]]; then gh release download "$2" "${args[@]}"; else gh release download "${args[@]}"; fi
}

pick() { # regex -> newest matching file name in $DL (empty if none)
  { ls "$DL" | grep -E "$1" | sort -V | tail -n 1; } || true
}

badging_field() { # apk sed-expression
  "$AAPT2" dump badging "$1" | sed -n "$2"
}

cert_digests() { # apksigner output on stdin -> every signer certificate SHA-256, lowercase hex, one per line
  # apksigner prints "Signer #1 certificate SHA-256 digest: ..." for one signer, but newer versions
  # print "Signer (minSdkVersion=..., maxSdkVersion=...) certificate SHA-256 digest: ..." instead.
  grep -oiE 'certificate SHA-256 digest: *[0-9a-f:]+' | sed -E 's/.*: *//' | tr -d ':' | tr 'A-F' 'a-f' | sort -u || true
}

v1_cert_digest() { # apk -> SHA-256 of the certificate in its v1 (JAR) signature block, if any
  local block
  block="$(unzip -Z1 "$1" 2>/dev/null | grep -E '^META-INF/[^/]+\.(RSA|DSA|EC)$' | head -n 1 || true)"
  [[ -n "$block" ]] || return 0
  unzip -p "$1" "$block" | openssl pkcs7 -inform DER -print_certs 2>/dev/null \
    | openssl x509 -outform DER 2>/dev/null | sha256sum | cut -d' ' -f1
}

verify_cert() { # apk
  [[ -n "$CERT_PIN" ]] || return 0
  local apksigner out digests
  apksigner="$(latest_tool apksigner)"
  [[ -n "$apksigner" && -x "$apksigner" ]] || fail "certificate pinning is on but apksigner was not found"
  # apksigner is what proves the signature is valid; a non-zero exit means it is not.
  out="$("$apksigner" verify --print-certs "$1" 2>&1)" \
    || fail "apksigner rejected $(basename "$1"): $(printf '%s' "$out" | head -c 600)"
  digests="$(printf '%s\n' "$out" | cert_digests)"
  # Some apksigner versions print no digest line; the signature is already verified above, so
  # read the certificate out of the v1 signature block instead.
  [[ -n "$digests" ]] || digests="$(v1_cert_digest "$1")"
  grep -qx "$CERT_PIN" <<<"$digests" \
    || fail "$(basename "$1") is not signed by the pinned certificate. Found: ${digests:-none}. apksigner said: $(printf '%s' "$out" | head -c 400)"
}

# --- download -------------------------------------------------------------------------------
echo "Fetching GmsCore ($VARIANT) from $GMS_REPO ${GMS_TAG:-(latest)}"
download "$GMS_REPO" "$GMS_TAG" 'com.google.android.gms-*.apk'
GMS_FILE="$(pick "^com\.google\.android\.gms-[0-9]+${SUFFIX}\.apk\$")"
[[ -n "$GMS_FILE" ]] || fail "no com.google.android.gms-<version>${SUFFIX}.apk in the release; found: $(ls "$DL" | tr '\n' ' ')"

# Newer GmsCore releases ship the companion too; older setups used the separate FakeStore repo.
download "$GMS_REPO" "$GMS_TAG" 'com.android.vending-*.apk' 2>/dev/null || true
VEND_FILE="$(pick "^com\.android\.vending-[0-9]+${SUFFIX}\.apk\$")"
if [[ -z "$VEND_FILE" ]]; then
  echo "No companion APK in the GmsCore release; trying $STORE_REPO ${STORE_TAG:-(latest)}"
  download "$STORE_REPO" "$STORE_TAG" 'com.android.vending-*.apk' 2>/dev/null || true
  VEND_FILE="$(pick "^com\.android\.vending-[0-9]+${SUFFIX}\.apk\$")"
fi
[[ -n "$VEND_FILE" ]] || echo "::warning::No microG companion (com.android.vending) APK found; bundling GmsCore only." >&2

# --- verify + describe ------------------------------------------------------------------------
{
  echo "# Generated by scripts/fetch-microg.sh on $(date -u +%Y-%m-%dT%H:%M:%SZ). Do not edit."
  echo "# role|file|sha256|size|package|versionCode|versionName"
} > "$STAGE/manifest.txt"

add() { # role file expected-package
  local role="$1" file="$2" expect="$3" path="$DL/$2" pkg code name sha size
  verify_cert "$path"
  pkg="$(badging_field "$path" "s/^package: name='\([^']*\)'.*/\1/p")"
  code="$(badging_field "$path" "s/^package:.* versionCode='\([0-9]*\)'.*/\1/p")"
  name="$(badging_field "$path" "s/^package:.* versionName='\([^']*\)'.*/\1/p" | tr -d '|')"
  [[ "$pkg" == "$expect" ]] || fail "$file declares package '$pkg', expected '$expect'"
  [[ -n "$code" ]] || fail "could not read versionCode from $file"
  sha="$(sha256sum "$path" | cut -d' ' -f1)"
  size="$(stat -c%s "$path")"
  cp "$path" "$STAGE/$file"
  echo "$role|$file|$sha|$size|$pkg|$code|$name" >> "$STAGE/manifest.txt"
  echo "  $role: $file  $pkg  v$name ($code)  $((size / 1024)) KB"
}

echo "Verifying:"
add gms "$GMS_FILE" com.google.android.gms
[[ -z "$VEND_FILE" ]] || add vending "$VEND_FILE" com.android.vending

# --- publish into the assets folder (only now) -------------------------------------------------
mkdir -p "$OUT"
rm -f "$OUT"/*.apk "$OUT"/manifest.txt
cp "$STAGE"/*.apk "$STAGE/manifest.txt" "$OUT"/
echo "microG bundle written to $OUT"

if [[ -n "${GITHUB_STEP_SUMMARY:-}" ]]; then
  {
    echo "### Bundled microG"
    echo '```'
    grep -v '^#' "$OUT/manifest.txt" | cut -d'|' -f1,2,5,7
    echo '```'
    [[ -n "$CERT_PIN" ]] || echo "_Certificate pinning is OFF (MICROG_CERT_SHA256=none)._"
  } >> "$GITHUB_STEP_SUMMARY"
fi
