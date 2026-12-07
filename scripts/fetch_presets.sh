#!/usr/bin/env bash
# Downloads a curated subset of MilkDrop presets plus the standard texture pack into
# app/src/main/assets. Run by CI before the Gradle build (assets are not committed).
#
#   PER_CATEGORY  presets taken from each Cream of the Crop category (default 50)
set -euo pipefail

PER_CATEGORY="${PER_CATEGORY:-50}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ASSETS="$ROOT/app/src/main/assets"
WORK="$(mktemp -d)"

git clone --depth 1 https://github.com/projectM-visualizer/presets-cream-of-the-crop "$WORK/cream"
git clone --depth 1 https://github.com/projectM-visualizer/presets-milkdrop-texture-pack "$WORK/textures"

rm -rf "$ASSETS/presets" "$ASSETS/textures"
mkdir -p "$ASSETS/presets" "$ASSETS/textures"

total=0
for dir in "$WORK/cream"/*/; do
  category="$(basename "$dir")"
  # Transition presets are not meant to be shown on their own.
  [[ "$category" == *Transition* ]] && continue
  safe="$(echo "$category" | tr -cd '[:alnum:]_-')"
  mkdir -p "$ASSETS/presets/$safe"
  # Deterministic spread across the whole category instead of only the first N files.
  mapfile -t files < <(find "$dir" -type f -name '*.milk' | LC_ALL=C sort)
  count=${#files[@]}
  (( count == 0 )) && continue
  step=$(( count / PER_CATEGORY )); (( step < 1 )) && step=1
  taken=0
  for (( i = 0; i < count && taken < PER_CATEGORY; i += step )); do
    src="${files[$i]}"
    name="$(basename "$src" .milk | tr -c '[:alnum:]_.,()+ -' '_' | cut -c1-90)"
    cp "$src" "$ASSETS/presets/$safe/${name}.milk"
    taken=$((taken + 1))
  done
  total=$((total + taken))
done

cp -r "$WORK/textures/textures/." "$ASSETS/textures/"

# Isosceles Mashups 2024, committed in extras/ (the pack is only published on Patreon).
# Already filtered: no overlap with Cream of the Crop, no presets that need missing textures.
EXTRA="$ROOT/extras/isosceles-mashups-2024"
if [[ -d "$EXTRA/presets" ]]; then
  mkdir -p "$ASSETS/presets/Isosceles Mashups 2024"
  extra=0
  while IFS= read -r -d '' src; do
    name="$(basename "$src" .milk | tr -c '[:alnum:]_.,()+ -' '_' | cut -c1-90)"
    cp "$src" "$ASSETS/presets/Isosceles Mashups 2024/${name}.milk"
    extra=$((extra + 1))
  done < <(find "$EXTRA/presets" -type f -name '*.milk' -print0)
  cp -r "$EXTRA/textures/." "$ASSETS/textures/"
  total=$((total + extra))
fi
# Presets removed by hand (exported from Diagnostics > Preset cleanup): one installed relative
# path per line, e.g. "Fractal/Geiss - Cauldron.milk". Lines starting with # are comments.
EXCLUDED="$ROOT/extras/excluded-presets.txt"
if [[ -f "$EXCLUDED" ]]; then
  removed=0; missing=0
  while IFS= read -r line || [[ -n "$line" ]]; do
    line="${line%$'\r'}"
    [[ -z "$line" || "$line" == \#* ]] && continue
    if [[ -f "$ASSETS/presets/$line" ]]; then
      rm "$ASSETS/presets/$line"; removed=$((removed + 1))
    else
      echo "excluded-presets.txt: not found: $line"; missing=$((missing + 1))
    fi
  done < "$EXCLUDED"
  total=$((total - removed))
  echo "Excluded presets removed: $removed (not found: $missing)"
fi
cp "$WORK/cream/LICENSE.md" "$ASSETS/presets/LICENSE-cream-of-the-crop.md" 2>/dev/null || true

echo "Presets bundled: $total"
du -sh "$ASSETS/presets" "$ASSETS/textures"
rm -rf "$WORK"
