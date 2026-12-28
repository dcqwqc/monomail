#!/usr/bin/env bash
set -euo pipefail
umask 077
test "$#" -eq 2 || { printf 'Usage: %s UNSIGNED_APK OUTPUT_APK\n' "$0" >&2; exit 2; }
input=$(realpath "$1")
output=$(realpath -m "$2")
keys="${MONOMAIL_SIGNING_DIR:-$HOME/.local/share/android-signing/monomail-maintained}"

resolve_build_tools() {
    if [[ -n "${ANDROID_BUILD_TOOLS_DIR:-}" ]]; then
        printf '%s\n' "$ANDROID_BUILD_TOOLS_DIR"
        return 0
    fi
    local sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
    test -n "$sdk" || { echo 'Set ANDROID_HOME or ANDROID_BUILD_TOOLS_DIR' >&2; exit 1; }
    local candidate
    while IFS= read -r candidate; do
        if [[ -x "$candidate/aapt2" && -x "$candidate/apksigner" && -x "$candidate/zipalign" ]]; then
            printf '%s\n' "$candidate"
            return 0
        fi
    done < <(find "$sdk/build-tools" -mindepth 1 -maxdepth 1 -type d 2>/dev/null | sort -Vr)
    echo "No Android build-tools directory with aapt2, apksigner, and zipalign found under $sdk/build-tools" >&2
    exit 1
}

tools=$(resolve_build_tools)
test -f "$input"
test ! -e "$output"
test -f "$keys/release.p12"
test -f "$keys/password.cred"
expected=$(cat "$keys/certificate.sha256")
[[ "$expected" =~ ^[a-f0-9]{64}$ ]]
badging=$("$tools/aapt2" dump badging "$input")
grep -q "^package: name='de.qwqc.monomail'" <<< "$badging"
if grep -q '^application-debuggable' <<< "$badging"; then
    echo 'Refusing debuggable APK' >&2
    exit 1
fi
if "$tools/apksigner" verify "$input" >/dev/null 2>&1; then
    echo 'Refusing already signed APK' >&2
    exit 1
fi
mkdir -p "$(dirname "$output")"
tmp=$(mktemp -d "$(dirname "$output")/.monomail-sign.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
"$tools/zipalign" -P 16 -f 4 "$input" "$tmp/aligned.apk"
systemd-creds decrypt --user --name=monomail-keystore-password "$keys/password.cred" - | "$tools/apksigner" sign --ks "$keys/release.p12" --ks-key-alias monomail-release --ks-pass stdin --out "$tmp/signed.apk" "$tmp/aligned.apk"
verification=$("$tools/apksigner" verify --verbose --print-certs "$tmp/signed.apk")
printf '%s\n' "$verification"
actual=$(printf '%s\n' "$verification" | sed -n 's/^.*certificate SHA-256 digest: //p' | sort -u)
test "$actual" = "$expected"
"$tools/zipalign" -c -P 16 4 "$tmp/signed.apk"
ln "$tmp/signed.apk" "$output"
sha256sum "$output"
