#!/bin/bash
set -euo pipefail
# Exercise the read-only cache suffix with synthetic inputs, before any install can run.
project=$(cd "$(dirname "$0")/../../.." && pwd -P)
mkdir -p "$project/.local/build/jobs"
work=$(mktemp -d "$project/.local/build/jobs/toolchains-cache-key.XXXXXXXX")
trap 'rm -rf "$work"' EXIT

cd "$work"
mkdir -p src/dev/ci src/app profiles/{common-qinggan-09,common-qinggan-11,common-passion}/components/kernel
mkdir -p profiles/{synthetic-first,synthetic-second,synthetic-passion}
cp "$project"/src/dev/ci/{toolchains.sh,toolchain-pins.cmake,asset-pin-json.cmake} src/dev/ci/
printf '{}\n' > src/app/toolchain.json
printf '{"android_api":28}\n' > profiles/common-qinggan-09/components/kernel/component.json
printf '{"android_api":30}\n' > profiles/common-qinggan-11/components/kernel/component.json
printf '{"kind":"development-kernel-variant","base":"common-qinggan-11"}\n' > profiles/common-passion/components/kernel/component.json

sha=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
other_sha=bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb
url=https://example.invalid/android.zip
other_url=https://example.invalid/updated.zip
profile() {
    printf '{"platform":"%s","title":"%s","android":{"url":"%s","sha256":"%s","development_kernel":{}}}\n' \
        "$2" "$5" "$3" "$4" > "profiles/$1/profile.json"
}
profile synthetic-first qinggan11 "$url" "$sha" first
profile synthetic-second qinggan11 "$url" "$sha" second
profile synthetic-passion passion "$other_url" "$sha" passion

mkdir bin
for tool in cmake dirname shasum; do
    ln -s "$(command -v "$tool")" "bin/$tool"
done
key() {
    PATH="$work/bin" /bin/bash src/dev/ci/toolchains.sh --cache-key-suffix "$1"
}
baseline=$(key kernel-qinggan-11)
encoded=$(printf '{"url":"%s","sha256":"%s"}\n' "$url" "$sha" | shasum -a 256)
read -r expected _ <<< "$encoded"
test "$baseline" = "-base-$expected"
passion=$(key kernel-passion)
[[ "$passion" =~ ^-base-[0-9a-f]{64}$ && "$passion" != "$baseline" ]]
api28=$(key kernel-qinggan-09)
ordinary=$(key linux)
[[ -z "$api28" && -z "$ordinary" ]]

profile synthetic-second qinggan11 "$other_url" "$other_sha" changed
profile synthetic-first qinggan11 "$url" "$sha" renamed
test "$(key kernel-qinggan-11)" = "$baseline"
profile synthetic-first qinggan11 "$other_url" "$sha" renamed
test "$(key kernel-qinggan-11)" != "$baseline"
profile synthetic-first qinggan11 "$url" "$other_sha" renamed
test "$(key kernel-qinggan-11)" != "$baseline"
test "$(key kernel-passion)" = "$passion"
after=$(key linux)
test "$after" = "$ordinary"

profile synthetic-first qinggan11 "$url" invalid renamed
if key kernel-qinggan-11 > rejected-key 2> rejected-log; then
    echo "FAIL accepted an invalid pin for the selected Android base" >&2
    exit 1
fi
test ! -s rejected-key
test ! -e .local
echo "PASS selected Android base URL and SHA determine only the affected cache suffix"
