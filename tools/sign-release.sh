#!/bin/sh
set -eu

project=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
cd "$project"
signing=${HALOKIDS_SIGNING_DIR:-"$HOME/Library/Application Support/HaloKids/Signing"}
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
if [ -z "$sdk" ] && [ -r local.properties ]; then
    sdk=$(sed -n 's/^sdk.dir=//p' local.properties)
fi
tools="$sdk/build-tools/36.0.0"
if [ -x .local/jdk17/bin/java ]; then
    JAVA_HOME="$project/.local/jdk17"
    export JAVA_HOME
fi
[ -x "$tools/apksigner" ] || { printf '%s\n' 'Install Android SDK Build Tools 36.0.0.' >&2; exit 1; }
[ -r "$signing/halokids-release.p12" ] && [ -r "$signing/keystore.pass" ] || {
    printf '%s\n' 'HaloKids release signing files are missing.' >&2
    exit 1
}

unsigned=app/build/outputs/apk/release/app-release-unsigned.apk
[ -r "$unsigned" ] || { printf '%s\n' 'Run :app:assembleRelease first.' >&2; exit 1; }
metadata=$("$tools/aapt2" dump badging "$unsigned" | sed -n '/^package: /p')
case "$metadata" in
    "package: name='studio.halohome.halokids' "*) ;;
    *) printf '%s\n' 'Unexpected APK package ID.' >&2; exit 1 ;;
esac
version=$(printf '%s\n' "$metadata" | sed -n "s/.*versionName='\\([0-9][0-9]*\\.[0-9][0-9]*\\.[0-9][0-9]*\\)'.*/\\1/p")
[ -n "$version" ] || { printf '%s\n' 'Expected a numeric major.minor.patch version.' >&2; exit 1; }

umask 077
output=build/local-release
mkdir -p "$output"
name="HaloKids-$version.apk"
[ ! -e "$output/$name" ] || { printf '%s\n' "$output/$name already exists." >&2; exit 1; }
work=$(mktemp -d "$output/.sign.XXXXXXXX")
trap 'rm -f "$work/$name" "$work/$name.idsig" && rmdir "$work"' EXIT
"$tools/apksigner" sign --ks "$signing/halokids-release.p12" --ks-key-alias halokids \
    --ks-pass "file:$signing/keystore.pass" --out "$work/$name" "$unsigned"
verified=$("$tools/apksigner" verify --print-certs "$work/$name")
certificate=$(printf '%s\n' "$verified" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')
expected=$(cat tools/release-certificate.sha256)
[ "$certificate" = "$expected" ] || { printf '%s\n' 'Release certificate mismatch.' >&2; exit 1; }
mv "$work/$name" "$output/$name"
(cd "$output" && shasum -a 256 "$name" > SHA256SUMS.txt)
printf '%s\n' "$output/$name"
