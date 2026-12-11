#!/usr/bin/env bash
# Both release runners use these identical signer and install-over gates.
set -euo pipefail
set +x
umask 077
apk=${1:?missing signed APK}
report=${2:?missing verification report path}
repo=to-shreds/CrossStudio
previous=$(mktemp -d)
trap 'rm -rf -- "$previous"' EXIT
test "$(gh api "repos/$repo" --jq .private)" = true
python3 tooling/verify_apk.py "$apk" > "$report"
while read -r old sha; do
  name="Crossword-Studio-$old.apk"
  gh release download "v$old" -R "$repo" -p "$name" -D "$previous"
  printf '%s  %s\n' "$sha" "$previous/$name" | sha256sum -c -
done <<'PUBLISHED'
1.0.0 6c6966dc14bf059597bc9f6485d87a686177a26609a5a922191b9bd5cb57ba86
1.1.0 c75a4a8316a9f2721941b995fde48186d369070b66014aee7cbab218bdd544ee
1.1.1 451475b838efbc380c6be8e5a45b0918f8516c1f2c8e5cc7cf4230c11a5911d9
1.2.0 68f7d1d293185113ad570f6cababeff333d98e2a44ed557036b8a3a53a2bd644
PUBLISHED
# 1.2.1 was delivered privately from its signed candidate release and never published as v1.2.1.
gh release download candidate-1.2.1-48729023094-1 -R "$repo" -p Crossword-Studio-1.2.1.apk -D "$previous"
printf '%s  %s\n' 08d7616392718b23470915f88886c44b77e307f1a07bbb3c45164693dab179e8 "$previous/Crossword-Studio-1.2.1.apk" | sha256sum -c -
# check_android also builds the unpublished 1.1.2 from its pinned migration fixture.
python3 -m venv .build-tools/release-python
.build-tools/release-python/bin/pip install --disable-pip-version-check PyMuPDF==1.26.6 Pillow==12.0.0
.build-tools/release-python/bin/python tooling/check_android.py --signed "$apk" \
  --previous "$previous/Crossword-Studio-1.0.0.apk" --previous-1-1 "$previous/Crossword-Studio-1.1.0.apk" \
  --previous-1-1-1 "$previous/Crossword-Studio-1.1.1.apk" \
  --previous-1-2-0 "$previous/Crossword-Studio-1.2.0.apk" --previous-1-2-1 "$previous/Crossword-Studio-1.2.1.apk"
digest=$(sha256sum "$apk" | cut -d' ' -f1)
jq -e --arg hash "$digest" '.passed == true and .apkSha256 == $hash and .beforeUpgradeVersion == "1.1.2" and
  .directFromOneTwoZero.previousApkSha256 == "68f7d1d293185113ad570f6cababeff333d98e2a44ed557036b8a3a53a2bd644" and
  .directFromOneTwoZero.currentApkSha256 == $hash and .directFromOneTwoZero.savedClue and .directFromOneTwoZero.authoredFieldsCompared and
  .directFromOneTwoOne.previousApkSha256 == "08d7616392718b23470915f88886c44b77e307f1a07bbb3c45164693dab179e8" and
  .directFromOneTwoOne.currentApkSha256 == $hash and .directFromOneTwoOne.savedClue and .directFromOneTwoOne.authoredFieldsCompared and
  .onePointOneOneApkSha256 == "451475b838efbc380c6be8e5a45b0918f8516c1f2c8e5cc7cf4230c11a5911d9" and
  .intermediateApkSha256 == "c75a4a8316a9f2721941b995fde48186d369070b66014aee7cbab218bdd544ee"' \
  build/device-checks/signed-upgrade.json >/dev/null
jq -e --arg hash "$digest" '.passed == true and .package == "com.jon.crosswordstudio" and .previousVersion == "1.2.1" and
  .previousApkSha256 == "08d7616392718b23470915f88886c44b77e307f1a07bbb3c45164693dab179e8" and .currentApkSha256 == $hash' \
  build/device-checks/shell-update-1.2.1.json >/dev/null
jq -e --arg hash "$digest" '.sha256 == $hash and .certificateChecked and .package == "com.jon.crosswordstudio" and
  .certificateSha256 == "00f0f8a7bf6de5ba574c63bfa6d728ded0c9e4dcb0fab5cb3a2869f79222ac90"' "$report" >/dev/null
