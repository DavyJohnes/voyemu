#!/bin/bash
set -euo pipefail
# Run the real CI selector against isolated JSON manifests; nothing is downloaded or built.
project=$(cd "$(dirname "$0")/../../.." && pwd -P)
selector="$project/src/dev/ci/android-java-select.sh"
mkdir -p "$project/.local/build/jobs"
work=$(mktemp -d "$project/.local/build/jobs/android-java-select.XXXXXXXX")
trap 'rm -rf "$work"' EXIT
cd "$work"
mkdir -p src/dev/ci
ln -s "$project/src/dev/ci/java-asset-pin.cmake" src/dev/ci/
export GITHUB_REPOSITORY=voyemu/voyemu GITHUB_REF_TYPE=branch GITHUB_REF_NAME=main
export GITHUB_OUTPUT="$work/output"
a=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
b=bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb
printf '%s  %s\n' "$a" android-java.zip > expected-sums
set_sha=$(sha256sum < expected-sums)
tag="android-java-${set_sha:0:8}"
base="https://github.com/voyemu/voyemu-deps/releases/download/$tag/"
# Writes the manifest from the variables that each case changes after reset.
write() {
    mkdir -p src/app
    printf '{"androidJava":{%s%s}%s}%s\n' "$url" "$sha" "$extra" "$suffix" > src/app/toolchain.json
}
reset() {
    GITHUB_REF_TYPE=branch GITHUB_REF_NAME=main GITHUB_REPOSITORY=voyemu/voyemu
    url="\"url\":\"${base}android-java.zip\","
    sha="\"sha256\":\"$a\""
    extra= suffix=
    rm -f sums
    : > "$GITHUB_OUTPUT"
}
accept() {
    write
    bash "$selector" sums
    printf 'tag=%s\n' "$tag" > expected
    cmp expected "$GITHUB_OUTPUT"
    cmp expected-sums sums
    echo "PASS $1"
}
reject() {
    write
    if bash "$selector" sums > rejected.log 2>&1; then
        echo "FAIL accepted $1" >&2
        exit 1
    fi
    test ! -s "$GITHUB_OUTPUT"
    test ! -e sums
    echo "PASS reject $1"
}
reset
accept manual
reset
GITHUB_REF_TYPE=tag GITHUB_REF_NAME=$tag
accept tag
reset
GITHUB_REF_TYPE=tag GITHUB_REF_NAME=android-java-00000000
reject tag-pin-mismatch
reset
sha="\"sha256\":\"$b\""
reject sha-drift
reset
url='"url":"https://example.invalid/android-java.zip",'
reject foreign-url
reset
GITHUB_REPOSITORY=fork/voyemu
accept independent-checkout-repository
reset
url=
reject missing-url
reset
sha='"size":1'
reject missing-sha256
reset
sha='"sha256":"aaaaaaaa"'
reject malformed-sha256
reset
sha="\"sha256\":\"$a\"\""
reject malformed-manifest
reset
sha='"sha256":true'
reject non-string-sha256
reset
url='"url":[null],'
reject non-string-url
reset
sha="\"sha256\":\"$a\","
reject trailing-comma
reset
extra=',/* not valid JSON */"unrelated":1'
reject unquoted-comment
reset
suffix=' unexpected'
reject trailing-garbage
reset
suffix=' {"androidJava":{"sha256":"a"}}'
reject second-document
reset
extra=$',"unrelated":"raw\tcontrol"'
reject raw-string-control
reset
extra=',"unrelated":["escaped \"quote\" followed by // /* ,} ,]", "last"]'
accept punctuation-in-string
reset
ln -s "$selector" selector-alias
selector="$work/selector-alias"
accept script-alias
