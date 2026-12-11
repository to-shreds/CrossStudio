#!/usr/bin/env bash
# Invoked only by the trusted main release job. The PR verifier receives no context.
set -euo pipefail
set +x
umask 077
evidence=${1:?missing verification workspace}
repo=to-shreds/CrossStudio
source_root=$(pwd -P)
rev=$(git rev-parse HEAD)
[[ ${CIRCLE_BRANCH:-} == main && $rev == "${CIRCLE_SHA1:?}" && $rev == "$(cat "$evidence/revision")" ]]
: "${GH_TOKEN:?missing private release credential}"
test "$(gh api "repos/$repo" --jq .private)" = true
test "$(gh api "repos/$repo/git/ref/heads/main" --jq .object.sha)" = "$rev"
release_dir=$(mktemp -d)
export CROSSWORD_SIGNING_DIR="$release_dir/identity"
trap 'rm -rf -- "$release_dir"' EXIT
mkdir "$release_dir/stage"
tar -xzf "$evidence/acceptance.tar.gz"
for receipt in build/repeated-benchmarks/summary.json build/device-checks/android-smoke.json build/pdf-verification/native-pdf-validation.json; do test -s "$receipt"; done
jq -e '.passed == true and .deviceWitness.preservedManual == true' build/device-checks/android-smoke.json >/dev/null
python3 tooling/restore_release_identity.py
unset CROSSSTUDIO_SIGNING_ZIP_B64
version=$(python3 -c 'import xml.etree.ElementTree as E; print(E.parse("android/app/src/main/AndroidManifest.xml").getroot().attrib["{http://schemas.android.com/apk/res/android}versionName"])')
apk="$release_dir/stage/Crossword-Studio-$version.apk"
bash build.sh --output "$apk"
bash tooling/check_signed_candidate.sh "$apk" "$release_dir/stage/Verification.json"
python3 tooling/package_source.py
cp "dist/Crossword-Studio-$version-source.zip" "docs/RELEASE-$version.md" "$release_dir/stage/"
mv "$release_dir/stage/RELEASE-$version.md" "$release_dir/stage/Release-notes.md"
cp build/device-checks/signed-upgrade.json "$release_dir/stage/Signed-upgrade.json"
tar -czf "$release_dir/stage/Verification-evidence.tar.gz" build/checks/*.txt build/checks/*.tap build/checks/*.json build/repeated-benchmarks build/device-checks/*.json build/device-checks/qa-*.txt build/pdf-verification build/submission-pdfs/*.pdf
cd "$release_dir/stage"
printf '%s\n' "$rev" > Revision.txt
files=("Crossword-Studio-$version.apk" "Crossword-Studio-$version-source.zip" Revision.txt
       Verification.json Signed-upgrade.json Release-notes.md Verification-evidence.tar.gz)
sha256sum "${files[@]}" > SHA256SUMS
candidate="candidate-$version-$rev"
validate() {
  local directory=$1
  (
    cd "$directory"
    sha256sum "${files[@]}" | cmp - SHA256SUMS
    test "$(cat Revision.txt)" = "$rev"
    cmp "Crossword-Studio-$version-source.zip" "$release_dir/stage/Crossword-Studio-$version-source.zip"
    cmp Release-notes.md "$release_dir/stage/Release-notes.md"
    local digest
    digest=$(sha256sum "${files[0]}" | cut -d' ' -f1)
    jq -e --arg hash "$digest" '.passed == true and .apkSha256 == $hash and .onePointOneOneApkSha256 ==
      "451475b838efbc380c6be8e5a45b0918f8516c1f2c8e5cc7cf4230c11a5911d9"' Signed-upgrade.json >/dev/null
    python3 "$source_root/tooling/verify_apk.py" "${files[0]}" > "$release_dir/readback-identity.json"
    cmp Verification.json "$release_dir/readback-identity.json"
  )
}
publish() {
  local tag=$1 directory=$2 kind=$3
  local metadata
  if ! metadata=$(gh release view "$tag" -R "$repo" --json isDraft,targetCommitish 2>/dev/null); then
    gh release create "$tag" -R "$repo" --target "$rev" --draft --title "CrossStudio $version" --notes-file Release-notes.md
    metadata=$(gh release view "$tag" -R "$repo" --json isDraft,targetCommitish)
  fi
  if [[ $(jq -r .isDraft <<<"$metadata") == true ]]; then
    test "$(jq -r .targetCommitish <<<"$metadata")" = "$rev"
    gh release upload "$tag" -R "$repo" --clobber "${files[@]}" SHA256SUMS
    gh release download "$tag" -R "$repo" --dir "$directory-draft"
    validate "$directory-draft"
    cmp SHA256SUMS "$directory-draft/SHA256SUMS"
    test "$(gh api "repos/$repo" --jq .private)" = true
    test "$(gh api "repos/$repo/git/ref/heads/main" --jq .object.sha)" = "$rev"
    if [[ $kind == candidate ]]; then
      gh release edit "$tag" -R "$repo" --draft=false --prerelease --latest=false
    else
      gh release edit "$tag" -R "$repo" --draft=false --latest
    fi
  fi
  test "$(gh api "repos/$repo/git/ref/tags/$tag" --jq .object.sha)" = "$rev"
  gh release download "$tag" -R "$repo" --dir "$directory"
  validate "$directory"
}
publish "$candidate" "$release_dir/candidate" candidate
cd "$release_dir/candidate"
publish "v$version" "$release_dir/stable" stable
cmp SHA256SUMS "$release_dir/stable/SHA256SUMS"
