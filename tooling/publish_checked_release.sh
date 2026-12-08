#!/usr/bin/env bash
# Publish immutable, independently checked artifacts when signing and device QA used different runners.
set -euo pipefail
version="${1:?version required}"
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
root="$PWD"
evidence="$root/tests/evidence/$version"
receipt="$evidence/release/inputs.json"
test "$(jq -r .version "$receipt")" = "$version"
repo="${GITHUB_REPOSITORY:?}"
gh api "repos/$repo" --jq .private | grep -qx true
rev=$(jq -er .releaseCommit "$receipt")
tree=$(git rev-parse "$rev^{tree}")
test "$tree" = "$(jq -er .releaseTree "$receipt")"
qa=$(jq -er .hostAndroidAndPdfs.run "$receipt")
signed=$(jq -er .exactSignedUpgrade.run "$receipt")
merge=$(jq -er .hostAndroidAndPdfs.artifactCommit "$receipt")
test "$tree" = "$(gh api "repos/$repo/git/commits/$merge" --jq .tree.sha)"
stage="$RUNNER_TEMP/checked-release"
mkdir -p "$stage/build" "$stage/upload"
gh api "repos/$repo/actions/runs/$qa" | jq -e 'select(.conclusion=="success" and (.path|startswith(".github/workflows/verify.yml")))' > /dev/null
gh api "repos/$repo/actions/runs/$signed" | jq -e --arg rev "$rev" 'select(.conclusion=="success" and .head_sha==$rev and (.head_branch|startswith("verify-signer-")) and (.path|startswith(".github/workflows/release.yml")))' > /dev/null
download_artifact() {
  local run="$1" name="$2" expected="$3" destination="$4" id
  id=$(gh api "repos/$repo/actions/runs/$run/artifacts" | jq -er --arg name "$name" --arg digest "sha256:$expected" '.artifacts[] | select(.name==$name and .digest==$digest and .expired==false) | .id')
  gh api "repos/$repo/actions/artifacts/$id/zip" > "$stage/$id.zip"
  echo "$expected  $stage/$id.zip" | sha256sum -c -
  unzip -q "$stage/$id.zip" -d "$destination"
}
download_artifact "$qa" "host-checks-$merge" "$(jq -r .hostAndroidAndPdfs.hostArtifactSha256 "$receipt")" "$stage/host"
download_artifact "$qa" "android-checks-$merge" "$(jq -r .hostAndroidAndPdfs.androidArtifactSha256 "$receipt")" "$stage/build"
download_artifact "$signed" "production-upgrade-$rev" "$(jq -r .exactSignedUpgrade.artifactSha256 "$receipt")" "$stage/signed"
cp -a "$stage/host/build/checks" "$stage/build/"
native="$stage/build/device-checks"
cp "$stage/signed/build/device-checks/"{signed-upgrade,release-identity}.json "$native/"
apk="Crossword-Studio-$version.apk"
source="Crossword-Studio-$version-source.zip"
apk_sha=$(jq -r .apkSha256 "$receipt")
jq -e '.passed and .deviceWitness.preservedManual and .deviceWitness.allEligible' "$native/android-smoke.json" > /dev/null
jq -e --arg hash "$apk_sha" '.passed and .apkSha256==$hash' "$native/signed-upgrade.json" > /dev/null
jq -e --arg hash "$apk_sha" --arg v "$version" '.sha256==$hash and .version==$v and .package=="com.jon.crosswordstudio" and .certificateChecked and .certificateSha256=="00f0f8a7bf6de5ba574c63bfa6d728ded0c9e4dcb0fab5cb3a2869f79222ac90"' "$native/release-identity.json" > /dev/null
raw="$evidence/release/five-trial-results.tar.gz"
echo "$(jq -r .rawBenchmarksSha256 "$receipt")  $raw" | sha256sum -c -
mkdir -p "$stage/build/repeated-benchmarks"
tar -xzf "$raw" -C "$stage/build/repeated-benchmarks"
cmp "$evidence/host-performance.json" "$stage/build/repeated-benchmarks/summary.json"
cp "$receipt" "$stage/build/provenance.json"
cp "$evidence/standard-version-comparison.json" "$stage/build/"
git worktree add --detach "$stage/source" "$rev"
python3 "$stage/source/tooling/package_source.py"
out="$stage/upload"
cp "$stage/source/dist/$source" "$out/"
cp "$stage/signed/dist/$apk" "$stage/signed/dist/Crossword-Studio-$version-build.json" "$out/"
cp "$native/release-identity.json" "$out/Verification.json"
cp "$root/docs/RELEASE-$version.md" "$out/Release-notes.md"
tar -czf "$out/Verification-evidence.tar.gz" -C "$stage" build
cd "$out"
echo "$apk_sha  $apk" | sha256sum -c -
echo "$(jq -r .sourceSha256 "$receipt")  $source" | sha256sum -c -
sha256sum *.apk *.zip *.tar.gz *.json *.md > SHA256SUMS
tag="v$version"
if ! gh release view "$tag" -R "$repo" >/dev/null 2>&1; then
  gh release create "$tag" -R "$repo" --target "$rev" --prerelease --latest=false --title "CrossStudio $version" --notes-file Release-notes.md *.apk *.zip *.tar.gz *.json *.md SHA256SUMS
fi
test "$(gh api "repos/$repo/git/ref/tags/$tag" --jq .object.sha)" = "$rev"
gh release download "$tag" -R "$repo" --dir "$stage/download"
cd "$stage/download"
sha256sum -c SHA256SUMS
cmp "$out/$apk" "$apk"
cmp "$out/$source" "$source"
cmp "$out/Verification.json" Verification.json
# A retry can produce different gzip timestamps. Check the actual archived evidence members.
mkdir "$stage/reopened"
tar -xzf Verification-evidence.tar.gz -C "$stage/reopened"
diff -qr "$stage/build" "$stage/reopened/build"
gh release edit "$tag" -R "$repo" --prerelease=false --latest
gh release download "$tag" -R "$repo" --dir "$stage/stable"
cd "$stage/stable"
cmp SHA256SUMS "$stage/download/SHA256SUMS"
sha256sum -c SHA256SUMS
