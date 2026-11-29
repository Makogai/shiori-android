#!/usr/bin/env bash
# Copies the media prelude and the media test material from the extension repo
# (tachiyomi-ios-extensions) into this app:
#   - sdk/media/media-prelude.js + .sha256  -> app/src/main/assets/media/
#   - dist/media.json, dist/en.<pkg>.js     -> app/src/test/resources/mediasources/
#   - src/en/<name>/tests.json + fixtures/  -> app/src/test/resources/mediasources/en.<pkg>/
#   - test/compat/zangetsu/hianime.js       -> app/src/test/resources/mediasources/zangetsu/
# Build the extension repo first (npm run build) so dist/ is current.
#
# Usage: scripts/sync-media-sources.sh [path/to/tachiyomi-ios-extensions]
set -euo pipefail

app="$(cd "$(dirname "$0")/.." && pwd)"
ext="${1:-$app/../tachiyomi-ios-extensions}"
ext="$(cd "$ext" && pwd)"

assets="$app/app/src/main/assets/media"
resources="$app/app/src/test/resources/mediasources"
mkdir -p "$assets" "$resources"

cp "$ext/sdk/media/media-prelude.js" "$assets/media-prelude.js"
cp "$ext/sdk/media/media-prelude.sha256" "$assets/media-prelude.sha256"
actual="$(shasum -a 256 "$assets/media-prelude.js" | cut -d' ' -f1)"
pinned="$(cut -d' ' -f1 < "$assets/media-prelude.sha256")"
if [ "$actual" != "$pinned" ]; then
  echo "media-prelude.js does not match its pin ($actual vs $pinned)" >&2
  exit 1
fi

cp "$ext/dist/media.json" "$resources/media.json"
for pkg in en.hianime en.anikoto; do
  name="${pkg#*.}"
  lang="${pkg%%.*}"
  rm -rf "$resources/$pkg"
  mkdir -p "$resources/$pkg"
  cp "$ext/dist/$pkg.js" "$resources/$pkg/source.js"
  cp "$ext/src/$lang/$name/tests.json" "$resources/$pkg/tests.json"
  cp -R "$ext/src/$lang/$name/fixtures" "$resources/$pkg/fixtures"
done

# One unmodified Zangetsu-format provider, for the Zangetsu repo tests (MIT, (c) Spyou)
mkdir -p "$resources/zangetsu"
cp "$ext/test/compat/zangetsu/hianime.js" "$resources/zangetsu/hianime.js"

echo "Synced the media prelude ($actual) and media sources from $ext"
echo "Update MediaPrelude.SHA256 if the prelude changed."
